package com.sigmotoa.saveboxapp.firebase
import java.util.UUID

object LocalSafeBoxRepository {

    private val safeBoxes = mutableListOf<SafeBox>()

    // ➕ Crear nueva caja y agregarla a la lista
    fun addSafeBox(name: String, mac: String): SafeBox {
        val box = SafeBox(name = name, bluetoothMAC = mac)
        safeBoxes.add(box)
        return box
    }

    // 📋 Obtener todas las cajas
    fun getSafeBoxes(): List<SafeBox> = safeBoxes

    // 🔍 Buscar caja por ID
    fun getSafeBoxById(id: String): SafeBox? = safeBoxes.find { it.id == id }

    // ✅ Validar propiedad
    fun isOwner(safeBoxId: String): Boolean = safeBoxes.any { it.id == safeBoxId }

    // 🔑 Generar el ownerId para el ESP32
    fun generateOwnerId(): String =
        if (safeBoxes.isNotEmpty()) safeBoxes.first().id else UUID.randomUUID().toString()
}