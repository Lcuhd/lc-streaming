package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamChannelSummary
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.ShortEpgFetchResult
import com.lcplayer.windows.model.ShortEpgState
import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetails
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.model.VodStreamsResult
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.repository.DeviceCheckResult
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    // --- Campos de Busca Global de Canais (Sub-Etapa 6.5B - Fase 1 Refinada) ---
    val allLiveStreams: List<LiveStreamChannelSummary> = emptyList(),
    val hasLoadedAllLiveStreams: Boolean = false,
    val isLoadingAllLiveStreams: Boolean = false,
    val allLiveStreamsErrorMessage: String? = null,
    // --- Mapeamento de EPG curto por stream_id (Etapa 8.2 / 8.3) ---
    val channelEpgStates: Map<String, ShortEpgState> = emptyMap(),
    // --- Campos de Filmes VOD por Categoria (Etapa 9.1 / 9.2) ---
    val vodCategories: List<XtreamCategorySummary> = emptyList(),
    val selectedVodCategoryId: String? = null,
    val isLoadingVodCategories: Boolean = false,
    val vodCategoriesErrorMessage: String? = null,
    val vodStreamsMap: Map<String, List<VodMovie>> = emptyMap(),
    val loadingVodCategoryIds: Set<String> = emptySet(),
    val vodStreamsErrorMap: Map<String, String> = emptyMap(),
    val selectedVodStreamId: String? = null,
    val vodSearchQuery: String = "",
    val allVodStreams: List<VodMovie> = emptyList(),
    val hasLoadedAllVodStreams: Boolean = false,
    val isLoadingAllVodStreams: Boolean = false,
    val allVodStreamsErrorMessage: String? = null,
    // --- Detalhes do Filme VOD e Navegação para Tela Própria (Etapa 9.2 / 9.3A) ---
    val vodDetailsMap: Map<String, VodDetails> = emptyMap(),
    val isViewingVodDetails: Boolean = false,
    val isLoadingVodDetails: Boolean = false,
    val vodDetailsErrorMessage: String? = null,
    val isPlayingVodMovie: Boolean = false,
    // --- Estado de Tela Cheia Real (Etapa 7.2C) ---
    val isFullscreen: Boolean = false,
    // -----------------------------------------------------------------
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

    // Cache em memória de EPG por streamId (válido por 15 minutos)
    private val epgCache = ConcurrentHashMap<String, Pair<Long, ShortEpgState>>()
    private var epgFetchJob: Job? = null

    // Cache em memória de Detalhes de VOD por streamId
    private val vodDetailsCache = ConcurrentHashMap<String, VodDetails>()

    // Contadores atômicos de requisições
    private val liveCategoriesRequestId = AtomicLong(0L)
    private val allLiveStreamsRequestId = AtomicLong(0L)
    private val liveStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private val vodCategoriesRequestId = AtomicLong(0L)
    private val allVodStreamsRequestId = AtomicLong(0L)
    private val vodStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private fun nextStreamsRequestId(categoryId: String): Long {
        val counter = liveStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun nextVodStreamsRequestId(categoryId: String): Long {
        val counter = vodStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun invalidateAllStreamsRequests() {
        liveStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
        allLiveStreamsRequestId.incrementAndGet()
        vodStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
        allVodStreamsRequestId.incrementAndGet()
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
     * Alterna a seção principal de navegação do aplicativo (HOME, LIVE_TV, VOD, SERIES).
     */
    fun openNavSection(section: AppNavSection) {
        val leavingLiveTv = section != AppNavSection.LIVE_TV && _uiState.value.currentNavSection == AppNavSection.LIVE_TV

        if (leavingLiveTv) {
            liveCategoriesRequestId.incrementAndGet()
            invalidateAllStreamsRequests()
            epgFetchJob?.cancel()
        }

        _uiState.value = _uiState.value.copy(
            currentNavSection = section,
            isLoadingLiveCategories = if (section != AppNavSection.LIVE_TV) false else _uiState.value.isLoadingLiveCategories,
            loadingStreamCategoryIds = if (leavingLiveTv) emptySet() else _uiState.value.loadingStreamCategoryIds,
            isLoadingAllLiveStreams = if (leavingLiveTv) false else _uiState.value.isLoadingAllLiveStreams,
            isViewingVodDetails = if (section != AppNavSection.VOD) false else _uiState.value.isViewingVodDetails,
            isPlayingVodMovie = if (section != AppNavSection.VOD) false else _uiState.value.isPlayingVodMovie,
            isFullscreen = if (leavingLiveTv) false else _uiState.value.isFullscreen
        )

        if (section == AppNavSection.LIVE_TV) {
            if (_uiState.value.liveCategories.isEmpty() && !_uiState.value.isLoadingLiveCategories) {
                loadLiveCategoriesForSelectedList(forceRefresh = false)
            }
        } else if (section == AppNavSection.VOD) {
            if (_uiState.value.vodCategories.isEmpty() && !_uiState.value.isLoadingVodCategories) {
                loadVodCategoriesForSelectedList(forceRefresh = false)
            }
        }
    }

    /**
     * Alterna o estado de tela cheia real (Fullscreen) do aplicativo.
     */
    fun toggleFullscreen() {
        _uiState.value = _uiState.value.copy(isFullscreen = !_uiState.value.isFullscreen)
    }

    fun setFullscreen(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isFullscreen = enabled)
    }

    /**
     * Inicia a reprodução real do filme VOD selecionado no VLCJ (Etapa 9.3A).
     */
    fun startPlayingVodMovie() {
        _uiState.value = _uiState.value.copy(isPlayingVodMovie = true)
    }

    /**
     * Encerra a reprodução do filme VOD e retorna para a tela de detalhes.
     */
    fun stopPlayingVodMovie() {
        _uiState.value = _uiState.value.copy(
            isPlayingVodMovie = false,
            isFullscreen = false
        )
    }

    /**
     * Consulta as categorias reais de TV ao vivo sob demanda para a lista selecionada.
     */
    fun loadLiveCategoriesForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                liveCategories = emptyList(),
                selectedLiveCategoryId = null,
                isLoadingLiveCategories = false,
                liveCategoriesErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                liveCategories = emptyList(),
                selectedLiveCategoryId = null,
                isLoadingLiveCategories = false,
                liveCategoriesErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if ((currentState.isLoadingLiveCategories || currentState.liveCategories.isNotEmpty()) && !forceRefresh) return

        val requestId = liveCategoriesRequestId.incrementAndGet()

        if (forceRefresh) {
            invalidateAllStreamsRequests()
            epgCache.clear()
            epgFetchJob?.cancel()
        }

        _uiState.value = _uiState.value.copy(
            isLoadingLiveCategories = true,
            liveCategoriesErrorMessage = null,
            liveStreamsMap = if (forceRefresh) emptyMap() else currentState.liveStreamsMap,
            loadingStreamCategoryIds = if (forceRefresh) emptySet() else currentState.loadingStreamCategoryIds,
            liveStreamsErrorMap = if (forceRefresh) emptyMap() else currentState.liveStreamsErrorMap,
            selectedStreamId = if (forceRefresh) null else currentState.selectedStreamId,
            allLiveStreams = if (forceRefresh) emptyList() else currentState.allLiveStreams,
            hasLoadedAllLiveStreams = if (forceRefresh) false else currentState.hasLoadedAllLiveStreams,
            isLoadingAllLiveStreams = if (forceRefresh) false else currentState.isLoadingAllLiveStreams,
            allLiveStreamsErrorMessage = if (forceRefresh) null else currentState.allLiveStreamsErrorMessage,
            channelEpgStates = if (forceRefresh) emptyMap() else currentState.channelEpgStates
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchLiveCategoriesForList(targetListId)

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

        if (currentState.loadingStreamCategoryIds.contains(categoryId)) return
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
                            currentStreamId
                        } else {
                            result.channels.firstOrNull()?.streamId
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
     * Consulta o catálogo completo de canais de TV ao vivo sob demanda para a lista selecionada.
     */
    fun loadAllLiveStreamsForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                allLiveStreams = emptyList(),
                hasLoadedAllLiveStreams = false,
                isLoadingAllLiveStreams = false,
                allLiveStreamsErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                allLiveStreams = emptyList(),
                hasLoadedAllLiveStreams = false,
                isLoadingAllLiveStreams = false,
                allLiveStreamsErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if (currentState.isLoadingAllLiveStreams || (currentState.hasLoadedAllLiveStreams && !forceRefresh)) return

        val requestId = allLiveStreamsRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingAllLiveStreams = true,
            allLiveStreamsErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchAllLiveStreams(targetListId)

            val latestState = _uiState.value
            val isRequestCurrent = requestId == allLiveStreamsRequestId.get()

            if (!isRequestCurrent ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.LIVE_TV ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (isRequestCurrent) {
                    _uiState.value = _uiState.value.copy(isLoadingAllLiveStreams = false)
                }
                return@launch
            }

            when (result) {
                is LiveStreamsResult.Success -> {
                    val streamsByCat = result.channels.groupBy { it.categoryId ?: "" }
                    val currentMap = _uiState.value.liveStreamsMap
                    val updatedMap = currentMap + streamsByCat.filterKeys { it.isNotBlank() }

                    _uiState.value = _uiState.value.copy(
                        allLiveStreams = result.channels,
                        hasLoadedAllLiveStreams = true,
                        liveStreamsMap = updatedMap,
                        isLoadingAllLiveStreams = false,
                        allLiveStreamsErrorMessage = null
                    )
                }
                is LiveStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        allLiveStreams = emptyList(),
                        hasLoadedAllLiveStreams = false,
                        isLoadingAllLiveStreams = false,
                        allLiveStreamsErrorMessage = result.displayMessage
                    )
                }
                is LiveStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        allLiveStreams = emptyList(),
                        hasLoadedAllLiveStreams = false,
                        isLoadingAllLiveStreams = false,
                        allLiveStreamsErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Consulta as categorias reais de Filmes VOD sob demanda para a lista selecionada.
     */
    fun loadVodCategoriesForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                vodCategories = emptyList(),
                selectedVodCategoryId = null,
                isLoadingVodCategories = false,
                vodCategoriesErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                vodCategories = emptyList(),
                selectedVodCategoryId = null,
                isLoadingVodCategories = false,
                vodCategoriesErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if ((currentState.isLoadingVodCategories || currentState.vodCategories.isNotEmpty()) && !forceRefresh) return

        val requestId = vodCategoriesRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingVodCategories = true,
            vodCategoriesErrorMessage = null,
            vodStreamsMap = if (forceRefresh) emptyMap() else currentState.vodStreamsMap,
            loadingVodCategoryIds = if (forceRefresh) emptySet() else currentState.loadingVodCategoryIds,
            vodStreamsErrorMap = if (forceRefresh) emptyMap() else currentState.vodStreamsErrorMap,
            selectedVodStreamId = if (forceRefresh) null else currentState.selectedVodStreamId,
            allVodStreams = if (forceRefresh) emptyList() else currentState.allVodStreams,
            hasLoadedAllVodStreams = if (forceRefresh) false else currentState.hasLoadedAllVodStreams,
            isLoadingAllVodStreams = if (forceRefresh) false else currentState.isLoadingAllVodStreams,
            allVodStreamsErrorMessage = if (forceRefresh) null else currentState.allVodStreamsErrorMessage,
            vodDetailsMap = if (forceRefresh) emptyMap() else currentState.vodDetailsMap,
            isViewingVodDetails = if (forceRefresh) false else currentState.isViewingVodDetails,
            isPlayingVodMovie = if (forceRefresh) false else currentState.isPlayingVodMovie
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchVodCategoriesForList(targetListId)

            val latestState = _uiState.value
            if (requestId != vodCategoriesRequestId.get() ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.VOD ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                return@launch
            }

            when (result) {
                is VodCategoriesResult.Success -> {
                    val firstCatId = result.categories.firstOrNull()?.id
                    _uiState.value = _uiState.value.copy(
                        vodCategories = result.categories,
                        selectedVodCategoryId = firstCatId,
                        isLoadingVodCategories = false,
                        vodCategoriesErrorMessage = null
                    )
                }
                is VodCategoriesResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        vodCategories = emptyList(),
                        selectedVodCategoryId = null,
                        isLoadingVodCategories = false,
                        vodCategoriesErrorMessage = result.displayMessage
                    )
                }
                is VodCategoriesResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        vodCategories = emptyList(),
                        selectedVodCategoryId = null,
                        isLoadingVodCategories = false,
                        vodCategoriesErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Consulta os Filmes (VOD streams) sob demanda para a categoria especificada.
     */
    fun loadVodStreamsForCategory(
        categoryId: String,
        categoryName: String,
        forceRefresh: Boolean = false
    ) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                vodStreamsErrorMap = currentState.vodStreamsErrorMap + (categoryId to "Dispositivo não está ativo ou não foi verificado online"),
                loadingVodCategoryIds = currentState.loadingVodCategoryIds - categoryId
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                vodStreamsErrorMap = currentState.vodStreamsErrorMap + (categoryId to "Nenhuma lista ativa selecionada"),
                loadingVodCategoryIds = currentState.loadingVodCategoryIds - categoryId
            )
            return
        }

        if (currentState.loadingVodCategoryIds.contains(categoryId)) return
        if (!forceRefresh && currentState.vodStreamsMap.containsKey(categoryId)) return

        val requestId = nextVodStreamsRequestId(categoryId)

        _uiState.value = _uiState.value.copy(
            loadingVodCategoryIds = currentState.loadingVodCategoryIds + categoryId,
            vodStreamsErrorMap = currentState.vodStreamsErrorMap - categoryId
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchVodStreamsForCategory(targetListId, categoryId, categoryName)

            val latestState = _uiState.value
            val currentCounter = vodStreamsRequestIdMap[categoryId]?.get() ?: 0L

            if (requestId != currentCounter ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.VOD ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (requestId == currentCounter) {
                    _uiState.value = _uiState.value.copy(
                        loadingVodCategoryIds = _uiState.value.loadingVodCategoryIds - categoryId
                    )
                }
                return@launch
            }

            when (result) {
                is VodStreamsResult.Success -> {
                    val isCurrentCat = _uiState.value.selectedVodCategoryId == categoryId
                    val currentStreamId = _uiState.value.selectedVodStreamId

                    val newStreamId = if (isCurrentCat) {
                        if (currentStreamId != null && result.movies.any { it.streamId == currentStreamId }) {
                            currentStreamId
                        } else {
                            result.movies.firstOrNull()?.streamId
                        }
                    } else {
                        currentStreamId
                    }

                    _uiState.value = _uiState.value.copy(
                        vodStreamsMap = _uiState.value.vodStreamsMap + (categoryId to result.movies),
                        loadingVodCategoryIds = _uiState.value.loadingVodCategoryIds - categoryId,
                        vodStreamsErrorMap = _uiState.value.vodStreamsErrorMap - categoryId,
                        selectedVodStreamId = newStreamId
                    )
                }
                is VodStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingVodCategoryIds = _uiState.value.loadingVodCategoryIds - categoryId,
                        vodStreamsErrorMap = _uiState.value.vodStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
                is VodStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingVodCategoryIds = _uiState.value.loadingVodCategoryIds - categoryId,
                        vodStreamsErrorMap = _uiState.value.vodStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
            }
        }
    }

    /**
     * Consulta o catálogo completo de Filmes (VOD streams) sob demanda para a lista selecionada.
     */
    fun loadAllVodStreamsForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                allVodStreams = emptyList(),
                hasLoadedAllVodStreams = false,
                isLoadingAllVodStreams = false,
                allVodStreamsErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                allVodStreams = emptyList(),
                hasLoadedAllVodStreams = false,
                isLoadingAllVodStreams = false,
                allVodStreamsErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if (currentState.isLoadingAllVodStreams || (currentState.hasLoadedAllVodStreams && !forceRefresh)) return

        val requestId = allVodStreamsRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingAllVodStreams = true,
            allVodStreamsErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchAllVodStreams(targetListId)

            val latestState = _uiState.value
            val isRequestCurrent = requestId == allVodStreamsRequestId.get()

            if (!isRequestCurrent ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.VOD ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (isRequestCurrent) {
                    _uiState.value = _uiState.value.copy(isLoadingAllVodStreams = false)
                }
                return@launch
            }

            when (result) {
                is VodStreamsResult.Success -> {
                    val moviesByCat = result.movies.groupBy { it.categoryId }
                    val currentMap = _uiState.value.vodStreamsMap
                    val updatedMap = currentMap + moviesByCat.filterKeys { it.isNotBlank() }

                    _uiState.value = _uiState.value.copy(
                        allVodStreams = result.movies,
                        hasLoadedAllVodStreams = true,
                        vodStreamsMap = updatedMap,
                        isLoadingAllVodStreams = false,
                        allVodStreamsErrorMessage = null
                    )
                }
                is VodStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        allVodStreams = emptyList(),
                        hasLoadedAllVodStreams = false,
                        isLoadingAllVodStreams = false,
                        allVodStreamsErrorMessage = result.displayMessage
                    )
                }
                is VodStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        allVodStreams = emptyList(),
                        hasLoadedAllVodStreams = false,
                        isLoadingAllVodStreams = false,
                        allVodStreamsErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Consulta os detalhes completos de um filme VOD via action=get_vod_info na API Xtream.
     */
    fun loadVodDetails(streamId: String) {
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: return

        if (streamId.isBlank()) return

        // Cache em memória de detalhes
        val cached = vodDetailsCache[streamId]
        if (cached != null) {
            _uiState.value = _uiState.value.copy(
                vodDetailsMap = _uiState.value.vodDetailsMap + (streamId to cached),
                isLoadingVodDetails = false,
                vodDetailsErrorMessage = null
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            isLoadingVodDetails = true,
            vodDetailsErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchVodDetailsForMovie(listId, streamId)

            val latestState = _uiState.value
            if (latestState.selectedVodStreamId != streamId || latestState.selectedListId != listId) {
                return@launch
            }

            when (result) {
                is VodDetailsResult.Success -> {
                    vodDetailsCache[streamId] = result.details
                    _uiState.value = _uiState.value.copy(
                        vodDetailsMap = _uiState.value.vodDetailsMap + (streamId to result.details),
                        isLoadingVodDetails = false,
                        vodDetailsErrorMessage = null
                    )
                }
                is VodDetailsResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isLoadingVodDetails = false,
                        vodDetailsErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Resolve a URL de reprodução direta para um filme VOD no formato Xtream Codes:
     * <DNS>/movie/<USER>/<PASS>/<STREAM_ID>.<EXTENSION>
     */
    suspend fun resolveVodStreamPlaybackUrl(streamId: String, extension: String? = "mp4"): String? {
        val listId = _uiState.value.selectedListId ?: return null
        return repository.getVodStreamPlaybackUrl(listId, streamId, extension)
    }

    /**
     * Seleciona uma categoria de Filmes (VOD) e carrega seus filmes sob demanda.
     */
    fun selectVodCategory(categoryId: String) {
        val catObj = _uiState.value.vodCategories.firstOrNull { it.id == categoryId }
        if (catObj != null) {
            val cachedMovies = _uiState.value.vodStreamsMap[categoryId]
            val newSelectedStreamId = cachedMovies?.firstOrNull()?.streamId

            _uiState.value = _uiState.value.copy(
                selectedVodCategoryId = categoryId,
                selectedVodStreamId = newSelectedStreamId
            )
            loadVodStreamsForCategory(categoryId = catObj.id, categoryName = catObj.name)
        }
    }

    /**
     * Seleciona um filme VOD da lista da categoria ativa ou do catálogo global.
     */
    fun selectVodMovie(streamId: String) {
        val currentCatId = _uiState.value.selectedVodCategoryId
        val currentCatMovies = currentCatId?.let { _uiState.value.vodStreamsMap[it] } ?: emptyList()
        val allMovies = _uiState.value.allVodStreams

        val movieExists = currentCatMovies.any { it.streamId == streamId } ||
                allMovies.any { it.streamId == streamId }

        if (movieExists) {
            _uiState.value = _uiState.value.copy(selectedVodStreamId = streamId)
        }
    }

    /**
     * Seleciona um filme e navega para a tela própria de detalhes (Etapa 9.2).
     */
    fun selectVodMovieAndShowDetails(streamId: String) {
        selectVodMovie(streamId)
        _uiState.value = _uiState.value.copy(
            isViewingVodDetails = true,
            isLoadingVodDetails = false,
            vodDetailsErrorMessage = null
        )
        loadVodDetails(streamId)
    }

    /**
     * Retorna da tela de detalhes para o catálogo de filmes mantendo a categoria, busca e estado do catálogo intactos.
     */
    fun closeVodDetailsAndReturnToCatalog() {
        _uiState.value = _uiState.value.copy(
            isViewingVodDetails = false,
            isLoadingVodDetails = false,
            vodDetailsErrorMessage = null
        )
    }

    /**
     * Atualiza a busca por nome de filme VOD.
     */
    fun updateVodSearchQuery(query: String) {
        val previousQueryWasActive = _uiState.value.vodSearchQuery.trim().isNotEmpty()
        val newQueryIsBlank = query.trim().isEmpty()

        val nextSelectedStreamId = if (previousQueryWasActive && newQueryIsBlank) {
            val currentCatId = _uiState.value.selectedVodCategoryId
            val currentCatMovies = currentCatId?.let { _uiState.value.vodStreamsMap[it] } ?: emptyList()
            val currentMovieBelongsToCat = currentCatMovies.any { it.streamId == _uiState.value.selectedVodStreamId }

            if (currentMovieBelongsToCat) {
                _uiState.value.selectedVodStreamId
            } else {
                currentCatMovies.firstOrNull()?.streamId
            }
        } else {
            _uiState.value.selectedVodStreamId
        }

        _uiState.value = _uiState.value.copy(
            vodSearchQuery = query,
            selectedVodStreamId = nextSelectedStreamId
        )
    }

    /**
     * Consulta o EPG curto (programa atual e próximo) para o streamId especificado.
     * Implementa cache em memória com validade de 15 minutos e cancelamento de requisições obsoletas.
     */
    fun loadEpgForSelectedChannel(streamId: String) {
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: return

        if (streamId.isBlank()) return

        val now = System.currentTimeMillis()
        val cached = epgCache[streamId]
        if (cached != null && (now - cached.first) < 15 * 60 * 1000L) {
            val cachedState = cached.second
            _uiState.value = _uiState.value.copy(
                channelEpgStates = _uiState.value.channelEpgStates + (streamId to cachedState)
            )
            return
        }

        epgFetchJob?.cancel()

        val loadingState = ShortEpgState(streamId = streamId, isLoading = true)
        _uiState.value = _uiState.value.copy(
            channelEpgStates = _uiState.value.channelEpgStates + (streamId to loadingState)
        )

        epgFetchJob = scope.launch(ioDispatcher) {
            val result = repository.fetchShortEpgForChannel(listId, streamId)

            val latestState = _uiState.value
            if (latestState.selectedStreamId != streamId || latestState.selectedListId != listId) {
                return@launch
            }

            val finalState = when (result) {
                is ShortEpgFetchResult.Success -> {
                    ShortEpgState(
                        streamId = streamId,
                        currentProgram = result.currentProgram,
                        nextProgram = result.nextProgram,
                        isLoading = false,
                        hasError = false
                    )
                }
                is ShortEpgFetchResult.Error -> {
                    ShortEpgState(
                        streamId = streamId,
                        isLoading = false,
                        hasError = true,
                        errorMessage = result.message
                    )
                }
            }

            epgCache[streamId] = Pair(now, finalState)

            _uiState.value = _uiState.value.copy(
                channelEpgStates = _uiState.value.channelEpgStates + (streamId to finalState)
            )
        }
    }

    /**
     * Resolve a URL de reprodução direta de streaming para o canal e extensão especificados.
     * Reutiliza as credenciais mantidas em memória sem expô-las no estado público da UI.
     */
    suspend fun resolveLiveStreamPlaybackUrl(streamId: String, extension: String = "m3u8"): String? {
        val listId = _uiState.value.selectedListId ?: return null
        return repository.getLiveStreamPlaybackUrl(listId, streamId, extension)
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
     * Seleciona um canal de TV ao vivo, desde que ele pertença aos canais carregados da categoria ativa atual ou do catálogo global.
     */
    fun selectStreamChannel(streamId: String) {
        val currentCatId = _uiState.value.selectedLiveCategoryId
        val currentCatChannels = currentCatId?.let { _uiState.value.liveStreamsMap[it] } ?: emptyList()
        val allChannels = _uiState.value.allLiveStreams

        val channelExistsInCurrent = currentCatChannels.any { it.streamId == streamId } ||
                allChannels.any { it.streamId == streamId }

        if (channelExistsInCurrent) {
            _uiState.value = _uiState.value.copy(selectedStreamId = streamId)
            loadEpgForSelectedChannel(streamId)
        }
    }

    /**
     * Atualiza a busca por nome de canal.
     * Ao limpar a busca (de um termo ativo para vazio), garante que a seleção no painel corresponda aos canais da categoria ativa.
     */
    fun updateChannelSearchQuery(query: String) {
        val previousQueryWasActive = _uiState.value.channelSearchQuery.trim().isNotEmpty()
        val newQueryIsBlank = query.trim().isEmpty()

        val nextSelectedStreamId = if (previousQueryWasActive && newQueryIsBlank) {
            val currentCatId = _uiState.value.selectedLiveCategoryId
            val currentCatChannels = currentCatId?.let { _uiState.value.liveStreamsMap[it] } ?: emptyList()
            val currentStreamBelongsToCurrentCat = currentCatChannels.any { it.streamId == _uiState.value.selectedStreamId }

            if (currentStreamBelongsToCurrentCat) {
                _uiState.value.selectedStreamId
            } else {
                currentCatChannels.firstOrNull()?.streamId
            }
        } else {
            _uiState.value.selectedStreamId
        }

        _uiState.value = _uiState.value.copy(
            channelSearchQuery = query,
            selectedStreamId = nextSelectedStreamId
        )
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
                epgCache.clear()
                vodDetailsCache.clear()
                epgFetchJob?.cancel()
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
                channelSearchQuery = if (isNewList) "" else _uiState.value.channelSearchQuery,
                allLiveStreams = if (isNewList) emptyList() else _uiState.value.allLiveStreams,
                hasLoadedAllLiveStreams = if (isNewList) false else _uiState.value.hasLoadedAllLiveStreams,
                isLoadingAllLiveStreams = if (isNewList) false else _uiState.value.isLoadingAllLiveStreams,
                allLiveStreamsErrorMessage = if (isNewList) null else _uiState.value.allLiveStreamsErrorMessage,
                channelEpgStates = if (isNewList) emptyMap() else _uiState.value.channelEpgStates,
                vodCategories = if (isNewList) emptyList() else _uiState.value.vodCategories,
                selectedVodCategoryId = if (isNewList) null else _uiState.value.selectedVodCategoryId,
                vodCategoriesErrorMessage = if (isNewList) null else _uiState.value.vodCategoriesErrorMessage,
                isLoadingVodCategories = if (isNewList) false else _uiState.value.isLoadingVodCategories,
                vodStreamsMap = if (isNewList) emptyMap() else _uiState.value.vodStreamsMap,
                loadingVodCategoryIds = if (isNewList) emptySet() else _uiState.value.loadingVodCategoryIds,
                vodStreamsErrorMap = if (isNewList) emptyMap() else _uiState.value.vodStreamsErrorMap,
                selectedVodStreamId = if (isNewList) null else _uiState.value.selectedVodStreamId,
                vodSearchQuery = if (isNewList) "" else _uiState.value.vodSearchQuery,
                allVodStreams = if (isNewList) emptyList() else _uiState.value.allVodStreams,
                hasLoadedAllVodStreams = if (isNewList) false else _uiState.value.hasLoadedAllVodStreams,
                isLoadingAllVodStreams = if (isNewList) false else _uiState.value.isLoadingAllVodStreams,
                allVodStreamsErrorMessage = if (isNewList) null else _uiState.value.allVodStreamsErrorMessage,
                vodDetailsMap = if (isNewList) emptyMap() else _uiState.value.vodDetailsMap,
                isViewingVodDetails = if (isNewList) false else _uiState.value.isViewingVodDetails,
                isPlayingVodMovie = if (isNewList) false else _uiState.value.isPlayingVodMovie,
                isFullscreen = false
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
        epgCache.clear()
        vodDetailsCache.clear()
        epgFetchJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isHomeActive = false,
            currentNavSection = AppNavSection.HOME,
            isLoadingLiveCategories = false,
            loadingStreamCategoryIds = emptySet(),
            allLiveStreams = emptyList(),
            hasLoadedAllLiveStreams = false,
            isLoadingAllLiveStreams = false,
            allLiveStreamsErrorMessage = null,
            channelEpgStates = emptyMap(),
            vodCategories = emptyList(),
            selectedVodCategoryId = null,
            isLoadingVodCategories = false,
            vodStreamsMap = emptyMap(),
            loadingVodCategoryIds = emptySet(),
            allVodStreams = emptyList(),
            hasLoadedAllVodStreams = false,
            isLoadingAllVodStreams = false,
            allVodStreamsErrorMessage = null,
            vodDetailsMap = emptyMap(),
            isViewingVodDetails = false,
            isPlayingVodMovie = false,
            isFullscreen = false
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
                    epgCache.clear()
                    vodDetailsCache.clear()
                    epgFetchJob?.cancel()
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
                    allLiveStreams = if (listChangedOrRemoved) emptyList() else _uiState.value.allLiveStreams,
                    hasLoadedAllLiveStreams = if (listChangedOrRemoved) false else _uiState.value.hasLoadedAllLiveStreams,
                    isLoadingAllLiveStreams = if (listChangedOrRemoved) false else _uiState.value.isLoadingAllLiveStreams,
                    allLiveStreamsErrorMessage = if (listChangedOrRemoved) null else _uiState.value.allLiveStreamsErrorMessage,
                    channelEpgStates = if (listChangedOrRemoved) emptyMap() else _uiState.value.channelEpgStates,
                    vodCategories = if (listChangedOrRemoved) emptyList() else _uiState.value.vodCategories,
                    selectedVodCategoryId = if (listChangedOrRemoved) null else _uiState.value.selectedVodCategoryId,
                    vodCategoriesErrorMessage = if (listChangedOrRemoved) null else _uiState.value.vodCategoriesErrorMessage,
                    isLoadingVodCategories = if (listChangedOrRemoved) false else _uiState.value.isLoadingVodCategories,
                    vodStreamsMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.vodStreamsMap,
                    loadingVodCategoryIds = if (listChangedOrRemoved) emptySet() else _uiState.value.loadingVodCategoryIds,
                    vodStreamsErrorMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.vodStreamsErrorMap,
                    selectedVodStreamId = if (listChangedOrRemoved) null else _uiState.value.selectedVodStreamId,
                    vodSearchQuery = if (listChangedOrRemoved) "" else _uiState.value.vodSearchQuery,
                    allVodStreams = if (listChangedOrRemoved) emptyList() else _uiState.value.allVodStreams,
                    hasLoadedAllVodStreams = if (listChangedOrRemoved) false else _uiState.value.hasLoadedAllVodStreams,
                    isLoadingAllVodStreams = if (listChangedOrRemoved) false else _uiState.value.isLoadingAllVodStreams,
                    allVodStreamsErrorMessage = if (listChangedOrRemoved) null else _uiState.value.allVodStreamsErrorMessage,
                    vodDetailsMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.vodDetailsMap,
                    isViewingVodDetails = if (listChangedOrRemoved) false else _uiState.value.isViewingVodDetails,
                    isPlayingVodMovie = if (listChangedOrRemoved) false else _uiState.value.isPlayingVodMovie,
                    networkErrorMessage = null,
                    listErrorMessage = checkResult.listErrorMessage,
                    isFullscreen = if (listChangedOrRemoved) false else _uiState.value.isFullscreen
                )
            }
            is DeviceCheckResult.Error -> {
                liveCategoriesRequestId.incrementAndGet()
                invalidateAllStreamsRequests()
                epgCache.clear()
                vodDetailsCache.clear()
                epgFetchJob?.cancel()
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
                    allLiveStreams = emptyList(),
                    hasLoadedAllLiveStreams = false,
                    isLoadingAllLiveStreams = false,
                    allLiveStreamsErrorMessage = null,
                    channelEpgStates = emptyMap(),
                    vodCategories = emptyList(),
                    selectedVodCategoryId = null,
                    isLoadingVodCategories = false,
                    vodStreamsMap = emptyMap(),
                    loadingVodCategoryIds = emptySet(),
                    vodStreamsErrorMap = emptyMap(),
                    selectedVodStreamId = null,
                    vodSearchQuery = "",
                    allVodStreams = emptyList(),
                    hasLoadedAllVodStreams = false,
                    isLoadingAllVodStreams = false,
                    allVodStreamsErrorMessage = null,
                    vodDetailsMap = emptyMap(),
                    isViewingVodDetails = false,
                    isPlayingVodMovie = false,
                    networkErrorMessage = checkResult.displayMessage,
                    listErrorMessage = null,
                    isFullscreen = false
                )
            }
        }
    }

    fun clearNetworkError() {
        _uiState.value = _uiState.value.copy(networkErrorMessage = null, listErrorMessage = null)
    }
}
