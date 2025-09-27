package com.sigmotoa.saveboxapp.firebase

import java.util.UUID

/**
 * ✅ Modelo local de la caja fuerte.
 * Ahora es mucho más simple porque no depende de Firebase.
 * Se usará únicamente con el ArrayList en LocalSafeBoxRepository.
 */
data class SafeBox(
    val id: String = UUID.randomUUID().toString(),   // Se genera automáticamente al crearla
    val name: String,                                 // Nombre amigable para la caja
    val bluetoothMAC: String,                         // Dirección MAC del ESP32 vinculado
    val createdAt: Long = System.currentTimeMillis(), // Fecha de creación
    val isActive: Boolean = true                      // Estado de la caja
)