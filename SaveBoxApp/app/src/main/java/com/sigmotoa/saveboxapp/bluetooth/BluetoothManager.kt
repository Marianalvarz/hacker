package com.sigmotoa.saveboxapp.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.*
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.*

class BluetoothManager(private val context: Context) {

    private var bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var bluetoothSocket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var isConnected = false

    // ID de la caja activa (lo actualizas desde MainActivity)
    var currentSafeBoxId: String? = null

    // UUID para comunicación serial Bluetooth clásica
    private val uuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    // Callbacks para eventos de conexión, recepción de datos y errores
    var onConnectionStateChanged: ((Boolean) -> Unit)? = null
    var onDataReceived: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    init {
        if (bluetoothAdapter == null) {
            Log.e("BLUETOOTH", "❌ Este dispositivo no soporta Bluetooth")
        }
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) == PackageManager.PERMISSION_GRANTED &&
                    ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * ✅ Obtener lista de dispositivos emparejados
     */
    fun getPairedDevices(): List<BluetoothDevice> {
        if (bluetoothAdapter == null) {
            onError?.invoke("❌ Bluetooth no disponible en este dispositivo")
            return emptyList()
        }

        if (!hasBluetoothPermissions()) {
            onError?.invoke("❌ Permisos de Bluetooth no otorgados")
            return emptyList()
        }

        return try {
            val bondedDevices = bluetoothAdapter?.bondedDevices
            if (bondedDevices != null) bondedDevices.toList() else emptyList()
        } catch (e: SecurityException) {
            onError?.invoke("❌ Error al obtener dispositivos emparejados: ${e.message}")
            emptyList()
        }
    }

    /**
     * ✅ Conectar al ESP32 usando la dirección MAC
     */
    suspend fun connectToDevice(macAddress: String): Boolean = withContext(Dispatchers.IO) {
        if (bluetoothAdapter == null) {
            withContext(Dispatchers.Main) { onError?.invoke("❌ Bluetooth no disponible") }
            return@withContext false
        }

        try {
            if (!hasBluetoothPermissions()) {
                onError?.invoke("❌ Permisos de Bluetooth no otorgados")
                return@withContext false
            }

            disconnect()

            val device = bluetoothAdapter?.getRemoteDevice(macAddress)
            if (device == null) {
                onError?.invoke("❌ Dispositivo no encontrado: $macAddress")
                return@withContext false
            }

            Log.d("BLUETOOTH", "🔄 Conectando a: ${device.name ?: "Desconocido"} ($macAddress)")

            bluetoothSocket = device.createRfcommSocketToServiceRecord(uuid)

            if (bluetoothAdapter?.isDiscovering == true) {
                bluetoothAdapter?.cancelDiscovery()
            }

            bluetoothSocket?.connect()

            inputStream = bluetoothSocket?.inputStream
            outputStream = bluetoothSocket?.outputStream
            isConnected = true

            Log.d("BLUETOOTH", "✅ Conectado exitosamente a $macAddress")

            withContext(Dispatchers.Main) { onConnectionStateChanged?.invoke(true) }

            startDataListener()
            true

        } catch (e: IOException) {
            Log.e("BLUETOOTH", "❌ Error de conexión: ${e.message}")
            withContext(Dispatchers.Main) {
                onError?.invoke("❌ Error de conexión: ${e.message}")
                onConnectionStateChanged?.invoke(false)
            }
            false
        } catch (e: SecurityException) {
            Log.e("BLUETOOTH", "❌ Error de permisos: ${e.message}")
            withContext(Dispatchers.Main) { onError?.invoke("❌ Error de permisos: ${e.message}") }
            false
        }
    }

    /**
     * ✅ Desconectar el dispositivo
     */
    fun disconnect() {
        try {
            isConnected = false
            inputStream?.close()
            outputStream?.close()
            bluetoothSocket?.close()

            inputStream = null
            outputStream = null
            bluetoothSocket = null

            Log.d("BLUETOOTH", "🔌 Desconectado")
            onConnectionStateChanged?.invoke(false)

        } catch (e: IOException) {
            Log.e("BLUETOOTH", "❌ Error al desconectar: ${e.message}")
        }
    }

    /**
     * ✅ Enviar datos al ESP32
     */
    suspend fun sendData(data: String): Boolean = withContext(Dispatchers.IO) {
        if (!isConnected || outputStream == null) {
            withContext(Dispatchers.Main) { onError?.invoke("❌ No hay conexión activa") }
            return@withContext false
        }

        return@withContext try {
            val message = "$data\n"
            outputStream?.write(message.toByteArray())
            outputStream?.flush()
            Log.d("BLUETOOTH", "📤 Enviado: $data")
            true
        } catch (e: IOException) {
            Log.e("BLUETOOTH", "❌ Error enviando datos: ${e.message}")
            withContext(Dispatchers.Main) { onError?.invoke("❌ Error enviando datos: ${e.message}") }
            false
        }
    }

    /**
     * ✅ Escuchar datos recibidos del ESP32
     */
    private fun startDataListener() {
        CoroutineScope(Dispatchers.IO).launch {
            val buffer = ByteArray(1024)
            while (isConnected && inputStream != null) {
                try {
                    val bytesRead = inputStream?.read(buffer) ?: 0
                    if (bytesRead > 0) {
                        val received = String(buffer, 0, bytesRead).trim()
                        Log.d("BLUETOOTH", "📥 Recibido: $received")
                        withContext(Dispatchers.Main) { onDataReceived?.invoke(received) }

                        // ✅ Aquí eliminamos cualquier intento de guardar logs en Firebase
                        // Puedes manejar el mensaje desde MainActivity si quieres guardarlo en ArrayList
                    }
                } catch (e: IOException) {
                    onError?.invoke("❌ Conexión perdida: ${e.message}")
                    onConnectionStateChanged?.invoke(false)
                    break
                }
            }
        }
    }

    suspend fun openSafeBox(): Boolean = sendData("1")
    suspend fun closeSafeBox(): Boolean = sendData("0")
    suspend fun requestStatus(): Boolean = sendData("STATUS")

    fun isConnectedToDevice(): Boolean = isConnected
}