package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.ContinueWatchingItem
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.model.LiveStreamChannelSummary
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.SeriesDetails
import com.lcplayer.windows.model.SeriesDetailsResult
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.SeriesStreamsResult
import com.lcplayer.windows.model.ShortEpgFetchResult
import com.lcplayer.windows.model.ShortEpgState
import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetails
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.model.VodStreamsResult
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import com.lcplayer.windows.network.PairingTokenResponse
import com.lcplayer.windows.repository.DeviceCheckResult
import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.security.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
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
    SERIES,
    SETTINGS
}

data class ActivationUiState(
    val credentials: DeviceCredentials? = null,
    val listSummaries: List<DeviceListSummary> = emptyList(),
    val selectedListId: String? = null,
    val primaryListId: String? = null,
    val is24HourFormat: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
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
    // --- Campos de Séries por Categoria (Etapa 10.1 / 10.2 / 10.3B) ---
    val seriesCategories: List<XtreamCategorySummary> = emptyList(),
    val selectedSeriesCategoryId: String? = null,
    val isLoadingSeriesCategories: Boolean = false,
    val seriesCategoriesErrorMessage: String? = null,
    val seriesStreamsMap: Map<String, List<SeriesItem>> = emptyMap(),
    val loadingSeriesCategoryIds: Set<String> = emptySet(),
    val seriesStreamsErrorMap: Map<String, String> = emptyMap(),
    val selectedSeriesId: String? = null,
    val seriesSearchQuery: String = "",
    val allSeriesStreams: List<SeriesItem> = emptyList(),
    val hasLoadedAllSeriesStreams: Boolean = false,
    val isLoadingAllSeriesStreams: Boolean = false,
    val allSeriesStreamsErrorMessage: String? = null,
    // --- Detalhes, Temporadas e Episódios de Séries (Etapa 10.2 / 10.3B) ---
    val seriesDetailsMap: Map<String, SeriesDetails> = emptyMap(),
    val selectedSeasonNumMap: Map<String, Int> = emptyMap(),
    val selectedEpisodeId: String? = null,
    val isViewingSeriesDetails: Boolean = false,
    val isLoadingSeriesDetails: Boolean = false,
    val seriesDetailsErrorMessage: String? = null,
    val episodeNoticeMessage: String? = null,
    val isPlayingSeriesEpisode: Boolean = false,
    val playingEpisode: EpisodeItem? = null,
    // --- Estado de Tela Cheia Real (Etapa 7.2C) ---
    val isFullscreen: Boolean = false,
    // --- Seção Continuar Assistindo na Home (Sub-Etapa 4.1) ---
    val continueWatchingList: List<ContinueWatchingItem> = emptyList(),
    // -----------------------------------------------------------------
    val isLoadingLocal: Boolean = false,
    val isCheckingOnline: Boolean = false,
    val isOnlineConfirmed: Boolean = false,
    val isRefreshInProgress: Boolean = false,
    val refreshNoticeMessage: String? = null,
    val refreshNoticeId: Long = 0L,
    val storageErrorMessage: String? = null,
    val networkErrorMessage: String? = null,
    val listErrorMessage: String? = null,
    val parentalControlEnabled: Boolean = false,
    val protectedContentKeys: List<String> = emptyList(),
    val isSettingsUnlocked: Boolean = false,
    val isContentUnlocked: Boolean = false,
    val isPromptingPinForPlayback: Boolean = false,
    val pendingProtectedAction: (() -> Unit)? = null,
    val favoritesList: List<FavoriteItem> = emptyList(),
    val pairingUrl: String? = null,
    val pairingCode: String? = null,
    val pairingExpiresAt: Long = 0L,
    val isLoadingPairing: Boolean = false,
    val pairingErrorMessage: String? = null
) {
    val parentalPinConfigured: Boolean get() = credentials?.parentalPinHash != null

    internal fun isProtected(contentType: String, categoryId: String?, itemId: String?): Boolean {
        if (!parentalControlEnabled || isContentUnlocked) return false
        val keys = protectedContentKeys
        if (keys.isEmpty()) return false
        val lId = selectedListId?.trim().orEmpty()
        val catId = categoryId?.trim()
        val id = itemId?.trim()

        if (catId.isNullOrBlank() && hasProtectedCategoryKey(contentType)) {
            return true
        }

        for (k in keys) {
            if (!catId.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "category", catId)) {
                return true
            }
            if (!id.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "item", id)) {
                return true
            }
        }
        return false
    }

    val filteredLiveCategories: List<XtreamCategorySummary>
        get() {
            val favCategory = XtreamCategorySummary(
                id = "__VIRTUAL_FAVORITES__",
                name = "Favoritos"
            )
            val base = listOf(favCategory) + liveCategories
            if (!parentalControlEnabled || isContentUnlocked) return base
            return base.filter { cat -> cat.id == "__VIRTUAL_FAVORITES__" || !isProtected("live", cat.id, null) }
        }

    val filteredAllLiveStreams: List<LiveStreamChannelSummary>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return allLiveStreams
            return allLiveStreams.filter { ch -> !isProtected("live", ch.categoryId, ch.streamId) }
        }

    val filteredVodCategories: List<XtreamCategorySummary>
        get() {
            val favCategory = XtreamCategorySummary(
                id = "__VIRTUAL_FAVORITES__",
                name = "Favoritos"
            )
            val base = listOf(favCategory) + vodCategories
            if (!parentalControlEnabled || isContentUnlocked) return base
            return base.filter { cat -> cat.id == "__VIRTUAL_FAVORITES__" || !isProtected("vod", cat.id, null) }
        }

    val filteredAllVodStreams: List<VodMovie>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return allVodStreams
            return allVodStreams.filter { m -> !isProtected("vod", m.categoryId, m.streamId) }
        }

    val filteredSeriesCategories: List<XtreamCategorySummary>
        get() {
            val favCategory = XtreamCategorySummary(
                id = "__VIRTUAL_FAVORITES__",
                name = "Favoritos"
            )
            val base = listOf(favCategory) + seriesCategories
            if (!parentalControlEnabled || isContentUnlocked) return base
            return base.filter { cat -> cat.id == "__VIRTUAL_FAVORITES__" || !isProtected("series", cat.id, null) }
        }

    val filteredAllSeriesStreams: List<SeriesItem>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return allSeriesStreams
            return allSeriesStreams.filter { s -> !isProtected("series", s.categoryId, s.seriesId) }
        }

    /**
     * Identifica se existe alguma categoria protegida do tipo e lista ativos.
     * Para entradas antigas de formato reduzido, adota interpretacao conservadora:
     * uma categoria desconhecida nao deve ser exposta na Home.
     */
    internal fun hasProtectedCategoryKey(contentType: String): Boolean {
        val listId = selectedListId?.trim().orEmpty()
        return protectedContentKeys.any { key ->
            val segments = key.trim().split(":")
            when {
                segments.size >= 4 ->
                    (segments[0].isBlank() || segments[0] == listId) &&
                    (segments[1].isBlank() || segments[1] == contentType) &&
                    (segments[2].isBlank() || segments[2] == "category")
                segments.size == 2 -> segments[0].isBlank() || segments[0] == contentType
                segments.size == 1 -> segments[0].isNotBlank()
                else -> false
            }
        }
    }

    /**
     * Resolve a categoria por dados JA carregados, sem requisitar catalogo inteiro.
     * Inclui a categoria informada no item e a pasta de origem do cache.
     */
    private fun cachedCategoriesForProgress(contentType: String, contentId: String): Set<String> {
        val categories = mutableSetOf<String>()
        when (contentType) {
            "vod" -> {
                allVodStreams.forEach { movie ->
                    if (movie.streamId == contentId) {
                        movie.categoryId?.takeIf { it.isNotBlank() }?.let { categories.add(it) }
                    }
                }
                vodStreamsMap.forEach { (categoryId, movies) ->
                    movies.forEach { movie ->
                        if (movie.streamId == contentId) {
                            if (categoryId.isNotBlank()) categories.add(categoryId)
                            movie.categoryId?.takeIf { it.isNotBlank() }?.let { categories.add(it) }
                        }
                    }
                }
            }
            "series" -> {
                allSeriesStreams.forEach { series ->
                    if (series.seriesId == contentId) {
                        series.categoryId?.takeIf { it.isNotBlank() }?.let { categories.add(it) }
                    }
                }
                seriesStreamsMap.forEach { (categoryId, seriesList) ->
                    seriesList.forEach { series ->
                        if (series.seriesId == contentId) {
                            if (categoryId.isNotBlank()) categories.add(categoryId)
                            series.categoryId?.takeIf { it.isNotBlank() }?.let { categories.add(it) }
                        }
                    }
                }
            }
        }
        return categories
    }

    val filteredContinueWatchingList: List<ContinueWatchingItem>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return continueWatchingList
            return continueWatchingList.filter { item ->
                val progress = item.progressItem
                val contentType = when (progress.contentType) {
                    ProgressContentType.VOD -> "vod"
                    ProgressContentType.SERIES -> "series"
                }
                if (progress.listId != selectedListId || isProtected(contentType, null, progress.contentId)) {
                    return@filter false
                }
                val categories = cachedCategoriesForProgress(contentType, progress.contentId)
                if (categories.isEmpty()) {
                    // Sem categoria confiavel: ocultar somente se ha categorias protegidas
                    // neste tipo/lista. Nao altera nem apaga o historico persistido.
                    !hasProtectedCategoryKey(contentType)
                } else {
                    categories.none { categoryId -> isProtected(contentType, categoryId, progress.contentId) }
                }
            }
        }

    val filteredLiveStreamsMap: Map<String, List<LiveStreamChannelSummary>>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return liveStreamsMap
            return liveStreamsMap.mapValues { (catId, list) ->
                list.filter { ch -> !isProtected("live", catId.takeIf { it.isNotBlank() } ?: ch.categoryId, ch.streamId) }
            }
        }

    val filteredVodStreamsMap: Map<String, List<VodMovie>>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return vodStreamsMap
            return vodStreamsMap.mapValues { (catId, list) ->
                list.filter { m -> !isProtected("vod", catId.takeIf { it.isNotBlank() } ?: m.categoryId, m.streamId) }
            }
        }

    val filteredSeriesStreamsMap: Map<String, List<SeriesItem>>
        get() {
            if (!parentalControlEnabled || isContentUnlocked) return seriesStreamsMap
            return seriesStreamsMap.mapValues { (catId, list) ->
                list.filter { s -> !isProtected("series", catId.takeIf { it.isNotBlank() } ?: s.categoryId, s.seriesId) }
            }
        }
}

