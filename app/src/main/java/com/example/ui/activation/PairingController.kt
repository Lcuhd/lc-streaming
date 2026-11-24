package com.example.ui.activation

import com.example.data.remote.LcPairingApiClient
import com.example.data.remote.PairingDeviceStatus
import com.example.data.remote.PairingStatusResult
import com.example.data.remote.PairingTokenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Controla emissao, validade e monitoramento do pareamento.
 * Nao altera a ativacao manual nem realiza navegacao.
 */
class PairingController(
    private val scope: CoroutineScope,
    private val apiClient: LcPairingApiClient = LcPairingApiClient(),
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow(PairingUiState())
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    private var requestJob: Job? = null
    private var countdownJob: Job? = null
    private var pollingJob: Job? = null
    private var generation = 0L

    fun requestToken(
        deviceId: String,
        key: String,
        platform: String,
        installId: String
    ) {
        val current = _state.value

        if (current.isLoading || current.hasValidToken) return
        if (deviceId.isBlank() || key.isBlank() || installId.isBlank()) return

        generation++
        val currentGeneration = generation

        pollingJob?.cancel()
        countdownJob?.cancel()
        requestJob?.cancel()

        _state.value = PairingUiState(isLoading = true)

        requestJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                apiClient.requestPairingToken(
                    deviceId = deviceId,
                    key = key,
                    platform = platform,
                    installId = installId
                )
            }

            if (!isActive || currentGeneration != generation) return@launch

            when (result) {
                is PairingTokenResult.Success -> {
                    val expiresAt = parseExpiration(result.expiresAt)

                    if (expiresAt == null || expiresAt <= nowMillis()) {
                        _state.value = PairingUiState(
                            errorCode = "invalid_expiration"
                        )
                    } else {
                        _state.value = PairingUiState(
                            pairingUrl = result.pairingUrl,
                            confirmationCode = result.code,
                            expiresAtMillis = expiresAt,
                            remainingSeconds = secondsLeft(expiresAt)
                        )
                        startCountdown(expiresAt, currentGeneration)
                    }
                }

                is PairingTokenResult.Error -> {
                    _state.value = PairingUiState(
                        errorCode = result.errorCode
                    )
                }
            }
        }
    }

    /**
     * Chamado quando o QR esta visivel.
     * Nao inicia consultas sem token valido.
     */
    fun startPolling(deviceId: String, key: String) {
        if (!_state.value.hasValidToken) return
        if (deviceId.isBlank() || key.isBlank()) return
        val currentStatus = _state.value.deviceStatus
        if (currentStatus == PairingDeviceStatus.ACTIVE ||
            currentStatus == PairingDeviceStatus.BLOCKED ||
            currentStatus == PairingDeviceStatus.EXPIRED) return
        if (pollingJob?.isActive == true) return

        val currentGeneration = generation
        val expiresAt = _state.value.expiresAtMillis ?: return

        pollingJob = scope.launch {
            _state.update { it.copy(isPolling = true) }

            try {
                while (isActive && currentGeneration == generation) {
                    if (nowMillis() >= expiresAt || !_state.value.hasValidToken) {
                        break
                    }

                    val result = withContext(Dispatchers.IO) {
                        apiClient.checkPairingDeviceStatus(deviceId, key)
                    }

                    if (!isActive || currentGeneration != generation) break

                    when (result) {
                        is PairingStatusResult.Success -> {
                            val newStatus = if (result.status == PairingDeviceStatus.NOT_REGISTERED) {
                                null
                            } else {
                                result.status
                            }

                            _state.update {
                                it.copy(
                                    deviceStatus = newStatus,
                                    errorCode = null
                                )
                            }

                            if (result.status == PairingDeviceStatus.ACTIVE ||
                                result.status == PairingDeviceStatus.BLOCKED ||
                                result.status == PairingDeviceStatus.EXPIRED) {
                                break
                            }
                        }

                        is PairingStatusResult.Error -> {
                            _state.update {
                                it.copy(errorCode = result.errorCode)
                            }

                            if (
                                result.httpCode == 429 ||
                                result.httpCode == 401
                            ) {
                                break
                            }
                        }
                    }

                    if (nowMillis() >= expiresAt) break
                    delay(10_000L)
                }
            } finally {
                if (currentGeneration == generation) {
                    _state.update { it.copy(isPolling = false) }
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _state.update { it.copy(isPolling = false) }
    }

    private fun startCountdown(expiresAt: Long, tokenGeneration: Long) {
        countdownJob?.cancel()

        countdownJob = scope.launch {
            while (isActive && tokenGeneration == generation) {
                val remaining = secondsLeft(expiresAt)

                if (remaining <= 0L) {
                    stopPolling()
                    _state.update {
                        it.copy(
                            remainingSeconds = 0L,
                            isExpired = true,
                            pairingUrl = null,
                            confirmationCode = null
                        )
                    }
                    break
                }

                _state.update {
                    it.copy(remainingSeconds = remaining)
                }

                delay(1000L)
            }
        }
    }

    private fun secondsLeft(expiresAt: Long): Long {
        val difference = expiresAt - nowMillis()
        return if (difference <= 0L) 0L else (difference + 999L) / 1000L
    }

    private fun parseExpiration(value: String): Long? {
        return try {
            val formatter = SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                Locale.US
            )
            formatter.timeZone = TimeZone.getTimeZone("UTC")
            formatter.isLenient = false
            formatter.parse(value)?.time
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Descarta o token e cancela o trabalho ao sair da tela.
     */
    fun stop() {
        generation++
        requestJob?.cancel()
        countdownJob?.cancel()
        pollingJob?.cancel()
        requestJob = null
        countdownJob = null
        pollingJob = null
        _state.value = PairingUiState()
    }
}