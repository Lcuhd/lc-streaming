package com.lcplayer.windows.identity

import java.security.SecureRandom
import java.util.Locale

/**
 * Gerador de identificadores aleatórios e criptograficamente seguros para o LC Player Windows.
 *
 * Diretrizes estritas:
 * - Utiliza exclusivamente SecureRandom como fonte de aleatoriedade.
 * - NÃO consulta e NÃO utiliza MachineGuid, MAC Address, IP, serial de disco ou hardware.
 * - Gera Device ID no formato visual AA:BB:CC:DD:EE:FF.
 * - Gera KEY numérica de 6 dígitos (100.000 a 999.999).
 */
object WindowsDeviceIdentifierGenerator {

    private val secureRandom = SecureRandom()

    private val DEVICE_ID_REGEX = Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$")
    private val KEY_REGEX = Regex("^[0-9]{6}$")

    /**
     * Gera um novo Device ID aleatório e criptograficamente seguro no formato AA:BB:CC:DD:EE:FF.
     */
    fun generateDeviceId(): String {
        val randomBytes = ByteArray(6)
        secureRandom.nextBytes(randomBytes)

        return String.format(
            Locale.US,
            "%02X:%02X:%02X:%02X:%02X:%02X",
            randomBytes[0], randomBytes[1], randomBytes[2],
            randomBytes[3], randomBytes[4], randomBytes[5]
        )
    }

    /**
     * Gera uma nova KEY numérica aleatória de 6 dígitos (ex: 728491).
     */
    fun generateKey(): String {
        val number = 100_000 + secureRandom.nextInt(900_000)
        return number.toString()
    }

    /**
     * Valida se um Device ID está no formato correto AA:BB:CC:DD:EE:FF.
     */
    fun isValidDeviceId(deviceId: String?): Boolean {
        if (deviceId.isNullOrBlank()) return false
        return DEVICE_ID_REGEX.matches(deviceId)
    }

    /**
     * Valida se uma KEY está no formato numérico correto de 6 dígitos.
     */
    fun isValidKey(key: String?): Boolean {
        if (key.isNullOrBlank()) return false
        return KEY_REGEX.matches(key)
    }
}