class ActivationViewModel(
    private val repository: WindowsDeviceRepository,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob()),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val _uiState = MutableStateFlow(ActivationUiState())
    val uiState: StateFlow<ActivationUiState> = _uiState.asStateFlow()

    internal fun loadCredentialsSync() {
        val storage = repository.getIdentityStorageInternal()
        val creds = storage.getOrInitializeCredentials()
        val savedPrimary = storage.getPrimaryListId()
        val is24h = storage.is24HourFormat()
        val autoPlay = storage.isAutoPlayNextEpisode()
        _uiState.value = _uiState.value.copy(
            credentials = creds,
            primaryListId = savedPrimary,
            is24HourFormat = is24h,
            autoPlayNextEpisode = autoPlay,
            parentalControlEnabled = creds.parentalControlEnabled,
            protectedContentKeys = creds.protectedContentKeys
        )
    }

    /** Inicializa somente a instancia isolada, a partir da autorizacao online ja obtida. */
    internal fun initializeReviewSession() {
        check(repository.isReviewRepository())
        check(_uiState.value.credentials == null)
        loadCredentialsSync()
        val lists = repository.getListSummaries()
        check(lists.isNotEmpty() && _uiState.value.credentials?.status == ActivationStatus.ACTIVE)
        _uiState.value = _uiState.value.copy(listSummaries = lists, isOnlineConfirmed = true)
        if (lists.size == 1) selectListAndOpenHome(lists.single().id)
    }

    internal fun closeReviewSession() {
        check(repository.isReviewRepository())
        stopAutoCheck()
        scope.cancel()
        repository.closeReviewRepository()
        _uiState.value = ActivationUiState()
    }

    private var autoCheckJob: Job? = null
    private var autoCheckIntervalMs = 5_000L

    internal fun startAutoCheckIfNeeded() {
        if (autoCheckJob?.isActive == true) return
        if (repository.isReviewRepository()) return
        autoCheckJob = scope.launch(ioDispatcher) {
            while (isActive) {
                delay(autoCheckIntervalMs)
                val creds = _uiState.value.credentials
                if (creds?.status == ActivationStatus.ACTIVE && _uiState.value.isOnlineConfirmed) {
                    stopAutoCheck()
                    break
                }
                if (!_uiState.value.isCheckingOnline && !_uiState.value.isLoadingLocal) {
                    try {
                        val isSuccess = checkStatusOnlineInternal()
                        if (isSuccess && _uiState.value.credentials?.status == ActivationStatus.ACTIVE) {
                            stopAutoCheck()
                            break
                        } else if (!isSuccess || _uiState.value.networkErrorMessage != null) {
                            autoCheckIntervalMs = (autoCheckIntervalMs * 2).coerceAtMost(120_000L)
                        } else {
                            autoCheckIntervalMs = 5_000L
                        }
                    } catch (_: Exception) {
                        autoCheckIntervalMs = (autoCheckIntervalMs * 2).coerceAtMost(120_000L)
                    }
                }
            }
        }
    }

    internal fun stopAutoCheck() {
        autoCheckJob?.cancel()
        autoCheckJob = null
    }

    // Cache em memória de EPG por streamId (válido por 15 minutos)
    private val epgCache = ConcurrentHashMap<String, Pair<Long, ShortEpgState>>()
    private var epgFetchJob: Job? = null

    // Cache em memória de Detalhes de VOD por streamId
    private val vodDetailsCache = ConcurrentHashMap<String, VodDetails>()

    // Cache em memória de Detalhes de Séries isolado por listaId:seriesId
    private val seriesDetailsCache = ConcurrentHashMap<String, SeriesDetails>()

    // Proteção contra requisições simultâneas em andamento para a mesma lista:série
    private val loadingSeriesDetailsKeys = ConcurrentHashMap.newKeySet<String>()

    // Contadores atômicos de requisições
    private val liveCategoriesRequestId = AtomicLong(0L)
    private val allLiveStreamsRequestId = AtomicLong(0L)
    private val liveStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private val vodCategoriesRequestId = AtomicLong(0L)
    private val allVodStreamsRequestId = AtomicLong(0L)
    private val vodStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private val seriesCategoriesRequestId = AtomicLong(0L)
    private val allSeriesStreamsRequestId = AtomicLong(0L)
    private val seriesStreamsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()
    private val seriesDetailsRequestIdMap = ConcurrentHashMap<String, AtomicLong>()

    private fun nextStreamsRequestId(categoryId: String): Long {
        val counter = liveStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun nextVodStreamsRequestId(categoryId: String): Long {
        val counter = vodStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun nextSeriesStreamsRequestId(categoryId: String): Long {
        val counter = seriesStreamsRequestIdMap.getOrPut(categoryId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private fun nextSeriesDetailsRequestId(seriesId: String): Long {
        val counter = seriesDetailsRequestIdMap.getOrPut(seriesId) { AtomicLong(0L) }
        return counter.incrementAndGet()
    }

    private val continueWatchingRequestId = AtomicLong(0L)

    private fun invalidateAllStreamsRequests() {
        continueWatchingRequestId.incrementAndGet()
        liveStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
        allLiveStreamsRequestId.incrementAndGet()
        vodStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
        allVodStreamsRequestId.incrementAndGet()
        seriesStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
        allSeriesStreamsRequestId.incrementAndGet()
        seriesDetailsRequestIdMap.values.forEach { it.incrementAndGet() }
    }

    fun initialize() {
        if (_uiState.value.credentials != null || _uiState.value.isLoadingLocal) return

        _uiState.value = _uiState.value.copy(isLoadingLocal = true, storageErrorMessage = null)

        scope.launch(ioDispatcher) {
            try {
                val creds = repository.getDeviceCredentials()
                val savedPrimary = repository.getPrimaryListId()
                val is24h = repository.is24HourFormat()
                val autoPlay = repository.isAutoPlayNextEpisode()
                _uiState.value = _uiState.value.copy(
                    credentials = creds,
                    primaryListId = savedPrimary,
                    is24HourFormat = is24h,
                    autoPlayNextEpisode = autoPlay,
                    parentalControlEnabled = creds.parentalControlEnabled,
                    protectedContentKeys = creds.protectedContentKeys,
                    isLoadingLocal = false,
                    storageErrorMessage = null,
                    isOnlineConfirmed = false
                )
                // Inicia operação coordenada online
                checkStatusOnlineInternal()
                if (_uiState.value.credentials?.status != ActivationStatus.ACTIVE) {
                    startAutoCheckIfNeeded()
                }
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
        triggerRefreshWithNotice()
    }

    /**
     * Executa a verificação e atualização do dispositivo e das listas no LC Admin,
     * gerenciando explicitamente a mensagem de feedback no estado da UI.
     * Retorna true se a consulta do dispositivo terminou com sucesso online, ou false em caso de erro.
     */
    suspend fun refreshListsWithNotice(): Boolean {
        val currentState = _uiState.value
        if (currentState.isCheckingOnline || currentState.isRefreshInProgress) {
            return false // Bloqueia cliques duplicados/repetidos imediatamente
        }

        val noticeId = System.nanoTime()

        _uiState.value = currentState.copy(
            isRefreshInProgress = true,
            isCheckingOnline = true,
            refreshNoticeMessage = "Atualizando informações...",
            refreshNoticeId = noticeId
        )

        val isSuccess = checkStatusOnlineInternal()

        if (_uiState.value.refreshNoticeId == noticeId) {
            val finalMessage = if (isSuccess) {
                "Informações atualizadas com sucesso!"
            } else {
                "Não foi possível atualizar. Tente novamente."
            }

            _uiState.value = _uiState.value.copy(
                isRefreshInProgress = false,
                isCheckingOnline = false,
                refreshNoticeMessage = finalMessage
            )

            scope.launch {
                delay(4000)
                if (_uiState.value.refreshNoticeId == noticeId && _uiState.value.refreshNoticeMessage == finalMessage) {
                    _uiState.value = _uiState.value.copy(refreshNoticeMessage = null)
                }
            }
        } else {
            _uiState.value = _uiState.value.copy(
                isRefreshInProgress = false,
                isCheckingOnline = false
            )
        }

        return isSuccess
    }

    /**
     * Dispara a verificação online com feedback no estado do ViewModel.
     * Trava o estado de refresh de forma síncrona na thread chamadora antes da chamada I/O.
     */
    fun triggerRefreshWithNotice(): Boolean {
        val currentState = _uiState.value
        if (currentState.isCheckingOnline || currentState.isRefreshInProgress) {
            return false // Bloqueia cliques duplicados/repetidos síncronos no ato
        }

        val noticeId = System.nanoTime()

        _uiState.value = currentState.copy(
            isRefreshInProgress = true,
            isCheckingOnline = true,
            refreshNoticeMessage = "Atualizando informações...",
            refreshNoticeId = noticeId
        )

        scope.launch(ioDispatcher) {
            val isSuccess = checkStatusOnlineInternal()

            if (_uiState.value.refreshNoticeId == noticeId) {
                val finalMessage = if (isSuccess) {
                    "Informações atualizadas com sucesso!"
                } else {
                    "Não foi possível atualizar. Tente novamente."
                }

                _uiState.value = _uiState.value.copy(
                    isRefreshInProgress = false,
                    isCheckingOnline = false,
                    refreshNoticeMessage = finalMessage
                )

                scope.launch {
                    delay(4000)
                    if (_uiState.value.refreshNoticeId == noticeId && _uiState.value.refreshNoticeMessage == finalMessage) {
                        _uiState.value = _uiState.value.copy(refreshNoticeMessage = null)
                    }
                }
            } else {
                _uiState.value = _uiState.value.copy(
                    isRefreshInProgress = false,
                    isCheckingOnline = false
                )
            }
        }

        return true
    }

    fun fetchPairingToken() {
        if (repository.isReviewRepository()) return
        if (_uiState.value.credentials?.status == ActivationStatus.ACTIVE) return
        if (_uiState.value.isLoadingPairing) return
        _uiState.value = _uiState.value.copy(isLoadingPairing = true, pairingErrorMessage = null)
        scope.launch(ioDispatcher) {
            if (_uiState.value.credentials?.status == ActivationStatus.ACTIVE) {
                _uiState.value = _uiState.value.copy(isLoadingPairing = false)
                return@launch
            }
            try {
                when (val res = repository.requestPairingToken()) {
                    is PairingTokenResponse.Success -> {
                        if (_uiState.value.credentials?.status == ActivationStatus.ACTIVE) {
                            _uiState.value = _uiState.value.copy(isLoadingPairing = false)
                            return@launch
                        }
                        val expiresAt = res.result.expiresAtMillis
                        _uiState.value = _uiState.value.copy(
                            isLoadingPairing = false,
                            pairingUrl = res.result.pairingUrl,
                            pairingCode = res.result.code,
                            pairingExpiresAt = expiresAt,
                            pairingErrorMessage = null
                        )
                    }
                    is PairingTokenResponse.Error -> {
                        _uiState.value = _uiState.value.copy(
                            isLoadingPairing = false,
                            pairingErrorMessage = res.displayMessage
                        )
                    }
                }
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingPairing = false,
                    pairingErrorMessage = "Falha ao acessar armazenamento local para ID de instalação"
                )
            }
        }
    }

    /**
     * Alterna a seção principal de navegação do aplicativo (HOME, LIVE_TV, VOD, SERIES).
     */
    fun openNavSection(section: AppNavSection) {
        if (section != AppNavSection.SETTINGS) {
            lockSettingsSession()
        }
        val leavingLiveTv = section != AppNavSection.LIVE_TV && _uiState.value.currentNavSection == AppNavSection.LIVE_TV

        if (leavingLiveTv) {
            liveCategoriesRequestId.incrementAndGet()
            allLiveStreamsRequestId.incrementAndGet()
            liveStreamsRequestIdMap.values.forEach { it.incrementAndGet() }
            epgFetchJob?.cancel()
        }

        _uiState.value = _uiState.value.copy(
            currentNavSection = section,
            isLoadingLiveCategories = if (section != AppNavSection.LIVE_TV) false else _uiState.value.isLoadingLiveCategories,
            loadingStreamCategoryIds = if (leavingLiveTv) emptySet() else _uiState.value.loadingStreamCategoryIds,
            isLoadingAllLiveStreams = if (leavingLiveTv) false else _uiState.value.isLoadingAllLiveStreams,
            isViewingVodDetails = if (section != AppNavSection.VOD) false else _uiState.value.isViewingVodDetails,
            isPlayingVodMovie = if (section != AppNavSection.VOD) false else _uiState.value.isPlayingVodMovie,
            isViewingSeriesDetails = if (section != AppNavSection.SERIES) false else _uiState.value.isViewingSeriesDetails,
            isPlayingSeriesEpisode = if (section != AppNavSection.SERIES) false else _uiState.value.isPlayingSeriesEpisode,
            playingEpisode = if (section != AppNavSection.SERIES) null else _uiState.value.playingEpisode,
            isFullscreen = if (leavingLiveTv) false else _uiState.value.isFullscreen
        )

        if (section == AppNavSection.HOME) {
            refreshContinueWatchingList()
            if (!_uiState.value.hasLoadedAllVodStreams && !_uiState.value.isLoadingAllVodStreams) {
                loadAllVodStreamsForSelectedList(forceRefresh = false)
            }
            if (!_uiState.value.hasLoadedAllSeriesStreams && !_uiState.value.isLoadingAllSeriesStreams) {
                loadAllSeriesForSelectedList(forceRefresh = false)
            }
        } else if (section == AppNavSection.LIVE_TV) {
            if (_uiState.value.liveCategories.isEmpty() && !_uiState.value.isLoadingLiveCategories) {
                loadLiveCategoriesForSelectedList(forceRefresh = false)
            }
        } else if (section == AppNavSection.VOD) {
            if (_uiState.value.vodCategories.isEmpty() && !_uiState.value.isLoadingVodCategories) {
                loadVodCategoriesForSelectedList(forceRefresh = false)
            }
        } else if (section == AppNavSection.SERIES) {
            if (_uiState.value.seriesCategories.isEmpty() && !_uiState.value.isLoadingSeriesCategories) {
                loadSeriesCategoriesForSelectedList(forceRefresh = false)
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
        val streamId = _uiState.value.selectedVodStreamId
        val movie = streamId?.let { id -> _uiState.value.filteredAllVodStreams.firstOrNull { it.streamId == id } }
        requestPlaybackOrDetails(_uiState.value.selectedListId, "vod", movie?.categoryId, streamId) {
            _uiState.value = _uiState.value.copy(isPlayingVodMovie = true)
        }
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
     * Inicia a reprodução real do episódio de série selecionado no VLCJ (Etapa 10.3B).
     */
    fun startPlayingSeriesEpisode(episode: EpisodeItem) {
        val seriesId = _uiState.value.selectedSeriesId
        val series = _uiState.value.filteredAllSeriesStreams.firstOrNull { it.seriesId == seriesId }
        requestPlaybackOrDetails(_uiState.value.selectedListId, "series", series?.categoryId, episode.id) {
            _uiState.value = _uiState.value.copy(
                selectedEpisodeId = episode.id,
                playingEpisode = episode,
                isPlayingSeriesEpisode = true
            )
        }
    }

    /**
     * Encerra a reprodução do episódio de série e retorna para os detalhes da série.
     */
    fun stopPlayingSeriesEpisode() {
        _uiState.value = _uiState.value.copy(
            isPlayingSeriesEpisode = false,
            playingEpisode = null,
            isFullscreen = false
        )
    }

    private val favoriteMutex = Mutex()

    fun loadFavoritesForList(listId: String) {
        if (listId.isBlank()) return
        scope.launch(ioDispatcher) {
            favoriteMutex.withLock {
                val favs = repository.getFavoritesForList(listId)
                if (_uiState.value.selectedListId == listId) {
                    _uiState.value = _uiState.value.copy(favoritesList = favs)
                }
            }
        }
    }

    fun toggleFavoriteLiveChannel(streamId: String) {
        val listId = _uiState.value.selectedListId ?: return
        if (listId.isBlank() || streamId.isBlank()) return
        scope.launch(ioDispatcher) {
            val isFav = repository.isFavorite(listId, FavoriteContentType.LIVE_TV, streamId)
            if (isFav) {
                repository.removeFavorite(listId, FavoriteContentType.LIVE_TV, streamId)
            } else {
                repository.addFavorite(listId, FavoriteContentType.LIVE_TV, streamId)
            }
            val updated = repository.getFavoritesForList(listId)
            _uiState.value = _uiState.value.copy(favoritesList = updated)
        }
    }

    fun toggleFavoriteVod(streamId: String) {
        val targetListId = _uiState.value.selectedListId ?: return
        if (targetListId.isBlank() || streamId.isBlank()) return
        scope.launch(ioDispatcher) {
            favoriteMutex.withLock {
                val isFav = repository.isFavorite(targetListId, FavoriteContentType.VOD, streamId)
                if (isFav) {
                    repository.removeFavorite(targetListId, FavoriteContentType.VOD, streamId)
                } else {
                    repository.addFavorite(targetListId, FavoriteContentType.VOD, streamId)
                }
                if (_uiState.value.selectedListId == targetListId) {
                    val updated = repository.getFavoritesForList(targetListId)
                    if (_uiState.value.selectedListId == targetListId) {
                        _uiState.value = _uiState.value.copy(favoritesList = updated)
                    }
                }
            }
        }
    }

    fun toggleFavoriteSeries(seriesId: String) {
        val targetListId = _uiState.value.selectedListId ?: return
        if (targetListId.isBlank() || seriesId.isBlank()) return
        scope.launch(ioDispatcher) {
            favoriteMutex.withLock {
                val isFav = repository.isFavorite(targetListId, FavoriteContentType.SERIES, seriesId)
                if (isFav) {
                    repository.removeFavorite(targetListId, FavoriteContentType.SERIES, seriesId)
                } else {
                    repository.addFavorite(targetListId, FavoriteContentType.SERIES, seriesId)
                }
                if (_uiState.value.selectedListId == targetListId) {
                    val updated = repository.getFavoritesForList(targetListId)
                    if (_uiState.value.selectedListId == targetListId) {
                        _uiState.value = _uiState.value.copy(favoritesList = updated)
                    }
                }
            }
        }
    }

    /**
     * Identifica e inicia automaticamente a reprodução do próximo episódio de série disponível, respeitando a ordem de temporadas e episódios.
     */
    fun playNextSeriesEpisode(seriesId: String, currentEpisodeId: String) {
        if (!_uiState.value.autoPlayNextEpisode) {
            stopPlayingSeriesEpisode()
            return
        }
        val details = _uiState.value.seriesDetailsMap[seriesId] ?: return
        val allEpisodes = mutableListOf<EpisodeItem>()
        val sortedSeasons = details.seasons.sortedBy { it.seasonNumber }
        for (season in sortedSeasons) {
            val eps = details.episodesBySeason[season.seasonNumber]?.sortedBy { it.episodeNum } ?: emptyList()
            allEpisodes.addAll(eps)
        }

        val currentIndex = allEpisodes.indexOfFirst { it.id == currentEpisodeId }
        if (currentIndex != -1 && currentIndex < allEpisodes.size - 1) {
            val nextEp = allEpisodes[currentIndex + 1]
            startPlayingSeriesEpisode(nextEp)
        } else {
            stopPlayingSeriesEpisode()
        }
    }

    /**
     * Define a preferência de próximo episódio automático.
     */
    fun setAutoPlayNextEpisode(enabled: Boolean) {
        repository.saveAutoPlayNextEpisode(enabled)
        _uiState.value = _uiState.value.copy(autoPlayNextEpisode = enabled)
    }

    fun setParentalPin(pin: String): ParentalVerificationResult {
        val result = repository.setParentalPin(pin)
        if (result is ParentalVerificationResult.Success) {
            _uiState.value = _uiState.value.copy(credentials = result.updatedCredentials)
        }
        return result
    }

    fun verifyParentalPin(pin: String): ParentalVerificationResult {
        val result = repository.verifyParentalPin(pin)
        if (result is ParentalVerificationResult.Success) {
            _uiState.value = _uiState.value.copy(credentials = result.updatedCredentials)
        }
        return result
    }

    fun changeParentalPin(oldPin: String, newPin: String): ParentalVerificationResult {
        val result = repository.changeParentalPin(oldPin, newPin)
        if (result is ParentalVerificationResult.Success) {
            _uiState.value = _uiState.value.copy(credentials = result.updatedCredentials)
        }
        return result
    }

    fun setParentalControlEnabled(enabled: Boolean) {
        if (!_uiState.value.isSettingsUnlocked) return
        scope.launch(ioDispatcher) {
            val updated = repository.saveParentalControlEnabled(enabled)
            _uiState.value = _uiState.value.copy(
                credentials = updated,
                parentalControlEnabled = updated.parentalControlEnabled
            )
        }
    }

    fun toggleProtectedContentKey(key: String) {
        if (!_uiState.value.isSettingsUnlocked) return
        scope.launch(ioDispatcher) {
            val currentKeys = _uiState.value.protectedContentKeys.toMutableList()
            if (currentKeys.contains(key)) {
                currentKeys.remove(key)
            } else {
                currentKeys.add(key)
            }
            val updated = repository.saveProtectedContentKeys(currentKeys)
            _uiState.value = _uiState.value.copy(
                credentials = updated,
                protectedContentKeys = updated.protectedContentKeys
            )
        }
    }

    fun loadParentalCategoriesIfNeeded() {
        if (_uiState.value.liveCategories.isEmpty()) {
            loadLiveCategoriesForSelectedList(forceRefresh = false)
        }
        if (_uiState.value.vodCategories.isEmpty()) {
            loadVodCategoriesForSelectedList(forceRefresh = false)
        }
        if (_uiState.value.seriesCategories.isEmpty()) {
            loadSeriesCategoriesForSelectedList(forceRefresh = false)
        }
    }

    fun unlockSettingsSession(pin: String): ParentalVerificationResult {
        val result = repository.verifyParentalPin(pin)
        if (result is ParentalVerificationResult.Success) {
            _uiState.value = _uiState.value.copy(
                isSettingsUnlocked = true,
                credentials = result.updatedCredentials
            )
            loadParentalCategoriesIfNeeded()
        }
        return result
    }

    fun lockSettingsSession() {
        _uiState.value = _uiState.value.copy(isSettingsUnlocked = false)
    }

    fun unlockContentSession(pin: String): ParentalVerificationResult {
        val result = repository.verifyParentalPin(pin)
        if (result is ParentalVerificationResult.Success) {
            _uiState.value = _uiState.value.copy(
                isContentUnlocked = true,
                credentials = result.updatedCredentials
            )
        }
        return result
    }

    fun lockContentSession() {
        _uiState.value = _uiState.value.copy(isContentUnlocked = false)
    }

    suspend fun isContentProtected(listId: String?, contentType: String, categoryId: String?, itemId: String?): Boolean {
        return repository.isContentProtected(listId, contentType, categoryId, itemId)
    }

    fun isContentProtectedSync(contentType: String, categoryId: String?, itemId: String?): Boolean {
        val state = _uiState.value
        if (!state.parentalControlEnabled || state.isContentUnlocked) return false
        val keys = state.protectedContentKeys
        if (keys.isEmpty()) return false

        val lId = state.selectedListId?.trim().orEmpty()
        val catId = categoryId?.trim()
        val id = itemId?.trim()

        if (catId.isNullOrBlank() && state.hasProtectedCategoryKey(contentType)) {
            return true
        }

        for (k in keys) {
            if (!catId.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "category", catId)) {
                return true
            }
            if (!id.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "item", id)) {
                return true
            }
        }
        return false
    }

    fun requestPlaybackOrDetails(listId: String?, contentType: String, categoryId: String?, itemId: String?, action: () -> Unit) {
        if (isContentProtectedSync(contentType, categoryId, itemId)) {
            _uiState.value = _uiState.value.copy(
                isPromptingPinForPlayback = true,
                pendingProtectedAction = action
            )
        } else {
            action()
        }
    }

    fun verifyPinForProtectedPlayback(pin: String): ParentalVerificationResult {
        val result = unlockContentSession(pin)
        if (result is ParentalVerificationResult.Success) {
            val pending = _uiState.value.pendingProtectedAction
            _uiState.value = _uiState.value.copy(
                isPromptingPinForPlayback = false,
                pendingProtectedAction = null
            )
            pending?.invoke()
        }
        return result
    }

    fun cancelProtectedPlaybackPrompt() {
        _uiState.value = _uiState.value.copy(
            isPromptingPinForPlayback = false,
            pendingProtectedAction = null
        )
    }

    /**
     * Resolve a URL de reprodução direta para um episódio de Série no formato Xtream Codes:
     * <DNS>/series/<USER>/<PASS>/<EPISODE_ID>.<EXTENSION>
     */
    suspend fun resolveSeriesStreamPlaybackUrl(episodeId: String, extension: String? = "mkv"): String? {
        val listId = _uiState.value.selectedListId ?: return null
        return repository.getSeriesStreamPlaybackUrl(listId, episodeId, extension)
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
                (latestState.currentNavSection != AppNavSection.LIVE_TV &&
                    !(latestState.currentNavSection == AppNavSection.SETTINGS && latestState.isSettingsUnlocked)) ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (requestId == liveCategoriesRequestId.get() && latestState.selectedListId == targetListId) {
                    _uiState.value = _uiState.value.copy(isLoadingLiveCategories = false)
                }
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
                (latestState.currentNavSection != AppNavSection.VOD &&
                    !(latestState.currentNavSection == AppNavSection.SETTINGS && latestState.isSettingsUnlocked)) ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (requestId == vodCategoriesRequestId.get() && latestState.selectedListId == targetListId) {
                    _uiState.value = _uiState.value.copy(isLoadingVodCategories = false)
                }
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
        if (categoryId == "__VIRTUAL_FAVORITES__") return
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
            val isNavValid = latestState.currentNavSection == AppNavSection.VOD || latestState.currentNavSection == AppNavSection.HOME

            if (!isRequestCurrent ||
                latestState.selectedListId != targetListId ||
                !isNavValid ||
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
                    refreshContinueWatchingList()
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
        val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"
        if (categoryId == virtualFavoritesCatId) {
            val targetListId = _uiState.value.selectedListId
            val favoriteIds = _uiState.value.favoritesList
                .filter { it.contentType == FavoriteContentType.VOD && it.listId == targetListId }
                .map { it.contentId }
                .toSet()

            val cachedAvailable = if (_uiState.value.hasLoadedAllVodStreams) {
                _uiState.value.filteredAllVodStreams
            } else {
                _uiState.value.filteredVodStreamsMap.values.flatten().distinctBy { it.streamId }
            }
            val cachedFavMovies = cachedAvailable.filter { it.streamId in favoriteIds }
            val resolvedFavoriteIdsInCache = cachedFavMovies.map { it.streamId }.toSet()

            val newSelectedStreamId = cachedFavMovies.firstOrNull()?.streamId

            _uiState.value = _uiState.value.copy(
                selectedVodCategoryId = categoryId,
                selectedVodStreamId = newSelectedStreamId
            )

            val needsFetchUnresolved = favoriteIds.isNotEmpty() && !favoriteIds.all { it in resolvedFavoriteIdsInCache }
            if (needsFetchUnresolved && !_uiState.value.hasLoadedAllVodStreams && !_uiState.value.isLoadingAllVodStreams) {
                loadAllVodStreamsForSelectedList(false)
            }
            return
        }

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
        val movie = _uiState.value.filteredAllVodStreams.firstOrNull { it.streamId == streamId }
        requestPlaybackOrDetails(_uiState.value.selectedListId, "vod", movie?.categoryId, streamId) {
            selectVodMovie(streamId)
            _uiState.value = _uiState.value.copy(
                isViewingVodDetails = true,
                isLoadingVodDetails = false,
                vodDetailsErrorMessage = null
            )
            loadVodDetails(streamId)
        }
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
     * Consulta o progresso de reprodução salvo para a sessão especificada, validando a autorização da lista.
     */
    suspend fun getSessionProgress(session: PlaybackSessionIdentity): ContentProgressItem? {
        val currentState = _uiState.value
        val targetListId = session.listId.trim()
        val contentId = session.contentId.trim()
        if (targetListId.isBlank() || contentId.isBlank()) return null
        val isListAuthorized = currentState.listSummaries.any { it.id == targetListId } ||
                targetListId == currentState.selectedListId ||
                targetListId == currentState.primaryListId
        if (!isListAuthorized) return null
        return repository.getContentProgress(session.progressKey)
    }

    /**
     * Salva o progresso de reprodução baseado na identidade imutável da sessão de reprodução.
     * Funciona mesmo durante o encerramento do player sem depender do estado mutável momentâneo da UI.
     */
    fun saveSessionProgress(
        session: PlaybackSessionIdentity,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val currentState = _uiState.value
        val targetListId = session.listId.trim()
        val contentId = session.contentId.trim()
        val episodeId = session.episodeId?.trim()?.ifBlank { null }

        println("[LCPlayer Progress VM] saveSessionProgress request: listId=$targetListId, contentId=$contentId, pos=$positionMs, dur=$durationMs, completed=$forceCompleted")

        if (targetListId.isBlank()) {
            println("[LCPlayer Progress VM] Rejected: listId is blank/absent.")
            return
        }
        if (contentId.isBlank()) {
            println("[LCPlayer Progress VM] Rejected: contentId is blank.")
            return
        }
        if (session.contentType == ProgressContentType.SERIES && episodeId.isNullOrBlank()) {
            println("[LCPlayer Progress VM] Rejected: series episodeId is blank.")
            return
        }

        // Validação estrita de autorização da lista sem fallback arbitrário
        val isListAuthorized = currentState.listSummaries.any { it.id == targetListId } ||
                targetListId == currentState.selectedListId ||
                targetListId == currentState.primaryListId

        if (!isListAuthorized) {
            println("[LCPlayer Progress VM] Rejected: listId=$targetListId is not authorized (not found in listSummaries, selectedListId, or primaryListId).")
            return
        }

        println("[LCPlayer Progress VM] Authorized: Saving progress for list=$targetListId, content=$contentId, pos=$positionMs")

        scope.launch(ioDispatcher) {
            try {
                repository.saveContentProgress(
                    listId = targetListId,
                    contentType = session.contentType,
                    contentId = contentId,
                    episodeId = episodeId,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    forceCompleted = forceCompleted,
                    updatedAt = updatedAt
                )
                println("[LCPlayer Progress VM] Successfully saved progress for list=$targetListId, content=$contentId at pos=$positionMs")
                refreshContinueWatchingList()
            } catch (e: Throwable) {
                println("[LCPlayer Progress VM] Error saving progress in repository: ${e.message}")
            }
        }
    }

    /**
     * Processa e filtra os registros de progresso local para montar a lista da seção
     * "Continuar assistindo" na Home.
     *
     * Regras estritas:
     * 1. Isolamento por lista: Apenas registros de `activeListId`.
     * 2. Exclusão de concluídos: Ignora itens com `completed == true` ou `positionMs >= 92% durationMs`.
     * 3. Ordenação: Ordenado por `updatedAt DESC` (mais recente primeiro).
     * 4. Agrupamento de Séries: Agrupa por `contentId` (Série), mantendo apenas o episódio em andamento mais recente.
     * 5. Associação com catálogos em memória: Associa capas e títulos dos catálogos em memória sem realizar chamadas de rede adicionais.
     */
    internal fun processContinueWatchingItems(
        activeListId: String,
        rawProgressList: List<ContentProgressItem>,
        currentState: ActivationUiState = _uiState.value
    ): List<ContinueWatchingItem> {
        if (activeListId.isBlank() || rawProgressList.isEmpty()) return emptyList()

        val validInProgress = rawProgressList.filter { item ->
            item.listId == activeListId &&
                item.positionMs > 0L &&
                item.durationMs > 0L &&
                !item.completed &&
                !ContentProgressItem.isCompleted(item.positionMs, item.durationMs)
        }

        if (validInProgress.isEmpty()) return emptyList()

        val groupedByContent = validInProgress.groupBy { "${it.contentType.name}:${it.contentId}" }
            .mapValues { (_, items) -> items.maxByOrNull { it.updatedAt }!! }
            .values

        val sortedItems = groupedByContent.sortedByDescending { it.updatedAt }
            .take(12)

        val vodCatalog = if (currentState.allVodStreams.isNotEmpty()) {
            currentState.allVodStreams.associateBy { it.streamId }
        } else {
            currentState.vodStreamsMap.values.flatten().associateBy { it.streamId }
        }

        val seriesCatalog = if (currentState.allSeriesStreams.isNotEmpty()) {
            currentState.allSeriesStreams.associateBy { it.seriesId }
        } else {
            currentState.seriesStreamsMap.values.flatten().associateBy { it.seriesId }
        }

        return sortedItems.map { progressItem ->
            when (progressItem.contentType) {
                ProgressContentType.VOD -> {
                    val vodMovie = vodCatalog[progressItem.contentId]
                    ContinueWatchingItem(
                        progressItem = progressItem,
                        title = vodMovie?.name ?: "Filme #${progressItem.contentId}",
                        coverUrl = vodMovie?.streamIcon,
                        rating = vodMovie?.rating,
                        containerExtension = vodMovie?.containerExtension ?: "mp4"
                    )
                }
                ProgressContentType.SERIES -> {
                    val series = seriesCatalog[progressItem.contentId]
                    ContinueWatchingItem(
                        progressItem = progressItem,
                        title = series?.name ?: "Série #${progressItem.contentId}",
                        coverUrl = series?.cover,
                        rating = series?.rating,
                        containerExtension = "mkv"
                    )
                }
            }
        }
    }

    /**
     * Atualiza a lista da seção "Continuar assistindo" no estado da UI para a lista ativa,
     * garantindo proteção contra condições de corrida entre requisições paralelas.
     */
    fun refreshContinueWatchingList() {
        val targetListId = _uiState.value.selectedListId ?: return
        val requestId = continueWatchingRequestId.incrementAndGet()

        scope.launch(ioDispatcher) {
            val rawList = repository.getContentProgressForList(targetListId)

            val latestState = _uiState.value
            val isRequestCurrent = requestId == continueWatchingRequestId.get()

            if (!isRequestCurrent || latestState.selectedListId != targetListId) {
                return@launch
            }

            val processed = processContinueWatchingItems(targetListId, rawList, latestState)

            if (requestId == continueWatchingRequestId.get() && _uiState.value.selectedListId == targetListId) {
                _uiState.value = _uiState.value.copy(continueWatchingList = processed)
            }
        }
    }

    /**
     * Salva o progresso de reprodução local de um Filme VOD em execução no player.
     * Protege contra eventos de mídia obsoletos de outros filmes.
     */
    fun saveMovieProgress(
        streamId: String,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false
    ) {
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: currentState.primaryListId ?: return
        if (streamId.isBlank() || (currentState.selectedVodStreamId != null && streamId != currentState.selectedVodStreamId)) {
            println("[LCPlayer Progress VM] saveMovieProgress rejected: streamId mismatch or blank (selected=${currentState.selectedVodStreamId})")
            return
        }
        saveSessionProgress(
            session = PlaybackSessionIdentity(listId, ProgressContentType.VOD, streamId, null),
            positionMs = positionMs,
            durationMs = durationMs,
            forceCompleted = forceCompleted
        )
    }

    /**
     * Salva o progresso de reprodução local de um Episódio de Série em execução no player.
     * Protege contra eventos de mídia obsoletos de outras séries/episódios.
     */
    fun saveEpisodeProgress(
        seriesId: String,
        episodeId: String,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false
    ) {
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: currentState.primaryListId ?: return
        if (seriesId.isBlank() || episodeId.isBlank()) return
        if ((currentState.selectedSeriesId != null && seriesId != currentState.selectedSeriesId) ||
            (currentState.playingEpisode != null && episodeId != currentState.playingEpisode.id)) {
            println("[LCPlayer Progress VM] saveEpisodeProgress rejected: series/episode mismatch")
            return
        }
        saveSessionProgress(
            session = PlaybackSessionIdentity(listId, ProgressContentType.SERIES, seriesId, episodeId),
            positionMs = positionMs,
            durationMs = durationMs,
            forceCompleted = forceCompleted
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
     * Consulta as categorias reais de Séries sob demanda para a lista selecionada (Etapa 10.1).
     */
    fun loadSeriesCategoriesForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                seriesCategories = emptyList(),
                selectedSeriesCategoryId = null,
                isLoadingSeriesCategories = false,
                seriesCategoriesErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                seriesCategories = emptyList(),
                selectedSeriesCategoryId = null,
                isLoadingSeriesCategories = false,
                seriesCategoriesErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if ((currentState.isLoadingSeriesCategories || currentState.seriesCategories.isNotEmpty()) && !forceRefresh) return

        val requestId = seriesCategoriesRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingSeriesCategories = true,
            seriesCategoriesErrorMessage = null,
            seriesStreamsMap = if (forceRefresh) emptyMap() else currentState.seriesStreamsMap,
            loadingSeriesCategoryIds = if (forceRefresh) emptySet() else currentState.loadingSeriesCategoryIds,
            seriesStreamsErrorMap = if (forceRefresh) emptyMap() else currentState.seriesStreamsErrorMap,
            selectedSeriesId = if (forceRefresh) null else currentState.selectedSeriesId,
            allSeriesStreams = if (forceRefresh) emptyList() else currentState.allSeriesStreams,
            hasLoadedAllSeriesStreams = if (forceRefresh) false else currentState.hasLoadedAllSeriesStreams,
            isLoadingAllSeriesStreams = if (forceRefresh) false else currentState.isLoadingAllSeriesStreams,
            allSeriesStreamsErrorMessage = if (forceRefresh) null else currentState.allSeriesStreamsErrorMessage,
            seriesDetailsMap = if (forceRefresh) emptyMap() else currentState.seriesDetailsMap,
            isViewingSeriesDetails = if (forceRefresh) false else currentState.isViewingSeriesDetails,
            isPlayingSeriesEpisode = if (forceRefresh) false else currentState.isPlayingSeriesEpisode
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchSeriesCategoriesForList(targetListId)

            val latestState = _uiState.value
            if (requestId != seriesCategoriesRequestId.get() ||
                latestState.selectedListId != targetListId ||
                (latestState.currentNavSection != AppNavSection.SERIES &&
                    !(latestState.currentNavSection == AppNavSection.SETTINGS && latestState.isSettingsUnlocked)) ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (requestId == seriesCategoriesRequestId.get() && latestState.selectedListId == targetListId) {
                    _uiState.value = _uiState.value.copy(isLoadingSeriesCategories = false)
                }
                return@launch
            }

            when (result) {
                is SeriesCategoriesResult.Success -> {
                    val firstCatId = result.categories.firstOrNull()?.id
                    _uiState.value = _uiState.value.copy(
                        seriesCategories = result.categories,
                        selectedSeriesCategoryId = firstCatId,
                        isLoadingSeriesCategories = false,
                        seriesCategoriesErrorMessage = null
                    )
                }
                is SeriesCategoriesResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        seriesCategories = emptyList(),
                        selectedSeriesCategoryId = null,
                        isLoadingSeriesCategories = false,
                        seriesCategoriesErrorMessage = result.displayMessage
                    )
                }
                is SeriesCategoriesResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        seriesCategories = emptyList(),
                        selectedSeriesCategoryId = null,
                        isLoadingSeriesCategories = false,
                        seriesCategoriesErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Consulta as Séries (action=get_series) sob demanda para a categoria especificada.
     */
    fun loadSeriesForCategory(
        categoryId: String,
        categoryName: String,
        forceRefresh: Boolean = false
    ) {
        if (categoryId == "__VIRTUAL_FAVORITES__") return
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                seriesStreamsErrorMap = currentState.seriesStreamsErrorMap + (categoryId to "Dispositivo não está ativo ou não foi verificado online"),
                loadingSeriesCategoryIds = currentState.loadingSeriesCategoryIds - categoryId
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                seriesStreamsErrorMap = currentState.seriesStreamsErrorMap + (categoryId to "Nenhuma lista ativa selecionada"),
                loadingSeriesCategoryIds = currentState.loadingSeriesCategoryIds - categoryId
            )
            return
        }

        if (currentState.loadingSeriesCategoryIds.contains(categoryId)) return
        if (!forceRefresh && currentState.seriesStreamsMap.containsKey(categoryId)) return

        val requestId = nextSeriesStreamsRequestId(categoryId)

        _uiState.value = _uiState.value.copy(
            loadingSeriesCategoryIds = currentState.loadingSeriesCategoryIds + categoryId,
            seriesStreamsErrorMap = currentState.seriesStreamsErrorMap - categoryId
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchSeriesForCategory(targetListId, categoryId, categoryName)

            val latestState = _uiState.value
            val currentCounter = seriesStreamsRequestIdMap[categoryId]?.get() ?: 0L

            if (requestId != currentCounter ||
                latestState.selectedListId != targetListId ||
                latestState.currentNavSection != AppNavSection.SERIES ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (requestId == currentCounter) {
                    _uiState.value = _uiState.value.copy(
                        loadingSeriesCategoryIds = _uiState.value.loadingSeriesCategoryIds - categoryId
                    )
                }
                return@launch
            }

            when (result) {
                is SeriesStreamsResult.Success -> {
                    val isCurrentCat = _uiState.value.selectedSeriesCategoryId == categoryId
                    val currentSeriesId = _uiState.value.selectedSeriesId

                    val newSeriesId = if (isCurrentCat) {
                        if (currentSeriesId != null && result.seriesList.any { it.seriesId == currentSeriesId }) {
                            currentSeriesId
                        } else {
                            result.seriesList.firstOrNull()?.seriesId
                        }
                    } else {
                        currentSeriesId
                    }

                    _uiState.value = _uiState.value.copy(
                        seriesStreamsMap = _uiState.value.seriesStreamsMap + (categoryId to result.seriesList),
                        loadingSeriesCategoryIds = _uiState.value.loadingSeriesCategoryIds - categoryId,
                        seriesStreamsErrorMap = _uiState.value.seriesStreamsErrorMap - categoryId,
                        selectedSeriesId = newSeriesId
                    )
                }
                is SeriesStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingSeriesCategoryIds = _uiState.value.loadingSeriesCategoryIds - categoryId,
                        seriesStreamsErrorMap = _uiState.value.seriesStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
                is SeriesStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        loadingSeriesCategoryIds = _uiState.value.loadingSeriesCategoryIds - categoryId,
                        seriesStreamsErrorMap = _uiState.value.seriesStreamsErrorMap + (categoryId to result.displayMessage)
                    )
                }
            }
        }
    }

    /**
     * Consulta o catálogo completo de Séries sob demanda para a lista selecionada.
     */
    fun loadAllSeriesForSelectedList(forceRefresh: Boolean = false) {
        val currentState = _uiState.value
        val targetListId = currentState.selectedListId

        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                allSeriesStreams = emptyList(),
                hasLoadedAllSeriesStreams = false,
                isLoadingAllSeriesStreams = false,
                allSeriesStreamsErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        if (targetListId.isNullOrBlank() || currentState.listSummaries.none { it.id == targetListId }) {
            _uiState.value = _uiState.value.copy(
                allSeriesStreams = emptyList(),
                hasLoadedAllSeriesStreams = false,
                isLoadingAllSeriesStreams = false,
                allSeriesStreamsErrorMessage = "Nenhuma lista ativa selecionada"
            )
            return
        }

        if (currentState.isLoadingAllSeriesStreams || (currentState.hasLoadedAllSeriesStreams && !forceRefresh)) return

        val requestId = allSeriesStreamsRequestId.incrementAndGet()

        _uiState.value = _uiState.value.copy(
            isLoadingAllSeriesStreams = true,
            allSeriesStreamsErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            val result = repository.fetchAllSeries(targetListId)

            val latestState = _uiState.value
            val isRequestCurrent = requestId == allSeriesStreamsRequestId.get()
            val isNavValid = latestState.currentNavSection == AppNavSection.SERIES || latestState.currentNavSection == AppNavSection.HOME

            if (!isRequestCurrent ||
                latestState.selectedListId != targetListId ||
                !isNavValid ||
                !latestState.isOnlineConfirmed ||
                latestState.credentials?.status != ActivationStatus.ACTIVE ||
                latestState.listSummaries.none { it.id == targetListId }
            ) {
                if (isRequestCurrent) {
                    _uiState.value = _uiState.value.copy(isLoadingAllSeriesStreams = false)
                }
                return@launch
            }

            when (result) {
                is SeriesStreamsResult.Success -> {
                    val seriesByCat = result.seriesList.groupBy { it.categoryId }
                    val currentMap = _uiState.value.seriesStreamsMap
                    val updatedMap = currentMap + seriesByCat.filterKeys { it.isNotBlank() }

                    _uiState.value = _uiState.value.copy(
                        allSeriesStreams = result.seriesList,
                        hasLoadedAllSeriesStreams = true,
                        seriesStreamsMap = updatedMap,
                        isLoadingAllSeriesStreams = false,
                        allSeriesStreamsErrorMessage = null
                    )
                    refreshContinueWatchingList()
                }
                is SeriesStreamsResult.AuthError -> {
                    _uiState.value = _uiState.value.copy(
                        allSeriesStreams = emptyList(),
                        hasLoadedAllSeriesStreams = false,
                        isLoadingAllSeriesStreams = false,
                        allSeriesStreamsErrorMessage = result.displayMessage
                    )
                }
                is SeriesStreamsResult.NetworkError -> {
                    _uiState.value = _uiState.value.copy(
                        allSeriesStreams = emptyList(),
                        hasLoadedAllSeriesStreams = false,
                        isLoadingAllSeriesStreams = false,
                        allSeriesStreamsErrorMessage = result.displayMessage
                    )
                }
            }
        }
    }

    /**
     * Consulta os detalhes completos de uma Série com temporadas e episódios (action=get_series_info).
     * Protegido por contadores de requisição atômicos, descarte de requisições duplicadas/obsoletas e isolamento de cache por lista.
     */
    fun loadSeriesDetails(seriesId: String) {
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: return

        if (seriesId.isBlank()) return
        if (!currentState.isOnlineConfirmed || currentState.credentials?.status != ActivationStatus.ACTIVE) {
            _uiState.value = _uiState.value.copy(
                isLoadingSeriesDetails = false,
                seriesDetailsErrorMessage = "Dispositivo não está ativo ou não foi verificado online"
            )
            return
        }

        val cacheKey = "$listId:$seriesId"

        // Cache em memória de detalhes de séries isolado por listaId:seriesId
        val cached = seriesDetailsCache[cacheKey]
        if (cached != null) {
            val initialSeasonNum = _uiState.value.selectedSeasonNumMap[seriesId]
                ?: cached.seasons.firstOrNull()?.seasonNumber ?: 1

            _uiState.value = _uiState.value.copy(
                seriesDetailsMap = _uiState.value.seriesDetailsMap + (seriesId to cached),
                selectedSeasonNumMap = _uiState.value.selectedSeasonNumMap + (seriesId to initialSeasonNum),
                isLoadingSeriesDetails = false,
                seriesDetailsErrorMessage = null
            )
            return
        }

        // Tenta reservar a chave de forma atômica na thread principal antes de disparar a corrotina
        if (!loadingSeriesDetailsKeys.add(cacheKey)) {
            return
        }

        val requestId = nextSeriesDetailsRequestId(seriesId)

        _uiState.value = _uiState.value.copy(
            isLoadingSeriesDetails = true,
            seriesDetailsErrorMessage = null
        )

        scope.launch(ioDispatcher) {
            try {
                val result = repository.fetchSeriesDetailsForSeries(listId, seriesId)

                val latestState = _uiState.value
                val currentCounter = seriesDetailsRequestIdMap[seriesId]?.get() ?: 0L

                if (requestId != currentCounter ||
                    latestState.selectedSeriesId != seriesId ||
                    latestState.selectedListId != listId ||
                    latestState.currentNavSection != AppNavSection.SERIES ||
                    !latestState.isViewingSeriesDetails ||
                    !latestState.isOnlineConfirmed ||
                    latestState.credentials?.status != ActivationStatus.ACTIVE ||
                    latestState.listSummaries.none { it.id == listId }
                ) {
                    if (requestId == currentCounter && latestState.selectedSeriesId == seriesId) {
                        _uiState.value = _uiState.value.copy(isLoadingSeriesDetails = false)
                    }
                    return@launch
                }

                when (result) {
                    is SeriesDetailsResult.Success -> {
                        seriesDetailsCache[cacheKey] = result.details

                        val firstSeasonNum = result.details.seasons.firstOrNull()?.seasonNumber
                            ?: result.details.episodesBySeason.keys.sorted().firstOrNull() ?: 1

                        val updatedSeasonMap = if (latestState.selectedSeasonNumMap.containsKey(seriesId)) {
                            latestState.selectedSeasonNumMap
                        } else {
                            latestState.selectedSeasonNumMap + (seriesId to firstSeasonNum)
                        }

                        _uiState.value = _uiState.value.copy(
                            seriesDetailsMap = _uiState.value.seriesDetailsMap + (seriesId to result.details),
                            selectedSeasonNumMap = updatedSeasonMap,
                            isLoadingSeriesDetails = false,
                            seriesDetailsErrorMessage = null
                        )
                    }
                    is SeriesDetailsResult.Error -> {
                        _uiState.value = _uiState.value.copy(
                            isLoadingSeriesDetails = false,
                            seriesDetailsErrorMessage = result.displayMessage
                        )
                    }
                }
            } finally {
                loadingSeriesDetailsKeys.remove(cacheKey)
            }
        }
    }

    /**
     * Seleciona uma categoria de Séries e carrega suas séries sob demanda.
     */
    fun selectSeriesCategory(categoryId: String) {
        val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"
        if (categoryId == virtualFavoritesCatId) {
            val targetListId = _uiState.value.selectedListId
            val favoriteIds = _uiState.value.favoritesList
                .filter { it.contentType == FavoriteContentType.SERIES && it.listId == targetListId }
                .map { it.contentId }
                .toSet()

            val cachedAvailable = if (_uiState.value.hasLoadedAllSeriesStreams) {
                _uiState.value.filteredAllSeriesStreams
            } else {
                _uiState.value.filteredSeriesStreamsMap.values.flatten().distinctBy { it.seriesId }
            }
            val cachedFavSeries = cachedAvailable.filter { it.seriesId in favoriteIds }
            val resolvedFavoriteIdsInCache = cachedFavSeries.map { it.seriesId }.toSet()

            val newSelectedSeriesId = cachedFavSeries.firstOrNull()?.seriesId

            _uiState.value = _uiState.value.copy(
                selectedSeriesCategoryId = categoryId,
                selectedSeriesId = newSelectedSeriesId
            )

            val needsFetchUnresolved = favoriteIds.isNotEmpty() && !favoriteIds.all { it in resolvedFavoriteIdsInCache }
            if (needsFetchUnresolved && !_uiState.value.hasLoadedAllSeriesStreams && !_uiState.value.isLoadingAllSeriesStreams) {
                loadAllSeriesForSelectedList(false)
            }
            return
        }

        val catObj = _uiState.value.seriesCategories.firstOrNull { it.id == categoryId }
        if (catObj != null) {
            val cachedSeries = _uiState.value.seriesStreamsMap[categoryId]
            val newSelectedSeriesId = cachedSeries?.firstOrNull()?.seriesId

            _uiState.value = _uiState.value.copy(
                selectedSeriesCategoryId = categoryId,
                selectedSeriesId = newSelectedSeriesId
            )
            loadSeriesForCategory(categoryId = catObj.id, categoryName = catObj.name)
        }
    }

    /**
     * Seleciona uma série do catálogo.
     */
    fun selectSeries(seriesId: String) {
        val currentCatId = _uiState.value.selectedSeriesCategoryId
        val currentCatSeries = currentCatId?.let { _uiState.value.seriesStreamsMap[it] } ?: emptyList()
        val allSeries = _uiState.value.allSeriesStreams

        val seriesExists = currentCatSeries.any { it.seriesId == seriesId } ||
                allSeries.any { it.seriesId == seriesId }

        if (seriesExists) {
            _uiState.value = _uiState.value.copy(selectedSeriesId = seriesId)
        }
    }

    /**
     * Seleciona uma série e navega para a tela própria de detalhes (Etapa 10.2).
     */
    fun selectSeriesAndShowDetails(seriesId: String) {
        val series = _uiState.value.filteredAllSeriesStreams.firstOrNull { it.seriesId == seriesId }
        requestPlaybackOrDetails(_uiState.value.selectedListId, "series", series?.categoryId, seriesId) {
            selectSeries(seriesId)
            _uiState.value = _uiState.value.copy(
                isViewingSeriesDetails = true,
                isLoadingSeriesDetails = false,
                seriesDetailsErrorMessage = null,
                episodeNoticeMessage = null
            )
            loadSeriesDetails(seriesId)
        }
    }

    /**
     * Retorna da tela de detalhes para o catálogo de séries mantendo a categoria e a busca intactos.
     */
    fun closeSeriesDetailsAndReturnToCatalog() {
        _uiState.value = _uiState.value.copy(
            isViewingSeriesDetails = false,
            isLoadingSeriesDetails = false,
            seriesDetailsErrorMessage = null,
            episodeNoticeMessage = null
        )
    }

    /**
     * Seleciona a temporada ativa de uma série na tela de detalhes.
     */
    fun selectSeason(seriesId: String, seasonNum: Int) {
        _uiState.value = _uiState.value.copy(
            selectedSeasonNumMap = _uiState.value.selectedSeasonNumMap + (seriesId to seasonNum)
        )
    }

    /**
     * Seleciona um episódio na tela de detalhes (preparando o estado para a Etapa 10.3).
     */
    fun selectEpisode(episodeId: String, episodeTitle: String) {
        _uiState.value = _uiState.value.copy(
            selectedEpisodeId = episodeId,
            episodeNoticeMessage = "● Episódio Selecionado: $episodeTitle (A reprodução de episódios será ativada na Etapa 10.3)"
        )
    }

    /**
     * Atualiza a busca por nome de série.
     */
    fun updateSeriesSearchQuery(query: String) {
        val previousQueryWasActive = _uiState.value.seriesSearchQuery.trim().isNotEmpty()
        val newQueryIsBlank = query.trim().isEmpty()

        val nextSelectedSeriesId = if (previousQueryWasActive && newQueryIsBlank) {
            val currentCatId = _uiState.value.selectedSeriesCategoryId
            val currentCatSeries = currentCatId?.let { _uiState.value.seriesStreamsMap[it] } ?: emptyList()
            val currentSeriesBelongsToCat = currentCatSeries.any { it.seriesId == _uiState.value.selectedSeriesId }

            if (currentSeriesBelongsToCat) {
                _uiState.value.selectedSeriesId
            } else {
                currentCatSeries.firstOrNull()?.seriesId
            }
        } else {
            _uiState.value.selectedSeriesId
        }

        _uiState.value = _uiState.value.copy(
            seriesSearchQuery = query,
            selectedSeriesId = nextSelectedSeriesId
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
                channelEpgStates = _uiState.value.channelEpgStates + (finalState.streamId to finalState)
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
        val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"
        if (categoryId == virtualFavoritesCatId) {
            val favoriteIds = _uiState.value.favoritesList
                .filter { it.contentType == FavoriteContentType.LIVE_TV && it.listId == _uiState.value.selectedListId }
                .map { it.contentId }
                .toSet()
            val allAvailable = if (_uiState.value.hasLoadedAllLiveStreams) {
                _uiState.value.filteredAllLiveStreams
            } else {
                _uiState.value.filteredLiveStreamsMap.values.flatten().distinctBy { it.streamId }
            }
            val favChannels = allAvailable.filter { it.streamId in favoriteIds }
            val newSelectedStreamId = favChannels.firstOrNull()?.streamId

            _uiState.value = _uiState.value.copy(
                selectedLiveCategoryId = categoryId,
                selectedStreamId = newSelectedStreamId
            )
            if (!_uiState.value.hasLoadedAllLiveStreams && !_uiState.value.isLoadingAllLiveStreams) {
                loadAllLiveStreamsForSelectedList(false)
            }
            return
        }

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
        val allChannels = _uiState.value.filteredAllLiveStreams + _uiState.value.filteredLiveStreamsMap.values.flatten()
        val ch = allChannels.firstOrNull { it.streamId == streamId }
        requestPlaybackOrDetails(_uiState.value.selectedListId, "live", ch?.categoryId, streamId) {
            val currentCatId = _uiState.value.selectedLiveCategoryId
            val currentCatChannels = currentCatId?.let { _uiState.value.filteredLiveStreamsMap[it] } ?: emptyList()

            val channelExistsInCurrent = currentCatChannels.any { it.streamId == streamId } ||
                    allChannels.any { it.streamId == streamId }

            if (channelExistsInCurrent) {
                _uiState.value = _uiState.value.copy(selectedStreamId = streamId)
                loadEpgForSelectedChannel(streamId)
            }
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
                seriesDetailsCache.clear()
                epgFetchJob?.cancel()
            }
            loadFavoritesForList(listId)
            _uiState.value = _uiState.value.copy(
                selectedListId = listId,
                isHomeActive = true,
                currentNavSection = AppNavSection.HOME,
                continueWatchingList = if (isNewList) emptyList() else _uiState.value.continueWatchingList,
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
                seriesCategories = if (isNewList) emptyList() else _uiState.value.seriesCategories,
                selectedSeriesCategoryId = if (isNewList) null else _uiState.value.selectedSeriesCategoryId,
                seriesCategoriesErrorMessage = if (isNewList) null else _uiState.value.seriesCategoriesErrorMessage,
                isLoadingSeriesCategories = if (isNewList) false else _uiState.value.isLoadingSeriesCategories,
                seriesStreamsMap = if (isNewList) emptyMap() else _uiState.value.seriesStreamsMap,
                loadingSeriesCategoryIds = if (isNewList) emptySet() else _uiState.value.loadingSeriesCategoryIds,
                seriesStreamsErrorMap = if (isNewList) emptyMap() else _uiState.value.seriesStreamsErrorMap,
                selectedSeriesId = if (isNewList) null else _uiState.value.selectedSeriesId,
                seriesSearchQuery = if (isNewList) "" else _uiState.value.seriesSearchQuery,
                allSeriesStreams = if (isNewList) emptyList() else _uiState.value.allSeriesStreams,
                hasLoadedAllSeriesStreams = if (isNewList) false else _uiState.value.hasLoadedAllSeriesStreams,
                isLoadingAllSeriesStreams = if (isNewList) false else _uiState.value.isLoadingAllSeriesStreams,
                allSeriesStreamsErrorMessage = if (isNewList) null else _uiState.value.allSeriesStreamsErrorMessage,
                seriesDetailsMap = if (isNewList) emptyMap() else _uiState.value.seriesDetailsMap,
                selectedSeasonNumMap = if (isNewList) emptyMap() else _uiState.value.selectedSeasonNumMap,
                selectedEpisodeId = if (isNewList) null else _uiState.value.selectedEpisodeId,
                isViewingSeriesDetails = if (isNewList) false else _uiState.value.isViewingSeriesDetails,
                isLoadingSeriesDetails = if (isNewList) false else _uiState.value.isLoadingSeriesDetails,
                seriesDetailsErrorMessage = if (isNewList) null else _uiState.value.seriesDetailsErrorMessage,
                episodeNoticeMessage = if (isNewList) null else _uiState.value.episodeNoticeMessage,
                isPlayingSeriesEpisode = if (isNewList) false else _uiState.value.isPlayingSeriesEpisode,
                playingEpisode = if (isNewList) null else _uiState.value.playingEpisode,
                isFullscreen = false
            )
            refreshContinueWatchingList()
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
     * Define a preferência de formato de hora (True para 24h, False para 12h AM/PM).
     */
    fun setTimeFormat(is24h: Boolean) {
        repository.saveTimeFormat(is24h)
        _uiState.value = _uiState.value.copy(is24HourFormat = is24h)
    }

    /**
     * Retorna da Home para a tela de seleção Minhas Listas sem alterar a preferência salva.
     */
    fun returnToListsFromHome() {
        liveCategoriesRequestId.incrementAndGet()
        invalidateAllStreamsRequests()
        epgCache.clear()
        vodDetailsCache.clear()
        seriesDetailsCache.clear()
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
            seriesCategories = emptyList(),
            selectedSeriesCategoryId = null,
            isLoadingSeriesCategories = false,
            seriesStreamsMap = emptyMap(),
            loadingSeriesCategoryIds = emptySet(),
            seriesStreamsErrorMap = emptyMap(),
            selectedSeriesId = null,
            seriesSearchQuery = "",
            allSeriesStreams = emptyList(),
            hasLoadedAllSeriesStreams = false,
            isLoadingAllSeriesStreams = false,
            allSeriesStreamsErrorMessage = null,
            seriesDetailsMap = emptyMap(),
            selectedSeasonNumMap = emptyMap(),
            selectedEpisodeId = null,
            isViewingSeriesDetails = false,
            isLoadingSeriesDetails = false,
            seriesDetailsErrorMessage = null,
            episodeNoticeMessage = null,
            isPlayingSeriesEpisode = false,
            playingEpisode = null,
            isFullscreen = false
        )
    }

    private suspend fun checkStatusOnlineInternal(): Boolean {
        if (_uiState.value.credentials == null) return false

        _uiState.value = _uiState.value.copy(
            isCheckingOnline = true,
            networkErrorMessage = null,
            listErrorMessage = null
        )

        val checkResult = repository.checkDeviceStatusAndListsOnline()
        if (checkResult !is DeviceCheckResult.Success || checkResult.activationStatus != ActivationStatus.ACTIVE) {
            startAutoCheckIfNeeded()
        }
        val reloadedCreds = repository.getDeviceCredentials()
        val updatedSummaries = repository.getListSummaries()
        val savedPrimaryId = repository.getPrimaryListId()

        return when (checkResult) {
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

                val isNowActive = checkResult.activationStatus == ActivationStatus.ACTIVE
                if (isNowActive) {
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
                    seriesDetailsCache.clear()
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
                    pairingUrl = if (isNowActive) null else _uiState.value.pairingUrl,
                    pairingCode = if (isNowActive) null else _uiState.value.pairingCode,
                    pairingExpiresAt = if (isNowActive) 0L else _uiState.value.pairingExpiresAt,
                    isLoadingPairing = if (isNowActive) false else _uiState.value.isLoadingPairing,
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
                    seriesCategories = if (listChangedOrRemoved) emptyList() else _uiState.value.seriesCategories,
                    selectedSeriesCategoryId = if (listChangedOrRemoved) null else _uiState.value.selectedSeriesCategoryId,
                    seriesCategoriesErrorMessage = if (listChangedOrRemoved) null else _uiState.value.seriesCategoriesErrorMessage,
                    isLoadingSeriesCategories = if (listChangedOrRemoved) false else _uiState.value.isLoadingSeriesCategories,
                    seriesStreamsMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.seriesStreamsMap,
                    loadingSeriesCategoryIds = if (listChangedOrRemoved) emptySet() else _uiState.value.loadingSeriesCategoryIds,
                    seriesStreamsErrorMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.seriesStreamsErrorMap,
                    selectedSeriesId = if (listChangedOrRemoved) null else _uiState.value.selectedSeriesId,
                    seriesSearchQuery = if (listChangedOrRemoved) "" else _uiState.value.seriesSearchQuery,
                    allSeriesStreams = if (listChangedOrRemoved) emptyList() else _uiState.value.allSeriesStreams,
                    hasLoadedAllSeriesStreams = if (listChangedOrRemoved) false else _uiState.value.hasLoadedAllSeriesStreams,
                    isLoadingAllSeriesStreams = if (listChangedOrRemoved) false else _uiState.value.isLoadingAllSeriesStreams,
                    allSeriesStreamsErrorMessage = if (listChangedOrRemoved) null else _uiState.value.allSeriesStreamsErrorMessage,
                    seriesDetailsMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.seriesDetailsMap,
                    selectedSeasonNumMap = if (listChangedOrRemoved) emptyMap() else _uiState.value.selectedSeasonNumMap,
                    selectedEpisodeId = if (listChangedOrRemoved) null else _uiState.value.selectedEpisodeId,
                    isViewingSeriesDetails = if (listChangedOrRemoved) false else _uiState.value.isViewingSeriesDetails,
                    isLoadingSeriesDetails = if (listChangedOrRemoved) false else _uiState.value.isLoadingSeriesDetails,
                    seriesDetailsErrorMessage = if (listChangedOrRemoved) null else _uiState.value.seriesDetailsErrorMessage,
                    episodeNoticeMessage = if (listChangedOrRemoved) null else _uiState.value.episodeNoticeMessage,
                    isPlayingSeriesEpisode = if (listChangedOrRemoved) false else _uiState.value.isPlayingSeriesEpisode,
                    playingEpisode = if (listChangedOrRemoved) null else _uiState.value.playingEpisode,
                    networkErrorMessage = null,
                    listErrorMessage = checkResult.listErrorMessage,
                    isFullscreen = if (listChangedOrRemoved) false else _uiState.value.isFullscreen
                )
                if (nextSelectedId != null) {
                    loadFavoritesForList(nextSelectedId)
                }
                true
            }
            is DeviceCheckResult.Error -> {
                liveCategoriesRequestId.incrementAndGet()
                invalidateAllStreamsRequests()
                epgCache.clear()
                vodDetailsCache.clear()
                seriesDetailsCache.clear()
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
                    seriesCategories = emptyList(),
                    selectedSeriesCategoryId = null,
                    isLoadingSeriesCategories = false,
                    seriesStreamsMap = emptyMap(),
                    loadingSeriesCategoryIds = emptySet(),
                    seriesStreamsErrorMap = emptyMap(),
                    selectedSeriesId = null,
                    seriesSearchQuery = "",
                    allSeriesStreams = emptyList(),
                    hasLoadedAllSeriesStreams = false,
                    isLoadingAllSeriesStreams = false,
                    allSeriesStreamsErrorMessage = null,
                    seriesDetailsMap = emptyMap(),
                    selectedSeasonNumMap = emptyMap(),
                    selectedEpisodeId = null,
                    isViewingSeriesDetails = false,
                    isLoadingSeriesDetails = false,
                    seriesDetailsErrorMessage = null,
                    episodeNoticeMessage = null,
                    isPlayingSeriesEpisode = false,
                    playingEpisode = null,
                    networkErrorMessage = checkResult.displayMessage,
                    listErrorMessage = null,
                    isFullscreen = false
                )
                false
            }
        }
    }

    fun clearNetworkError() {
        _uiState.value = _uiState.value.copy(networkErrorMessage = null, listErrorMessage = null)
    }
}
