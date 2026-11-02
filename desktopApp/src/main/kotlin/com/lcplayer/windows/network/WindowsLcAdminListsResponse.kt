package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel

/**
 * Representa o resultado da consulta das listas do dispositivo na API do LC Admin (/device-lists).
 */
sealed class WindowsLcAdminListsResponse {
    data class Success(
        val httpCode: Int,
        val rawStatus: String,
        val deviceStatus: ActivationStatus,
        val lists: List<DeviceListModel>,
        val displayMessage: String
    ) : WindowsLcAdminListsResponse()

    data class Error(
        val httpCode: Int?,
        val displayMessage: String,
        val isNetworkOrTimeout: Boolean = false,
        val technicalException: Throwable? = null
    ) : WindowsLcAdminListsResponse()
}
