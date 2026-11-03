package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.XtreamCategorySummary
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
import java.util.concurrent.atomic.AtomicLong

enum class AppNavSection {
    HOME,
    LIVE_TV,
    VOD,
    SERIES
}

data class ActivationUiState(
    val credentials: DeviceCredentials? = null,
    val listSummaries: List<DeviceListSummary> = emptyList(),
    val selectedListId: String? = null,
    val primaryListId: String? = null,
    val isHomeActive: Boolean = false,
    val currentNavSection: AppNavSection = AppNavSection.HOME,
    val liveCategories: List<XtreamCategorySummary> = emptyList(),
    val selectedLiveCategoryId: String? = null,
    val isLoadingLiveCategories: Boolean = false,
    val liveCategoriesErrorMessage: String? = null,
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

    // Contador atômico de geração de requisições para descarte de respostas obsoletas/atrasadas
    private val liveCategoriesRequestId = AtomicLong(0L)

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
     * Alterna a seção principal de navegação do aplicativo.
     * Caso navegue para TV Ao Vivo e as categorias não tenham sido carregadas, dispara o carregamento sob demanda.
     */
    fun openNavSection(section: AppNavSection) {
        if (section != AppNavSection.LIVE_TV && _uiState.value.currentNavSection == AppNavSection.LIVE_TV) {
            liveCategoriesRequestId.incrementAndGet() // Cancela requisição pendente ao sair de TV Online
        }

        _uiState.value = _uiState.value.copy(
            currentNavSection = section,
            isLoadingLiveCategories = if (section != AppNavSection.LIVE_TV) false else _uiState.value.isLoadingLiveCategories
        )

        if (section == AppNavSection.LIVE_TV) {
            if (_uiState.value.liveCategories.isEmpty() && !_uiState.value.isLoadingLiveCategories) {
                loadLiveCategoriesForSelectedList(forceRefresh = false)
            }
        }
    }

    /**
     * Consulta as categorias reais de TV ao vivo sob demanda para a lista selecionada.
     * Exige estritamente selectedListId não nulo e autorizado.
     * @param forceRefresh se verdadeiro, força a atualização dos dados ignorando o cache de categorias em memória.
     */
    fun loadLiveCategoriesForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        // Exige dispositivo ativo e verificação online confirmada
        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                liveCategories = emptyList(),
                selectedLiveCategoryId = null,
                isLoadingLiveCategories = false,
                liveCategoriesErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        // Rejeita estritamente quando não houver lista selecionada explícita (sem fallback automático)
        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                liveCategories = emptyList(),
                selectedLiveCategoryId = null,
                isLoadingLiveCategories = false,
                liveCategoriesErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        // Proteção contra requisições duplicadas se já estiver carregando ou se as categorias já estão carregadas (exceto se forceRefresh = true)
        if (currentState.isLoadingLiveCategories || (currentState.liveCategories.isNotEmpty() && !forceRefresh)) return

        val requestId = liveCategoriesRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingLiveCategories = true,
            liveCategoriesErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchLiveCategoriesForList(targetListId)

            // PÓS-VERIFICAÇÃO DETERMINÍSTICA DE GERAÇÃO E AUTORIZAÇÃO:
            // Descarta a resposta se uma nova requisição foi disparada, se a lista mudou, se saiu da seção TV Online ou se a autorização foi perdida
            val latestState = _uiState.value
            if (requestId != liveCategoriesRequestId.get() ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.LIVE_TV ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                return@launch // Descarta resposta atrasada de requisição obsoleta
            }

            when (result) {
                is LiveCategoriesResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        liveCategories = result.categories,
                        selectedLiveCategoryId = result.categories.firstOrNull()?.id,
                        isLoadingLiveCategories = false,
                        liveCategoriesErrorMessage = null
                    )
                }
                is LiveCategoriesResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        liveCategories = emptyList(),
                        selectedLiveCategoryId = null,
                        isLoadingLiveCategories = false,
                        liveCategoriesErrorMessage = result.displayMessage
                    )
                }
                is LiveCategoriesResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        liveCategories = emptyList(),
                        selectedLiveCategoryId = null,
                        isLoadingLiveCategories = false,
                        liveCategoriesErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Seleciona uma categoria de TV ao vivo.
     */
    fun selectLiveCategory(categoryId: String) {
        if (_uiState.value.liveCategories.any { it.id == categoryId }) {
            _uiState.value = _uiState.value.copy(selectedLiveCategoryId = categoryId)
        }
    }

    /**
     * Seleciona uma lista e navega para a tela Home.
     */
    fun selectListAndOpenHome(listId: String) {
        val listExists = _uiState.value.listSummaries.any { it.id == listId }
        if (listExists) {
            val isNewList = _uiState.value.selectedListId != listId
            if (isNewList) {
                liveCategoriesRequestId.incrementAndGet() // Cancela requisições em andamento da lista antiga
            }
            _uiState.value = _uiState.value.copy(
                selectedListId = listId,
                isHomeActive = true,
                currentNavSection = AppNavSection.HOME,
                liveCategories = if (isNewList) emptyList() else _uiState.value.liveCategories,
                selectedLiveCategoryId = if (isNewList) null else _uiState.value.selectedLiveCategoryId,
                liveCategoriesErrorMessage = if (isNewList) null else _uiState.value.liveCategoriesErrorMessage,
                isLoadingLiveCategories = if (isNewList) false else _uiState.value.isLoadingLiveCategories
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
        liveCategoriesRequestId.incrementAndGet() // Invalida consultas ativas
        _uiState.value = _uiState.value.copy(
            isHomeActive = false,
            currentNavSection = AppNavSection.HOME,
            isLoadingLiveCategories = false
        )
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

                val listChangedOrRemoved = nextSelectedId != _uiState.value.selectedListId ||
                        checkResult.activationStatus != ActivationStatus.ACTIVE ||
                        nextSelectedId == null

                if (listChangedOrRemoved) {
                    liveCategoriesRequestId.incrementAndGet() // Cancela requisições ativas da lista antiga/revogada
                }

                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = updatedSummaries,
                    selectedListId = nextSelectedId,
                    primaryListId = validPrimaryId,
                    isHomeActive = shouldAutoOpenHome,
                    isCheckingOnline = false,
                    isOnlineConfirmed = true,
                    liveCategories = if (listChangedOrRemoved) emptyList() else _uiState.value.liveCategories,
                    selectedLiveCategoryId = if (listChangedOrRemoved) null else _uiState.value.selectedLiveCategoryId,
                    liveCategoriesErrorMessage = if (listChangedOrRemoved) null else _uiState.value.liveCategoriesErrorMessage,
                    isLoadingLiveCategories = if (listChangedOrRemoved) false else _uiState.value.isLoadingLiveCategories,
                    networkErrorMessage = null,
                    listErrorMessage = checkResult.listErrorMessage
                )
            }
            is DeviceCheckResult.Error -> {
                liveCategoriesRequestId.incrementAndGet() // Cancela requisições em andamento
                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = emptyList(), // Descarta metadados de listas em caso de falha de conexão com o servidor
                    selectedListId = null,
                    isHomeActive = false,
                    isOnlineConfirmed = false,
                    liveCategories = emptyList(),
                    selectedLiveCategoryId = null,
                    isLoadingLiveCategories = false,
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
