package com.sigmotoa.saveboxapp.views

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.sigmotoa.saveboxapp.bluetooth.BluetoothManager
import com.sigmotoa.saveboxapp.firebase.LocalSafeBoxRepository
import com.sigmotoa.saveboxapp.firebase.SafeBox
import com.sigmotoa.saveboxapp.totp.TotpUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var bluetoothManager: BluetoothManager

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            Toast.makeText(this, "Permisos concedidos", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Permisos denegados", Toast.LENGTH_LONG).show()
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            Toast.makeText(this, "Bluetooth habilitado", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Bluetooth es necesario", Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.getNameSafely(): String {
        return if (ActivityCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            this.name ?: "Dispositivo sin nombre"
        } else {
            "Dispositivo Bluetooth"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        bluetoothManager = BluetoothManager(this)
        setupBluetoothCallbacks()
        setContent { ControlScreen() }
        requestBluetoothPermissions()
    }

    private fun setupBluetoothCallbacks() {
        bluetoothManager.onConnectionStateChanged = { isConnected ->
            runOnUiThread {
                val msg = if (isConnected) "Conectado al ESP32" else "Desconectado"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }

        bluetoothManager.onDataReceived = { data ->
            Log.d("ESP32", "Recibido: $data")
            runOnUiThread {
                when {
                    data.contains("OK:ID registrado") -> Toast.makeText(this, "ID registrado en ESP32", Toast.LENGTH_SHORT).show()
                    data.contains("OK:AUTH") -> Toast.makeText(this, "Autenticación exitosa - Caja abierta", Toast.LENGTH_SHORT).show()
                    data.contains("ERR:AUTH_FAIL") -> Toast.makeText(this, "ID incorrecto", Toast.LENGTH_LONG).show()
                    data.contains("SEND_ID") -> Toast.makeText(this, "ESP32 solicita registrar ID", Toast.LENGTH_SHORT).show()
                    data.contains("SUCCESS") -> Toast.makeText(this, "Comando ejecutado", Toast.LENGTH_SHORT).show()
                    data.contains("OPENED") -> Toast.makeText(this, "Caja abierta", Toast.LENGTH_SHORT).show()
                    data.contains("CLOSED") -> Toast.makeText(this, "Caja cerrada", Toast.LENGTH_SHORT).show()
                    data.contains("ERROR") -> Toast.makeText(this, "Error en ESP32", Toast.LENGTH_SHORT).show()
                    data.contains("ERR:ID demasiado corto") -> Toast.makeText(this, "ID muy corto (min. 4 caracteres)", Toast.LENGTH_LONG).show()
                    data.contains("ERR:CMD desconocido") -> Toast.makeText(this, "Comando no reconocido por ESP32", Toast.LENGTH_SHORT).show()
                }
            }
        }

        bluetoothManager.onError = { error ->
            runOnUiThread { Toast.makeText(this, error, Toast.LENGTH_LONG).show() }
        }
    }

    private fun requestBluetoothPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        val toRequest = permissions.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (toRequest.isNotEmpty()) requestPermissionLauncher.launch(toRequest.toTypedArray())

        if (!bluetoothManager.isBluetoothEnabled()) {
            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            enableBluetoothLauncher.launch(enableBtIntent)
        }
    }

    @Composable
    fun ControlScreen() {
        var isConnected by remember { mutableStateOf(false) }
        var currentToken by remember { mutableStateOf("") }
        var timeRemaining by remember { mutableStateOf(0) }
        var safeBoxes by remember { mutableStateOf<List<SafeBox>>(emptyList()) }
        var selectedSafeBox by remember { mutableStateOf<SafeBox?>(null) }
        var isLoading by remember { mutableStateOf(false) }
        var connectedDeviceMac by remember { mutableStateOf<String?>(null) }

        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()

        // 🔁 Refrescar estado cada segundo
        LaunchedEffect(Unit) {
            while (true) {
                isConnected = bluetoothManager.isConnectedToDevice()
                if (currentToken.isNotEmpty()) {
                    timeRemaining = TotpUtils.getTimeRemaining()
                }
                delay(1000)
            }
        }

        // ✅ Cargar cajas desde ArrayList
        LaunchedEffect(Unit) {
            if (LocalSafeBoxRepository.getSafeBoxes().isEmpty()) {
                LocalSafeBoxRepository.addSafeBox("Caja Principal", "00:11:22:33:44:55")
                LocalSafeBoxRepository.addSafeBox("Caja Secundaria", "AA:BB:CC:DD:EE:FF")
            }

            safeBoxes = LocalSafeBoxRepository.getSafeBoxes()
            if (safeBoxes.isNotEmpty()) {
                selectedSafeBox = safeBoxes.first()
                bluetoothManager.currentSafeBoxId = selectedSafeBox!!.id
            }
        }

        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Panel SaveBox",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                // 📶 Estado del dispositivo
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = if (isConnected) "Conectado" else "Desconectado",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("Estado del dispositivo", style = MaterialTheme.typography.bodyMedium)

                        selectedSafeBox?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Caja: ${it.name}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // 📡 Lista de dispositivos Bluetooth
                if (!isConnected) {
                    Card {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Dispositivos Bluetooth", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(8.dp))

                            val pairedDevices: List<BluetoothDevice> =
                                bluetoothManager.getPairedDevices().filterIsInstance<BluetoothDevice>()

                            if (pairedDevices.isEmpty()) {
                                Text("No hay dispositivos emparejados")
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "• Ve a configuración de Bluetooth\n• Empareja con 'ESP32_SAFEBOX'",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                LazyColumn(modifier = Modifier.height(180.dp)) {
                                    items(pairedDevices) { device ->
                                        val deviceName = device.getNameSafely()
                                        val deviceAddress = device.address ?: "Sin dirección"

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(text = deviceName, style = MaterialTheme.typography.bodyLarge)
                                                Text(text = deviceAddress, style = MaterialTheme.typography.bodySmall)
                                            }

                                            Button(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        isLoading = true
                                                        val success = bluetoothManager.connectToDevice(deviceAddress)
                                                        if (success) {
                                                            connectedDeviceMac = deviceAddress
                                                            Toast.makeText(context, "Conectado exitosamente", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, "Error conectando", Toast.LENGTH_SHORT).show()
                                                        }
                                                        isLoading = false
                                                    }
                                                },
                                                enabled = !isLoading
                                            ) {
                                                if (isLoading) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                } else {
                                                    Text("Conectar")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 🔐 Controles de la caja
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text("Control", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        val ownerId = LocalSafeBoxRepository.generateOwnerId()
                                        bluetoothManager.sendData("ID:$ownerId")
                                        Log.d("BLUETOOTH", "ID enviado para abrir: $ownerId")
                                    }
                                },
                                enabled = isConnected,
                                modifier = Modifier.weight(1f)
                            ) { Text("Abrir") }

                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        bluetoothManager.closeSafeBox()
                                    }
                                },
                                enabled = isConnected,
                                modifier = Modifier.weight(1f)
                            ) { Text("Cerrar") }
                        }

                        Spacer(Modifier.height(8.dp))

                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    val ownerId = LocalSafeBoxRepository.generateOwnerId()
                                    bluetoothManager.sendData("ID:$ownerId")
                                    Toast.makeText(context, "ID enviado: $ownerId", Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = isConnected,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Enviar ID") }

                        Button(
                            onClick = { coroutineScope.launch { bluetoothManager.requestStatus() } },
                            enabled = isConnected,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Estado") }
                    }
                }

                // 🪧 Aviso si no hay cajas
                if (safeBoxes.isEmpty()) {
                    Card {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("No hay cajas registradas", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Necesitas tener al menos una caja registrada para poder enviar el ID.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bluetoothManager.disconnect()
    }
}