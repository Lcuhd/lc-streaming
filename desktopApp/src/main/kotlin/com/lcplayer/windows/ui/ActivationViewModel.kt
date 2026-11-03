package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamChannelSummary
import com.lcplayer.windows.model.LiveStreamsResult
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
import java.util.concurrent.ConcurrentHashMap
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
    // --- Campos de TV Ao Vivo por Categoria (Sub-Etapa 6.5A) ---
    val liveStreamsMap: Map<String, List<LiveStreamChannelSummary>> = emptyMap(),
    val loadingStreamCategoryIds: Set<String> = emptySet(),
    val liveStreamsErrorMap: Map<String, String> = emptyMap(),
    val selectedStreamId: String? = null,
    val channelSearchQuery: String = "",
    // -----------------------------------------------------------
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

    // Contador atômico de geração de requisições para categorias
    private val liveCategoriesRequestId = AtomicLong(0L)

    // Contadores de geração de requisições independentes por categoria de canais
    private val liveStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private fun nextStreamsRequestId(categoryId: String): Long {
        val counter = liveStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun invalidateAllStreamsRequests() {
        liveStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
    }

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
     * Ao sair de TV Ao Vivo, cancela requisições pendentes e libera os IDs do conjunto de carregamento.
     */
    fun openNavSection(section: AppNavSection) {
        val leavingLiveTv = section != AppNavSection.LIVE_TV && _uiState.value.currentNavSection == AppNavSection.LIVE_TV

        if (leavingLiveTv) {
            liveCategoriesRequestId.incrementAndGet()
            invalidateAllStreamsRequests()
        }

        _uiState.value = _uiState.value.copy(
            currentNavSection = section,
            isLoadingLiveCategories = if (section != AppNavSection.LIVE_TV) false else _uiState.value.isLoadingLiveCategories,
            loadingStreamCategoryIds = if (leavingLiveTv) emptySet() else _uiState.value.loadingStreamCategoryIds
        )

        if (section == AppNavSection.LIVE_TV) {
            if (_uiState.value.liveCategories.isEmpty() && !_uiState.value.isLoadingLiveCategories) {
                loadLiveCategoriesForSelectedList(forceRefresh = false)
            }
        }
    }

    /**
     * Consulta as categorias reais de TV ao vivo sob demanda para a lista selecionada.
     * Com forceRefresh = true, limpa também os caches e seleções de canais desatualizados.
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
        if ((currentState.isLoadingLiveCategories || currentState.liveCategories.isNotEmpty()) && !forceRefresh) return

        val requestId = liveCategoriesRequestId.incrementAndGet()

        if (forceRefresh) {
            invalidateAllStreamsRequests()
        }

        _uiState.value = _uiState.value.copy(
            isLoadingLiveCategories = true,
            liveCategoriesErrorMessage = null,
            liveStreamsMap = if (forceRefresh) emptyMap() else currentState.liveStreamsMap,
            loadingStreamCategoryIds = if (forceRefresh) emptySet() else currentState.loadingStreamCategoryIds,
            liveStreamsErrorMap = if (forceRefresh) emptyMap() else currentState.liveStreamsErrorMap,
            selectedStreamId = if (forceRefresh) null else currentState.selectedStreamId
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchLiveCategoriesForList(targetListId)

            // PÓS-VERIFICAÇÃO DETERMINÍSTICA DE GERAÇÃO E AUTORIZAÇÃO:
            val latestState = _uiState.value
            if (requestId != liveCategoriesRequestId.get() ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.LIVE_TV ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                return@launch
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
     * Consulta os canais de TV ao vivo sob demanda para a categoria especificada.
     * Implementa cache em memória por categoryId, controle de concorrência por categoria e descarte de respostas obsoletas.
     */
    fun loadLiveStreamsForCategory(
        categoryId: String,
        categoryName: String,
        forceRefresh: Boolean = false
    ) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                liveStreamsErrorMap = currentState.liveStreamsErrorMap + (categoryId to "Dispositivo não está ativo ou não foi verificado online"),
                loadingStreamCategoryIds = currentState.loadingStreamCategoryIds - categoryId
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                liveStreamsErrorMap = currentState.liveStreamsErrorMap + (categoryId to "Nenhuma lista ativa selecionada"),
                loadingStreamCategoryIds = currentState.loadingStreamCategoryIds - categoryId
            )
            return
        }

        // Evita requisição duplicada se esta categoria específica já estiver carregando
        if (currentState.loadingStreamCategoryIds.contains(categoryId)) return

        // Verifica cache em memória (se já existir e forceRefresh = false, não consulta novamente)
        if (!forceRefresh && currentState.liveStreamsMap.containsKey(categoryId)) return

        val requestId = nextStreamsRequestId(categoryId)

        _uiState.value = _uiState.value.copy(
            loadingStreamCategoryIds = currentState.loadingStreamCategoryIds + categoryId,
            liveStreamsErrorMap = currentState.liveStreamsErrorMap - categoryId
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchLiveStreamsForCategory(targetListId, categoryId, categoryName)

            val latestState = _uiState.value
            val currentCounter = liveStreamsRequestIdMap[categoryId]?.get() ?: 0L

            if (requestId != currentCounter ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.LIVE_TV ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                // Descarta resposta atrasada de requisição obsoleta e limpa o ID do conjunto de carregamento
                if (requestId == currentCounter) {
                    _uiState.value = _uiState.value.copy(
                        loadingStreamCategoryIds = _uiState.value.loadingStreamCategoryIds - categoryId
                    )
                }
                return@launch
            }

            when (result) {
                is LiveStreamsResult.Success -> {
                    val isCurrentCat = _uiState.value.selectedLiveCategoryId == categoryId
                    val currentStreamId = _uiState.value.selectedStreamId

                    val newStreamId = if (isCurrentCat) {
                        if (currentStreamId != null && result.channels.any { it.streamId == currentStreamId }) {
                            currentStreamId // Preserva a seleção válida existente
                        } else {
                            result.channels.firstOrNull()?.streamId // Seleciona o 1º canal disponível ou null se vazio
                        }
                    } else {
                        currentStreamId
                    }

                    _uiState.value = _uiState.value.copy(
                        liveStreamsMap = _uiState.value.liveStreamsMap + (categoryId to result.channels),
                        loadingStreamCategoryIds = _uiState.value.loadingStreamCategoryIds - categoryId,
                        liveStreamsErrorMap = _uiState.value.liveStreamsErrorMap - categoryId,
                        selectedStreamId = newStreamId
                    )
                }
                is LiveStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingStreamCategoryIds = _uiState.value.loadingStreamCategoryIds - categoryId,
                        liveStreamsErrorMap = _uiState.value.liveStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
                is LiveStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingStreamCategoryIds = _uiState.value.loadingStreamCategoryIds - categoryId,
                        liveStreamsErrorMap = _uiState.value.liveStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
            }
        }
    }

    /**
     * Seleciona uma categoria de TV ao vivo e carrega seus canais sob demanda.
     * Atualiza o selectedStreamId para o primeiro canal da nova categoria (se já disponível em cache).
     */
    fun selectLiveCategory(categoryId: String) {
        val catObj = _uiState.value.liveCategories.firstOrNull { it.id == categoryId }
        if (catObj != null) {
            val cachedChannels = _uiState.value.liveStreamsMap[categoryId]
            val newSelectedStreamId = cachedChannels?.firstOrNull()?.streamId

            _uiState.value = _uiState.value.copy(
                selectedLiveCategoryId = categoryId,
                selectedStreamId = newSelectedStreamId
            )
            loadLiveStreamsForCategory(categoryId = catObj.id, categoryName = catObj.name)
        }
    }

    /**
     * Seleciona um canal de TV ao vivo, desde que ele pertença aos canais carregados da categoria ativa atual.
     */
    fun selectStreamChannel(streamId: String) {
        val currentCatId = _uiState.value.selectedLiveCategoryId ?: return
        val currentCatChannels = _uiState.value.liveStreamsMap[currentCatId] ?: emptyList()
        val channelBelongsToCurrentCat = currentCatChannels.any { it.streamId == streamId }

        if (channelBelongsToCurrentCat) {
            _uiState.value = _uiState.value.copy(selectedStreamId = streamId)
        }
    }

    /**
     * Atualiza a busca por nome de canal.
     */
    fun updateChannelSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(channelSearchQuery = query)
    }

    /**
     * Seleciona uma lista e navega para a tela Home.
     */
    fun selectListAndOpenHome(listId: String) {
        val listExists = _uiState.value.listSummaries.any { it.id == listId }
        if (listExists) {
            val isNewList = _uiState.value.selectedListId != listId
            if (isNewList) {
                liveCategoriesRequestId.incrementAndGet()
                invalidateAllStreamsRequests()
            }
            _uiState.value = _uiState.value.copy(
                selectedListId = listId,
                isHomeActive = true,
                currentNavSection = AppNavSection.HOME,
                liveCategories = if (isNewList) emptyList() else _uiState.value.liveCategories,
                selectedLiveCategoryId = if (isNewList) null else _uiState.value.selectedLiveCategoryId,
                liveCategoriesErrorMessage = if (isNewList) null else _uiState.value.liveCategoriesErrorMessage,
                isLoadingLiveCategories = if (isNewList) false else _uiState.value.isLoadingLiveCategories,
                liveStreamsMap = if (isNewList) emptyMap() else _uiState.value.liveStreamsMap,
                loadingStreamCategoryIds = if (isNewList) emptySet() else _uiState.value.loadingStreamCategoryIds,
                liveStreamsErrorMap = if (isNewList) emptyMap() else _uiState.value.liveStreamsErrorMap,
                selectedStreamId = if (isNewList) null else _uiState.value.selectedStreamId,
                channelSearchQuery = if (isNewList) "" else _uiState.value.channelSearchQuery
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
        liveCategoriesRequestId.incrementAndGet()
        invalidateAllStreamsRequests()
        _uiState.value = _uiState.value.copy(
            isHomeActive = false,
            currentNavSection = AppNavSection.HOME,
            isLoadingLiveCategories = false,
            loadingStreamCategoryIds = emptySet()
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
                        updatedSummaries.size == 1 -> {
                            nextSelectedId = updatedSummaries[0].id
                            shouldAutoOpenHome = true
                        }
                        updatedSummaries.size >= 2 && validPrimaryId != null -> {
                            nextSelectedId = validPrimaryId
                            shouldAutoOpenHome = true
                        }
                        updatedSummaries.size >= 2 -> {
                            nextSelectedId = _uiState.value.selectedListId?.takeIf { id -> updatedSummaries.any { it.id == id } }
                                ?: updatedSummaries[0].id
                            shouldAutoOpenHome = false
                        }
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
                    liveCategoriesRequestId.incrementAndGet()
                    invalidateAllStreamsRequests()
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
                    liveStreamsMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.liveStreamsMap,
                    loadingStreamCategoryIds = if (listChangedOrRemoved) emptySet() else _uiState.value.loadingStreamCategoryIds,
                    liveStreamsErrorMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.liveStreamsErrorMap,
                    selectedStreamId = if (listChangedOrRemoved) null else _uiState.value.selectedStreamId,
                    channelSearchQuery = if (listChangedOrRemoved) "" else _uiState.value.channelSearchQuery,
                    networkErrorMessage = null,
                    listErrorMessage = checkResult.listErrorMessage
                )
            }
            is DeviceCheckResult.Error -> {
                liveCategoriesRequestId.incrementAndGet()
                invalidateAllStreamsRequests()
                _uiState.value = _uiState.value.copy(
                    credentials = reloadedCreds,
                    listSummaries = emptyList(),
                    selectedListId = null,
                    isHomeActive = false,
                    isOnlineConfirmed = false,
                    liveCategories = emptyList(),
                    selectedLiveCategoryId = null,
                    isLoadingLiveCategories = false,
                    liveStreamsMap = emptyMap(),
                    loadingStreamCategoryIds = emptySet(),
                    liveStreamsErrorMap = emptyMap(),
                    selectedStreamId = null,
                    channelSearchQuery = "",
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
