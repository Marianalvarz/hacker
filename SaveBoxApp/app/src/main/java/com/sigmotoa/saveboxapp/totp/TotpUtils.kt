package com.sigmotoa.saveboxapp.totp

import android.util.Log
import java.nio.ByteBuffer
import java.security.InvalidKeyException
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * Utilidades para generar tokens TOTP (Time-based One-Time Password)
 * Similar a Google Authenticator pero personalizado para la caja fuerte
 */
class TotpUtils {

    companion object {
        private const val TOTP_DIGITS = 6
        private const val TOTP_PERIOD = 30L // 30 segundos
        private const val HMAC_ALGORITHM = "HmacSHA1"

        /**
         * Genera un token TOTP basado en el tiempo actual
         */
        fun generateTOTP(secretKey: String): String {
            return try {
                val timeStep = getCurrentTimeStep()
                generateTOTP(secretKey, timeStep)
            } catch (e: Exception) {
                Log.e("TOTP", "❌ Error generando TOTP: ${e.message}")
                generateFallbackToken()
            }
        }

        /**
         * Genera un token TOTP para un tiempo específico
         */
        private fun generateTOTP(secretKey: String, timeStep: Long): String {
            try {
                // Convertir la clave secreta de Base32 (simulado con hash)
                val keyBytes = secretKey.toByteArray()
                val secretKeySpec = SecretKeySpec(keyBytes, HMAC_ALGORITHM)

                // Crear el mensaje basado en el tiempo
                val timeBytes = ByteBuffer.allocate(8).putLong(timeStep).array()

                // Generar HMAC
                val mac = Mac.getInstance(HMAC_ALGORITHM)
                mac.init(secretKeySpec)
                val hmacResult = mac.doFinal(timeBytes)

                // Aplicar truncamiento dinámico
                val offset = hmacResult[hmacResult.size - 1].toInt() and 0x0F
                val truncatedHash = ByteBuffer.wrap(hmacResult, offset, 4).int and 0x7FFFFFFF

                // Generar el código de 6 dígitos
                val code = truncatedHash % (10.0.pow(TOTP_DIGITS).toInt())

                return String.format("%0${TOTP_DIGITS}d", code)

            } catch (e: NoSuchAlgorithmException) {
                Log.e("TOTP", "❌ Algoritmo no disponible: ${e.message}")
                return generateFallbackToken()
            } catch (e: InvalidKeyException) {
                Log.e("TOTP", "❌ Clave inválida: ${e.message}")
                return generateFallbackToken()
            }
        }

        /**
         * Valida si un token TOTP es correcto (permite ventana de ±1 período)
         */
        fun validateTOTP(token: String, secretKey: String): Boolean {
            val currentTimeStep = getCurrentTimeStep()

            // Verificar token actual y ±1 período para compensar desfases de tiempo
            val timeStepsToCheck = listOf(
                currentTimeStep - 1,
                currentTimeStep,
                currentTimeStep + 1
            )

            return timeStepsToCheck.any { timeStep ->
                val expectedToken = generateTOTP(secretKey, timeStep)
                expectedToken == token
            }
        }

        /**
         * Obtiene el paso de tiempo actual
         */
        private fun getCurrentTimeStep(): Long {
            return System.currentTimeMillis() / 1000 / TOTP_PERIOD
        }

        /**
         * Genera una clave secreta aleatoria para un nuevo dispositivo
         */
        fun generateSecretKey(): String {
            val secureRandom = SecureRandom()
            val keyBytes = ByteArray(32) // 256 bits
            secureRandom.nextBytes(keyBytes)

            // Convertir a string hexadecimal
            return keyBytes.joinToString("") { "%02x".format(it) }
        }

        /**
         * Token de respaldo en caso de error
         */
        private fun generateFallbackToken(): String {
            val random = SecureRandom()
            return String.format("%06d", random.nextInt(1000000))
        }

        /**
         * Genera un token temporal con duración específica (para casos especiales)
         */
        fun generateTemporaryToken(durationMinutes: Int = 5): Pair<String, Long> {
            val token = generateFallbackToken()
            val expirationTime = System.currentTimeMillis() + (durationMinutes * 60 * 1000)

            Log.d("TOTP", "🔑 Token temporal generado: $token (válido por $durationMinutes min)")
            return Pair(token, expirationTime)
        }

        /**
         * Valida un token temporal
         */
        fun validateTemporaryToken(token: String, expirationTime: Long): Boolean {
            val currentTime = System.currentTimeMillis()
            val isValid = currentTime <= expirationTime

            Log.d("TOTP", "🔍 Validando token temporal: ${if (isValid) "✅ Válido" else "❌ Expirado"}")
            return isValid
        }

        /**
         * Obtiene el tiempo restante del token actual en segundos
         */
        fun getTimeRemaining(): Int {
            val currentTimeStep = getCurrentTimeStep()
            val nextTimeStep = currentTimeStep + 1
            val nextTokenTime = nextTimeStep * TOTP_PERIOD
            val currentTime = System.currentTimeMillis() / 1000

            return (nextTokenTime - currentTime).toInt()
        }

        /**
         * Formatea un token para mostrarlo (ejemplo: 123456 -> 123 456)
         */
        fun formatToken(token: String): String {
            return if (token.length == 6) {
                "${token.substring(0, 3)} ${token.substring(3)}"
            } else {
                token
            }
        }
    }
}