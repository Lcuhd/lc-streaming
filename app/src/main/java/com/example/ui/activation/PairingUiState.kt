package com.example.ui.activation

import com.example.data.remote.PairingDeviceStatus

/**
 * Estado exclusivo do pareamento QR Code.
 * Independente do status de licenciamento do dispositivo.
 */
data class PairingUiState(
    val isLoading: Boolean = false,
    val pairingUrl: String? = null,
    val confirmationCode: String? = null,
    val expiresAtMillis: Long? = null,
    val remainingSeconds: Long = 0L,
    val isExpired: Boolean = false,
    val deviceStatus: PairingDeviceStatus? = null,
    val errorCode: String? = null,
    val isPolling: Boolean = false
) {
    val hasValidToken: Boolean
        get() = !isExpired &&
            !pairingUrl.isNullOrBlank() &&
            !confirmationCode.isNullOrBlank() &&
            remainingSeconds > 0L
}