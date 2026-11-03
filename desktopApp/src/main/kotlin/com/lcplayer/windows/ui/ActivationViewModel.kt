package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.ActivationStatus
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
    val primaryListId: String? = null,
    val isHomeActive: Boolean = false,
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
                val savedPrimary = repository.getPrimaryListId()
                _uiState.value = _uiState.value.copy(
                    credentials = creds,
                    primaryListId = savedPrimary,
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

    /**
     * Seleciona uma lista e navega para a tela Home.
     */
    fun selectListAndOpenHome(listId: String) {
        val listExists = _uiState.value.listSummaries.any { it.id == listId }
        if (listExists) {
            _uiState.value = _uiState.value.copy(
                selectedListId = listId,
                isHomeActive = true
            )
        }
    }

    /**
     * Define ou remove uma lista como a preferência principal no disco.
     */
    fun togglePrimaryList(listId: String) {
        val currentPrimary = _uiState.value.primaryListId
        val newPrimary = if (currentPrimary == listId) null else listId
        repository.savePrimaryListId(newPrimary)
        _uiState.value = _uiState.value.copy(primaryListId = newPrimary)
    }

    /**
     * Retorna da Home para a tela de seleção Minhas Listas sem alterar a preferência salva.
     */
    fun returnToListsFromHome() {
        _uiState.value = _uiState.value.copy(isHomeActive = false)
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
        val savedPrimaryId = repository.getPrimaryListId()

        when (checkResult) {
            is DeviceCheckResult.Success -> {
                // Valida se a preferência salva permanece presente nas listas ativas retornadas
                val validPrimaryId = if (savedPrimaryId != null && updatedSummaries.any { it.id == savedPrimaryId }) {
                    savedPrimaryId
                } else {
                    if (savedPrimaryId != null) {
                        repository.savePrimaryListId(null) // Invalida preferência inexistente/removida
                    }
                    null
                }

                var nextSelectedId: String? = null
                var shouldAutoOpenHome = false

                if (checkResult.activationStatus == ActivationStatus.ACTIVE) {
                    when {
                        // Regra 1: Exatamente 1 lista ativa -> Seleciona automaticamente e abre Home
                        updatedSummaries.size == 1 -> {
                            nextSelectedId = updatedSummaries[0].id
                            shouldAutoOpenHome = true
                        }
                        // Regra 2: 2+ listas com lista principal válida -> Seleciona principal e abre Home
                        updatedSummaries.size >= 2 && validPrimaryId != null -> {
                            nextSelectedId = validPrimaryId
                            shouldAutoOpenHome = true
                        }
                        // Regra 3: 2+ listas sem lista principal -> Exibe Minhas Listas
                        updatedSummaries.size >= 2 -> {
                            nextSelectedId = _uiState.value.selectedListId?.takeIf { id -> updatedSummaries.any { it.id == id } }
                                ?: updatedSummaries[0].id
                            shouldAutoOpenHome = false
                        }
                        // Regra 4: 0 listas -> Exibe Minhas Listas
                        else -> {
                            nextSelectedId = null
                            shouldAutoOpenHome = false
                        }
                    }
                }

                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = updatedSummaries,
                    selectedListId = nextSelectedId,
                    primaryListId = validPrimaryId,
                    isHomeActive = shouldAutoOpenHome,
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
                    isHomeActive = false,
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
