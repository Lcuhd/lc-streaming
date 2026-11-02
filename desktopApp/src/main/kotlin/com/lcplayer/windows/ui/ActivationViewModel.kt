package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.network.WindowsLcAdminResponse
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActivationUiState(
    val credentials: DeviceCredentials? = null,
    val isLoadingLocal: Boolean = false,
    val isCheckingOnline: Boolean = false,
    val isOnlineConfirmed: Boolean = false,
    val storageErrorMessage: String? = null,
    val networkErrorMessage: String? = null
)

class ActivationViewModel(
    private val repository: WindowsDeviceRepository,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob()),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val _uiState = MutableStateFlow(ActivationUiState())
    val uiState: StateFlow<ActivationUiState> = _uiState.asStateFlow()

    fun initialize() {
        if (_uiState.value.credentials != null || _uiState.value.isLoadingLocal) return

        _uiState.value = _uiState.value.copy(isLoadingLocal = true, storageErrorMessage = null)

        scope.launch(ioDispatcher) {
            try {
                val creds = repository.getDeviceCredentials()
                _uiState.value = _uiState.value.copy(
                    credentials = creds,
                    isLoadingLocal = false,
                    storageErrorMessage = null,
                    isOnlineConfirmed = false
                )
                // Inicia verificação online em segundo plano após carregar a identidade
                checkStatusOnlineInternal()
            } catch (e: IdentityCorruptedException) {
                _uiState.value = _uiState.value.copy(
                    isLoadingLocal = false,
                    storageErrorMessage = "O arquivo de identidade salvo (%APPDATA%\\LCPlayer\\identity.json) está corrompido ou com formato inválido. Por razões de segurança, os dados existentes não foram sobrescritos."
                )
            } catch (e: IdentityStorageException) {
                _uiState.value = _uiState.value.copy(
                    isLoadingLocal = false,
                    storageErrorMessage = "Falha de acesso ao armazenamento de identidade do sistema (%APPDATA%\\LCPlayer). Verifique as permissões da pasta."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingLocal = false,
                    storageErrorMessage = "Erro inesperado ao inicializar a identidade do dispositivo."
                )
            }
        }
    }

    fun checkStatusOnline() {
        scope.launch(ioDispatcher) {
            checkStatusOnlineInternal()
        }
    }

    private suspend fun checkStatusOnlineInternal() {
        if (_uiState.value.isCheckingOnline) return // Proteção contra requisições concorrentes ou duplicadas
        if (_uiState.value.credentials == null) return

        _uiState.value = _uiState.value.copy(
            isCheckingOnline = true,
            networkErrorMessage = null
        )

        val response = repository.checkDeviceStatusOnline()
        val reloadedCreds = repository.getDeviceCredentials()

        when (response) {
            is WindowsLcAdminResponse.Success -> {
                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    isCheckingOnline = false,
                    isOnlineConfirmed = true,
                    networkErrorMessage = null
                )
            }
            is WindowsLcAdminResponse.Error -> {
                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds, // Preserva credenciais e status salvo anteriormente
                    isCheckingOnline = false,
                    isOnlineConfirmed = false,
                    networkErrorMessage = response.displayMessage
                )
            }
        }
    }

    fun clearNetworkError() {
        _uiState.value = _uiState.value.copy(networkErrorMessage = null)
    }
}
