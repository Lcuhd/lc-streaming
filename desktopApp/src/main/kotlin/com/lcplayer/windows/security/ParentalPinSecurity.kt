package com.lcplayer.windows.security

import com.lcplayer.windows.model.DeviceCredentials
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.KeySpec
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object ParentalPinSecurity {
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 30_000L // 30 seconds
    private const val ITERATIONS = 65536
    private const val KEY_LENGTH = 256

    fun isValidPin(pin: String): Boolean {
        return pin.length == 4 && pin.all { it in '0'..'9' }
    }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun hashPin(pin: String, salt: String): String {
        val spec: KeySpec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(salt), ITERATIONS, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hashBytes = factory.generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(hashBytes)
    }

    fun hashPinLegacy(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Base64.getDecoder().decode(salt))
        val hashBytes = digest.digest(pin.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(hashBytes)
    }

    fun verifyPin(pin: String, salt: String?, expectedHash: String?): Boolean {
        if (salt.isNullOrBlank() || expectedHash.isNullOrBlank()) return false
        return try {
            val computedHash = hashPin(pin, salt)
            val pbkdf2Match = MessageDigest.isEqual(
                computedHash.toByteArray(Charsets.UTF_8),
                expectedHash.toByteArray(Charsets.UTF_8)
            )
            if (pbkdf2Match) return true

            val legacyHash = hashPinLegacy(pin, salt)
            MessageDigest.isEqual(
                legacyHash.toByteArray(Charsets.UTF_8),
                expectedHash.toByteArray(Charsets.UTF_8)
            )
        } catch (_: Exception) {
            false
        }
    }
}

object ParentalProtectionUtils {
    fun matchesProtectedKey(storedKey: String, targetListId: String, contentType: String, nature: String, id: String): Boolean {
        val s = storedKey.trim()
        val parts = s.split(":")
        if (parts.size >= 4) {
            val keyList = parts[0]
            val keyType = parts[1]
            val keyNature = parts[2]
            val keyId = parts[3]
            val listMatch = keyList.isBlank() || keyList == targetListId
            val typeMatch = keyType.isBlank() || keyType == contentType
            val natureMatch = keyNature.isBlank() || keyNature == nature
            val idMatch = keyId == id
            return listMatch && typeMatch && natureMatch && idMatch
        } else if (parts.size == 2) {
            val keyType = parts[0]
            val keyId = parts[1]
            return (keyType.isBlank() || keyType == contentType) && keyId == id
        } else {
            return s == id
        }
    }
}

sealed class ParentalVerificationResult {
    data class Success(val updatedCredentials: DeviceCredentials) : ParentalVerificationResult()
    data class Incorrect(val attemptsRemaining: Int) : ParentalVerificationResult()
    data class LockedOut(val remainingSeconds: Long) : ParentalVerificationResult()
    data class InvalidFormat(val message: String) : ParentalVerificationResult()
}
