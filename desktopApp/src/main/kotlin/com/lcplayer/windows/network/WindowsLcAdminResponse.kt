package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus

/**
 * Representa o resultado da verificação do status do dispositivo na API LC Admin.
 */
sealed class WindowsLcAdminResponse {
    data class Success(
        val httpCode: Int,
        val statusString: String,
        val activationStatus: ActivationStatus,
        val displayMessage: String
    ) : WindowsLcAdminResponse()

    data class Error(
        val httpCode: Int?,
        val displayMessage: String,
        val isNetworkOrTimeout: Boolean = false,
        val technicalException: Throwable? = null
    ) : WindowsLcAdminResponse()
}
