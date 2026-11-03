package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.repository.DeviceCheckResult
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
    val listSummaries: List<DeviceListSummary> = emptyList(),
    val selectedListId: String? = null,
    val isLoadingLocal: Boolean = false,
    val isCheckingOnline: Boolean = false,
    val isOnlineConfirmed: Boolean = false,
    val storageErrorMessage: String? = null,
    val networkErrorMessage: String? = null,
    val listErrorMessage: String? = null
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
                // Inicia operação coordenada online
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

    fun selectList(listId: String) {
        val listExists = _uiState.value.listSummaries.any { it.id == listId }
        if (listExists) {
            _uiState.value = _uiState.value.copy(selectedListId = listId)
        }
    }

    private suspend fun checkStatusOnlineInternal() {
        if (_uiState.value.isCheckingOnline) return // Proteção contra requisições concorrentes ou duplicadas
        if (_uiState.value.credentials == null) return

        _uiState.value = _uiState.value.copy(
            isCheckingOnline = true,
            networkErrorMessage = null,
            listErrorMessage = null
        )

        val checkResult = repository.checkDeviceStatusAndListsOnline()
        val reloadedCreds = repository.getDeviceCredentials()
        val updatedSummaries = repository.getListSummaries()

        when (checkResult) {
            is DeviceCheckResult.Success -> {
                // Se a lista selecionada anteriormente não existir mais nas novas listas, reseta seleção
                val currentSelected = _uiState.value.selectedListId
                val validSelected = if (updatedSummaries.any { it.id == currentSelected }) currentSelected else updatedSummaries.firstOrNull()?.id

                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = updatedSummaries,
                    selectedListId = validSelected,
                    isCheckingOnline = false,
                    isOnlineConfirmed = true,
                    networkErrorMessage = null,
                    listErrorMessage = checkResult.listErrorMessage
                )
            }
            is DeviceCheckResult.Error -> {
                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = emptyList(), // Descarta metadados de listas em caso de falha de conexão com o servidor
                    selectedListId = null,
                    isCheckingOnline = false,
                    isOnlineConfirmed = false,
                    networkErrorMessage = checkResult.displayMessage,
                    listErrorMessage = null
                )
            }
        }
    }

    fun clearNetworkError() {
        _uiState.value = _uiState.value.copy(networkErrorMessage = null, listErrorMessage = null)
    }
}
