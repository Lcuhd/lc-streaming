package com.example.ui.activation

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsManager
import com.example.data.local.entity.SeriesProgressEntity
import com.example.data.remote.LcAdminDeleteResponse
import com.example.data.remote.LcAdminListsResponse
import com.example.data.remote.LcAdminResponse
import com.example.data.repository.DeviceRepository
import com.example.data.remote.XtreamEpgClient
import com.example.domain.model.ActivationStatus
import com.example.domain.model.CategoryLoadResult
import com.example.domain.model.CategoryType
import com.example.domain.model.ConnectionTestDialogState
import com.example.domain.model.DeviceListModel
import com.example.domain.model.ListContentCategoriesState
import com.example.domain.model.ListStatus
import com.example.domain.model.LivePlayerState
import com.example.domain.model.LiveStreamChannel
import com.example.domain.model.LiveStreamsLoadResult
import com.example.domain.model.LiveStreamsState
import com.example.domain.model.ShortEpgFetchResult
import com.example.domain.model.ShortEpgState
import com.example.domain.model.XtreamAuthResult
import com.example.domain.model.EpisodeItem
import com.example.domain.model.SeriesButtonState
import com.example.domain.model.SeriesDetailsLoadResult
import com.example.domain.model.SeriesDetailsState
import com.example.domain.model.SeriesItem
import com.example.domain.model.SeriesLoadResult
import com.example.domain.model.SeriesState
import com.example.domain.model.getNextEpisode
import com.example.domain.model.VodDetailsLoadResult
import com.example.domain.model.VodDetailsState
import com.example.domain.model.VodMovie
import com.example.domain.model.VodStreamsLoadResult
import com.example.domain.model.VodStreamsState
import com.example.domain.model.XtreamCategory
import com.example.util.XtreamStreamUrlBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class ActivationViewModel(application: Application) : AndroidViewModel(application) {

    private var userManualLoggedOut = false

    private val database = AppDatabase.getDatabase(application)
    private val repository = DeviceRepository(
        context = application,
        deviceInfoDao = database.deviceInfoDao(),
        seriesProgressDao = database.seriesProgressDao(),
        favoriteDao = database.favoriteDao(),
        parentalProtectionDao = database.parentalProtectionDao()
    )

    private val _sessionUnlockedTargets = MutableStateFlow<Set<String>>(emptySet())
    val sessionUnlockedTargets: StateFlow<Set<String>> = _sessionUnlockedTargets.asStateFlow()

    private val _manualProtectionsCache = MutableStateFlow<Set<String>>(emptySet())
    val manualProtectionsCache: StateFlow<Set<String>> = _manualProtectionsCache.asStateFlow()

    private val xtreamEpgClient = XtreamEpgClient()
    private val epgCache = ConcurrentHashMap<String, Pair<Long, ShortEpgState>>()
    private var epgFetchJob: Job? = null
    private var homeRecentJob: Job? = null
    private var currentlyFocusedStreamId: String? = null

    private val _uiState = MutableStateFlow(ActivationUiState())
    val uiState: StateFlow<ActivationUiState> = _uiState.asStateFlow()
    // Catalogo geral usado exclusivamente pela pesquisa de TV.
    private val _liveSearchCatalog =
        MutableStateFlow<Pair<String, List<LiveStreamChannel>>?>(null)
    val liveSearchCatalog:
        StateFlow<Pair<String, List<LiveStreamChannel>>?> =
        _liveSearchCatalog.asStateFlow()

    private val _isLoadingLiveSearchCatalog = MutableStateFlow(false)
    val isLoadingLiveSearchCatalog: StateFlow<Boolean> =
        _isLoadingLiveSearchCatalog.asStateFlow()

    private var liveSearchCatalogJob: Job? = null
    private var liveSearchCatalogListId: String? = null

    // Controlador independente do pareamento QR Code.
    private val pairingController = PairingController(viewModelScope)
    val pairingState: StateFlow<PairingUiState> = pairingController.state
    fun startPairingMonitoring() {
        val current = _uiState.value

        if (current.currentSection != AppScreenSection.ACTIVATION) return
        if (current.status == ActivationStatus.ACTIVE) return
        if (current.deviceId.isBlank() || current.key.isBlank()) return

        pairingController.startPolling(
            deviceId = current.deviceId,
            key = current.key
        )
    }

    fun stopPairingMonitoring() {
        pairingController.stopPolling()
    }

    fun stopPairingSession() {
        pairingController.stop()
    }
    fun requestPairingQrCode() {
        val current = _uiState.value

        if (current.currentSection != AppScreenSection.ACTIVATION) return
        if (current.status == ActivationStatus.ACTIVE) return

        requestPairingTokenForCurrentDevice()
    }

    fun requestSettingsPairingQrCode() {
        val current = _uiState.value

        if (current.currentSection != AppScreenSection.CONTENT_CATEGORIES) return
        if (current.status != ActivationStatus.ACTIVE) return

        requestPairingTokenForCurrentDevice()
    }

    private fun requestPairingTokenForCurrentDevice() {
        val current = _uiState.value

        if (current.isChecking || current.isResolvingStartupRoute) return
        if (current.deviceId.isBlank() || current.key.isBlank()) return

        val installId = try {
            com.example.data.local.InstallIdStorage(
                getApplication<Application>()
            ).getOrCreateInstallId()
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    toastFeedback = "Não foi possível preparar o pareamento."
                )
            }
            return
        }

        pairingController.requestToken(
            deviceId = current.deviceId,
            key = current.key,
            platform = "android",
            installId = installId
        )
    }

    companion object {
        private const val TAG = "LCPlayer_Admin"
    }

    init {
        loadOrInitializeDevice()
        observeDeviceChanges()
    }

    private fun loadOrInitializeDevice() {
        viewModelScope.launch {
            _uiState.update { it.copy(isChecking = true) }
            val credentials = repository.getOrCreateDeviceCredentials()
            _uiState.update {
                it.copy(
                    deviceId = credentials.deviceId,
                    key = credentials.key,
                    status = credentials.status,
                    lastCheckedTimestamp = credentials.lastCheckedAt
                )
            }

            if (credentials.deviceId.isNotBlank() && credentials.key.isNotBlank()) {
                val response = repository.checkDeviceStatusOnline(credentials.deviceId, credentials.key)
                when (response) {
                    is LcAdminResponse.Success -> {
                        _uiState.update {
                            it.copy(
                                status = response.activationStatus,
                                lastCheckedTimestamp = System.currentTimeMillis(),
                                isChecking = false
                            )
                        }
                        if (response.activationStatus == ActivationStatus.ACTIVE) {
                            fetchDeviceLists(navigateToSectionIfActive = true)
                        } else {
                            _uiState.update { it.copy(isResolvingStartupRoute = false) }
                        }
                    }
                    is LcAdminResponse.Error -> {
                        if (response.isNetworkOrTimeout) {
                            _uiState.update {
                                it.copy(
                                    status = ActivationStatus.CONNECTION_ERROR,
                                    isChecking = false,
                                    isResolvingStartupRoute = false,
                                    toastFeedback = response.displayMessage,
                                    lastFeedbackMessage = response.displayMessage
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isChecking = false,
                                    isResolvingStartupRoute = false,
                                    toastFeedback = response.displayMessage,
                                    lastFeedbackMessage = response.displayMessage
                                )
                            }
                        }
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        isResolvingStartupRoute = false
                    )
                }
            }
        }
    }

    private fun observeDeviceChanges() {
        viewModelScope.launch {
            repository.deviceCredentialsFlow.collect { credentials ->
                if (credentials != null) {
                    _uiState.update {
                        it.copy(
                            deviceId = credentials.deviceId,
                            key = credentials.key,
                            status = credentials.status,
                            lastCheckedTimestamp = credentials.lastCheckedAt
                        )
                    }
                }
            }
        }
    }

    /**
     * Acionado quando o usuário clica no botão "Verificar Ativação".
     * Executa a requisição HTTP POST para o LC Admin com o Device ID e KEY atuais.
     * Preserva integralmente o comportamento original do endpoint /device-status.
     */
    // Sessão demonstrativa: não modifica a identidade persistida.
    private var restoreReviewSession: (() -> Unit)? = null

    fun enterReviewAccess(deviceId: String, key: String) {
        val reviewId = deviceId.trim()
        val reviewKey = key.trim()

        if (reviewId.isBlank() || reviewKey.isBlank()) return
        if (_uiState.value.isChecking || restoreReviewSession != null) return

        val previousState = _uiState.value
        val previousManualLogout = userManualLoggedOut

        viewModelScope.launch {
            _uiState.update {
                it.copy(isChecking = true, toastFeedback = null)
            }

            try {
                val verification = repository.checkReviewDeviceStatusOnline(
                    reviewId, reviewKey
                )

                if (verification !is LcAdminResponse.Success ||
                    verification.activationStatus != ActivationStatus.ACTIVE
                ) {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            toastFeedback = "Credenciais de avaliação inválidas ou dispositivo inativo"
                        )
                    }
                    return@launch
                }

                val response = repository.fetchReviewDeviceListsOnline(
                    reviewId, reviewKey
                )

                if (response !is LcAdminListsResponse.Success ||
                    response.deviceStatus != ActivationStatus.ACTIVE
                ) {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            toastFeedback = "Não foi possível acessar a lista demonstrativa"
                        )
                    }
                    return@launch
                }

                val activeLists = response.lists.filter {
                    it.status == ListStatus.ACTIVE
                }

                if (activeLists.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            toastFeedback = "Nenhuma lista demonstrativa ativa"
                        )
                    }
                    return@launch
                }

                restoreReviewSession = {
                    userManualLoggedOut = previousManualLogout
                    _uiState.value = previousState.copy(
                        isChecking = false,
                        isLoadingLists = false,
                        toastFeedback = "Avaliação encerrada"
                    )
                }

                _uiState.update {
                    it.copy(
                        isChecking = false,
                        isLoadingLists = false,
                        status = ActivationStatus.ACTIVE,
                        lists = response.lists,
                        listsFeedbackMessage = response.displayMessage,
                        selectedListId = null,
                        contentCategoriesState = null,
                        isAutoSelectedList = false,
                        currentSection = AppScreenSection.MY_LISTS,
                        isResolvingStartupRoute = false
                    )
                }

                if (activeLists.size == 1) {
                    openContentCategories(activeLists.first())
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Falha no acesso demonstrativo", error)
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        toastFeedback = "Erro de conexão no acesso de avaliação"
                    )
                }
            }
        }
    }
    fun onVerifyActivationClicked() {
        if (_uiState.value.isChecking) {
            Log.d(TAG, "Clique no botão 'Verificar' ignorado: requisição já em andamento")
            return
        }

        Log.d(TAG, "Clique no botão 'Verificar' detectado! Iniciando verificação...")

        viewModelScope.launch {
            _uiState.update { it.copy(isChecking = true, toastFeedback = null) }

            val currentDeviceId = _uiState.value.deviceId
            val currentKey = _uiState.value.key

            Log.d(TAG, "Verificando status de ativacao do dispositivo")

            val response = repository.checkDeviceStatusOnline(currentDeviceId, currentKey)

            when (response) {
                is LcAdminResponse.Success -> {
                    Log.i(TAG, "Resposta de sucesso processada: status='${response.statusString}', novo status Compose='${response.activationStatus.title}'")
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            status = response.activationStatus,
                            lastCheckedTimestamp = System.currentTimeMillis(),
                            toastFeedback = response.displayMessage,
                            lastFeedbackMessage = response.displayMessage
                        )
                    }

                    // Se ativo, consulta as listas e navega automaticamente para Minhas Listas
                    if (response.activationStatus == ActivationStatus.ACTIVE) {
                        fetchDeviceLists(navigateToSectionIfActive = true)
                    }
                }
                is LcAdminResponse.Error -> {
                    Log.w(TAG, "Resposta de erro processada: code=${response.httpCode}, mensagem='${response.displayMessage}'")
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            status = if (response.isNetworkOrTimeout) ActivationStatus.CONNECTION_ERROR else it.status,
                            lastCheckedTimestamp = System.currentTimeMillis(),
                            toastFeedback = response.displayMessage,
                            lastFeedbackMessage = response.displayMessage
                        )
                    }
                }
            }
        }
    }

    /**
     * Consulta o endpoint /api/public/device-lists para carregar as listas
     * e aplica a regra de seleção automática quando houver exatamente 1 lista ativa.
     */
    fun fetchDeviceLists(navigateToSectionIfActive: Boolean = false) {
        if (_uiState.value.isLoadingLists) {
            Log.d(TAG, "Consulta de listas ignorada: carregamento já em andamento")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLists = true, listsFeedbackMessage = null) }

            val currentDeviceId = _uiState.value.deviceId
            val currentKey = _uiState.value.key

            val response = repository.fetchDeviceListsOnline(currentDeviceId, currentKey)

            when (response) {
                is LcAdminListsResponse.Success -> {
                    val activeLists = response.lists.filter { l -> l.status == ListStatus.ACTIVE }
                    Log.i(
                        TAG,
                        "Listas recebidas com sucesso. Total: ${response.lists.size}, Ativas: ${activeLists.size}, status do dispositivo: ${response.deviceStatus}"
                    )

                    val currentSec = _uiState.value.currentSection
                    val isDeviceActive = (response.deviceStatus == ActivationStatus.ACTIVE) ||
                            (_uiState.value.status == ActivationStatus.ACTIVE)

                    val shouldNavigate = isDeviceActive && !userManualLoggedOut && navigateToSectionIfActive

                    if (shouldNavigate && activeLists.isNotEmpty()) {
                        if (activeLists.size == 1) {
                            val singleActiveList = activeLists.first()
                            Log.i(TAG, "Exatamente 1 lista ativa encontrada ('${singleActiveList.title}'). Selecionando e abrindo a Home diretamente.")
                            _uiState.update { state ->
                                state.copy(
                                    isLoadingLists = false,
                                    status = ActivationStatus.ACTIVE,
                                    lists = response.lists,
                                    listsFeedbackMessage = response.displayMessage,
                                    isAutoSelectedList = true
                                )
                            }
                            openContentCategories(singleActiveList)
                            _uiState.update { it.copy(isResolvingStartupRoute = false) }
                        } else {
                            Log.i(TAG, "Múltiplas listas ativas encontradas (${activeLists.size}). Abrindo seletor de listas.")
                            _uiState.update { state ->
                                state.copy(
                                    isLoadingLists = false,
                                    status = ActivationStatus.ACTIVE,
                                    lists = response.lists,
                                    listsFeedbackMessage = response.displayMessage,
                                    isAutoSelectedList = false,
                                    currentSection = AppScreenSection.MY_LISTS,
                                    isResolvingStartupRoute = false
                                )
                            }
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                isLoadingLists = false,
                                status = response.deviceStatus,
                                lists = response.lists,
                                listsFeedbackMessage = response.displayMessage,
                                isAutoSelectedList = false,
                                isResolvingStartupRoute = false
                            )
                        }
                    }
                }
                is LcAdminListsResponse.Error -> {
                    Log.w(TAG, "Erro ao consultar listas: code=${response.httpCode}, msg='${response.displayMessage}'")
                    _uiState.update { state ->
                        state.copy(
                            isLoadingLists = false,
                            listsFeedbackMessage = response.displayMessage,
                            toastFeedback = response.displayMessage,
                            isResolvingStartupRoute = false
                        )
                    }
                }
            }
        }
    }

    /**
     * Atualização exclusiva de listas acionada a partir da tela de Configurações.
     */
    fun refreshDeviceListsFromSettings() {
        refreshDeviceListsInternal(isFromHome = false)
    }

    /**
     * Atualização global e leve da aplicação acionada a partir da Home TV/Wide.
     * Re-sincroniza o LC Admin (/device-lists), atualiza categorias sob demanda
     * e o carrossel 'Continuar assistindo'.
     */
    fun refreshAppFromHome() {
        val catState = _uiState.value.contentCategoriesState
        val isAnyCategoryLoading = catState?.isAnyLoading == true

        if (_uiState.value.isLoadingLists || _uiState.value.isLoadingHomeContinue || isAnyCategoryLoading) {
            Log.d(TAG, "[HOME_REFRESH_APP] Sincronização ignorada: atualização já em andamento")
            return
        }

        Log.i(TAG, "[HOME_REFRESH_APP] Solicitando atualização global do app a partir da Home TV...")
        refreshDeviceListsInternal(isFromHome = true)
    }

    private fun refreshDeviceListsInternal(isFromHome: Boolean) {
        if (_uiState.value.isLoadingLists) {
            Log.d(TAG, "[REFRESH_LISTS_START] Consulta ignorada: carregamento de listas já em andamento")
            return
        }

        var currentDeviceId = _uiState.value.deviceId
        var currentKey = _uiState.value.key

        Log.i(TAG, "[REFRESH_LISTS_START] Solicitando atualização de listas no LC Admin (/device-lists)...")
        val startTime = SystemClock.elapsedRealtime()

        viewModelScope.launch {
            if (currentDeviceId.isBlank() || currentKey.isBlank()) {
                val creds = repository.getOrCreateDeviceCredentials()
                currentDeviceId = creds.deviceId
                currentKey = creds.key
            }

            if (currentDeviceId.isBlank() || currentKey.isBlank()) {
                Log.w(TAG, "[REFRESH_LISTS_ERROR] Device ID ou Key ausentes")
                _uiState.update { it.copy(toastFeedback = "Erro: Device ID não configurado") }
                return@launch
            }

            _uiState.update { it.copy(isLoadingLists = true, listsFeedbackMessage = null) }

            val response = repository.fetchDeviceListsOnline(currentDeviceId, currentKey)
            val durationMs = SystemClock.elapsedRealtime() - startTime

            when (response) {
                is LcAdminListsResponse.Success -> {
                    resetVodSearchCatalog()
                    resetSeriesSearchCatalog()
                    Log.i(
                        TAG,
                        "[REFRESH_LISTS_RESPONSE] HTTP 200 - ${response.lists.size} listas recebidas em ${durationMs}ms"
                    )

                    val activeListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                    val activeList = response.lists.firstOrNull { it.id == activeListId }
                        ?: response.lists.firstOrNull { it.status == ListStatus.ACTIVE }
                        ?: response.lists.firstOrNull()

                    _uiState.update { state ->
                        val currentCatState = state.contentCategoriesState
                        val updatedCatState = if (currentCatState != null && activeList != null) {
                            currentCatState.copy(
                                listId = activeList.id,
                                listTitle = activeList.title,
                                sourceName = activeList.sourceName,
                                isLoadingLive = true,
                                isLoadingVod = true,
                                isLoadingSeries = true,
                                isLiveLoaded = false,
                                isVodLoaded = false,
                                isSeriesLoaded = false,
                                liveCategories = emptyList(),
                                vodCategories = emptyList(),
                                seriesCategories = emptyList(),
                                liveError = null,
                                vodError = null,
                                seriesError = null,
                                selectedCategoryForChannels = null,
                                liveStreamsState = null,
                                vodStreamsState = null,
                                vodDetailsState = null,
                                seriesState = null
                            )
                        } else currentCatState

                        state.copy(
                            isLoadingLists = false,
                            status = response.deviceStatus,
                            lists = response.lists,
                            selectedListId = activeList?.id ?: state.selectedListId,
                            contentCategoriesState = updatedCatState,
                            listsFeedbackMessage = response.displayMessage,
                            toastFeedback = if (isFromHome) "App e listas atualizados com sucesso" else "Listas atualizadas com sucesso"
                        )
                    }

                    if (activeList != null && _uiState.value.contentCategoriesState != null) {
                        fetchCategoriesForList(activeList, CategoryType.LIVE)
                        fetchCategoriesForList(activeList, CategoryType.VOD)
                        fetchCategoriesForList(activeList, CategoryType.SERIES)
                    }

                    refreshHomeContinueWatching()
        updateManualProtectionsCache()
                }
                is LcAdminListsResponse.Error -> {
                    Log.w(
                        TAG,
                        "[REFRESH_LISTS_ERROR] Falha ao atualizar listas em ${durationMs}ms: ${response.displayMessage}"
                    )
                    _uiState.update { state ->
                        state.copy(
                            isLoadingLists = false,
                            listsFeedbackMessage = response.displayMessage,
                            toastFeedback = if (response.displayMessage.isNotBlank()) {
                                "Erro ao atualizar: ${response.displayMessage}"
                            } else {
                                "Erro de rede ao atualizar lista"
                            }
                        )
                    }
                }
            }
        }
    }

    /**
     * Limpa com segurança o cache temporário de categorias em memória sem afetar Device ID, KEY ou ativação.
     */
    fun clearCategoriesCache() {
        Log.i(TAG, "Limpando cache temporário de categorias em memória...")
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    liveCategories = emptyList(),
                    vodCategories = emptyList(),
                    seriesCategories = emptyList(),
                    isLiveLoaded = false,
                    isVodLoaded = false,
                    isSeriesLoaded = false,
                    liveError = null,
                    vodError = null,
                    seriesError = null
                ),
                toastFeedback = "Cache temporário limpo com sucesso"
            )
        }
    }

    fun navigateToSection(section: AppScreenSection) {
        _uiState.update { it.copy(currentSection = section) }
        // Se navegou para Minhas Listas e a lista está vazia, dispara a busca
        if (section == AppScreenSection.MY_LISTS && _uiState.value.lists.isEmpty() && !_uiState.value.isLoadingLists) {
            fetchDeviceLists(navigateToSectionIfActive = false)
        }
    }

    fun selectList(listId: String) {
        val selected = _uiState.value.lists.firstOrNull { it.id == listId }
        _uiState.update {
            it.copy(
                selectedListId = listId,
                toastFeedback = selected?.let { list -> "Lista '${list.title}' selecionada" }
            )
        }
    }

    /**
     * Solicita a exclusão de uma lista abrindo a confirmação obrigatória na interface.
     */
    fun requestDeleteList(list: DeviceListModel) {
        _uiState.update { it.copy(listPendingDeletion = list) }
    }

    /**
     * Cancela a solicitação de exclusão.
     */
    fun cancelDeleteList() {
        _uiState.update { it.copy(listPendingDeletion = null) }
    }

    /**
     * Confirma a exclusão de uma lista específica enviando device_id, key e list_id
     * para o endpoint /delete-device-list.
     * Impede requisições simultâneas e atualiza as listas após a confirmação.
     */
    fun confirmDeleteList(list: DeviceListModel) {
        if (_uiState.value.deletingListId != null) {
            Log.d(TAG, "Tentativa de exclusão ignorada: outra exclusão já está em andamento")
            return
        }

        val currentDeviceId = _uiState.value.deviceId
        val currentKey = _uiState.value.key

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    deletingListId = list.id,
                    listPendingDeletion = null
                )
            }

            Log.d(TAG, "Iniciando exclusão da lista '${list.title}' (ID: ${list.id})")
            val response = repository.deleteDeviceListOnline(currentDeviceId, currentKey, list.id)

            when (response) {
                is LcAdminDeleteResponse.Success -> {
                    Log.i(TAG, "Lista excluída com sucesso no LC Admin. Atualizando listas...")
                    _uiState.update {
                        it.copy(
                            deletingListId = null,
                            toastFeedback = "Lista excluída"
                        )
                    }
                    // Consulta novamente /device-lists para atualizar a interface
                    fetchDeviceLists(navigateToSectionIfActive = false)
                }
                is LcAdminDeleteResponse.NotFound -> {
                    Log.w(TAG, "Lista não encontrada para exclusão. Atualizando listas...")
                    _uiState.update {
                        it.copy(
                            deletingListId = null,
                            toastFeedback = "Esta lista não está mais disponível"
                        )
                    }
                    fetchDeviceLists(navigateToSectionIfActive = false)
                }
                is LcAdminDeleteResponse.NotRegistered -> {
                    Log.w(TAG, "Dispositivo não registrado durante exclusão")
                    _uiState.update {
                        it.copy(
                            deletingListId = null,
                            toastFeedback = "Não foi possível validar o dispositivo"
                        )
                    }
                }
                is LcAdminDeleteResponse.Error -> {
                    Log.w(TAG, "Erro ao excluir lista: code=${response.httpCode}, msg='${response.displayMessage}'")
                    _uiState.update {
                        it.copy(
                            deletingListId = null,
                            toastFeedback = response.displayMessage
                        )
                    }
                }
            }
        }
    }

    /**
     * Testa a conexão e autenticação com o servidor Xtream para uma lista ativa.
     * Requisito 2: Apenas listas ativas podem ser testadas.
     * Requisito 10: Impede múltiplos testes simultâneos na mesma lista.
     */
    fun testListConnection(list: DeviceListModel) {
        if (list.status != ListStatus.ACTIVE) {
            val statusLabel = list.status.label
            _uiState.update {
                it.copy(toastFeedback = "Lista $statusLabel. Teste de conexão não permitido.")
            }
            return
        }

        if (_uiState.value.testingConnectionListId != null) {
            Log.d(TAG, "Teste de conexão ignorado: outro teste já está em andamento")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(testingConnectionListId = list.id) }
            Log.d(TAG, "Iniciando teste de conexão para a lista '${list.title}'")

            val result = repository.testXtreamAuthenticationOnline(list)

            _uiState.update { state ->
                val updatedResults = state.connectionTestResults + (list.id to result)
                state.copy(
                    testingConnectionListId = null,
                    connectionTestResults = updatedResults,
                    connectionTestDialogState = ConnectionTestDialogState(
                        listTitle = list.title,
                        result = result
                    ),
                    toastFeedback = when (result) {
                        is XtreamAuthResult.Success -> result.displayMessage
                        is XtreamAuthResult.InvalidCredentials -> result.displayMessage
                        is XtreamAuthResult.IncompatibleResponse -> result.displayMessage
                        is XtreamAuthResult.Unavailable -> result.displayMessage
                        is XtreamAuthResult.NotAllowed -> result.displayMessage
                    }
                )
            }
        }
    }

    /**
     * Fecha o diálogo com o resultado do teste de conexão.
     */
    fun dismissConnectionTestDialog() {
        _uiState.update { it.copy(connectionTestDialogState = null) }
    }

    fun setDeviceStatus(status: ActivationStatus) {
        _uiState.update { it.copy(status = status) }
    }

    fun openSystemInfo() {
        _uiState.update { it.copy(showSystemInfoModal = true) }
    }

    fun closeSystemInfo() {
        _uiState.update { it.copy(showSystemInfoModal = false) }
    }

    fun showToastFeedback(message: String) {
        _uiState.update { it.copy(toastFeedback = message) }
    }

    fun clearToastFeedback() {
        _uiState.update { it.copy(toastFeedback = null) }
    }

    fun onCopiedToClipboard() {
        _uiState.update {
            it.copy(toastFeedback = "Device ID e KEY copiados com sucesso!")
        }
    }

    /**
     * Encerra a sessão da lista atual mantendo os dados e credenciais locais.
     * Bloqueia o auto-open automático até que o usuário selecione uma lista explicitamente.
     */
    fun logoutCurrentList() {
        resetVodSearchCatalog()
        resetSeriesSearchCatalog()

        restoreReviewSession?.let { restore ->
            restoreReviewSession = null
            resetLiveSearchCatalog()
            restore()
            _uiState.update {
                it.copy(currentSection = AppScreenSection.ACTIVATION)
            }
            return
        }

        Log.i(TAG, "Sair da lista atual acionado pelo usuário (Logout da sessão local).")
        userManualLoggedOut = true
        _uiState.update { state ->
            state.copy(
                contentCategoriesState = null,
                selectedListId = null,
                isAutoSelectedList = false,
                homeContinueItems = emptyList(),
                isLoadingHomeContinue = false,
                homeRecentItems = emptyList(),
                isLoadingHomeRecent = false,
                currentSection = AppScreenSection.MY_LISTS,
                toastFeedback = "Sessão da lista encerrada"
            )
        }
    }

    /**
     * Abre a tela de exploração de categorias para uma lista ativa autenticada.
     * Requisito 2: Apenas listas ativas com dispositivo ativo podem consultar categorias.
     * Requisitos 11 e 12: Descarta dados de qualquer lista anterior, garantindo isolamento total.
     */
    /**
     * Consulta todos os canais somente quando a busca realmente precisa.
     * Uma unica consulta por lista permanece em memoria durante a sessao.
     */

    private val _seriesSearchCatalog =
        MutableStateFlow<Pair<String, List<SeriesItem>>?>(null)

    val seriesSearchCatalog = _seriesSearchCatalog.asStateFlow()

    private val _isLoadingSeriesSearchCatalog = MutableStateFlow(false)

    val isLoadingSeriesSearchCatalog = _isLoadingSeriesSearchCatalog.asStateFlow()

    private var seriesSearchCatalogJob: Job? = null
    private var seriesSearchCatalogListId: String? = null
    private var seriesSearchCatalogGeneration = 0L

    fun ensureSeriesSearchCatalog(query: String) {
        if (query.trim().length < 2) return

        val state = _uiState.value
        if (state.status != ActivationStatus.ACTIVE) return

        val listId = state.contentCategoriesState?.listId ?: return

        val list = state.lists.firstOrNull {
            it.id == listId && it.status == ListStatus.ACTIVE
        } ?: return

        if (_seriesSearchCatalog.value?.first == listId) return

        if (seriesSearchCatalogListId == listId &&
            seriesSearchCatalogJob?.isActive == true
        ) return

        resetSeriesSearchCatalog()

        val generation = seriesSearchCatalogGeneration

        seriesSearchCatalogListId = listId
        _isLoadingSeriesSearchCatalog.value = true

        seriesSearchCatalogJob = viewModelScope.launch {
            try {
                val result = repository.fetchAllSeriesForSearchOnline(list)

                if (_uiState.value.contentCategoriesState?.listId != listId ||
                    seriesSearchCatalogGeneration != generation
                ) return@launch

                when (result) {
                    is SeriesLoadResult.Success -> {
                        _seriesSearchCatalog.value = listId to result.series
                    }

                    is SeriesLoadResult.Empty -> {
                        _seriesSearchCatalog.value = listId to emptyList()
                    }

                    else -> {
                        Log.w(TAG, "Falha ao carregar catalogo geral de Series")
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                Log.e(TAG, "Erro ao consultar catalogo geral de Series")
            } finally {
                if (seriesSearchCatalogGeneration == generation) {
                    _isLoadingSeriesSearchCatalog.value = false
                }
            }
        }
    }

    private fun resetSeriesSearchCatalog() {
        seriesSearchCatalogGeneration++
        seriesSearchCatalogJob?.cancel()
        seriesSearchCatalogJob = null
        seriesSearchCatalogListId = null
        _seriesSearchCatalog.value = null
        _isLoadingSeriesSearchCatalog.value = false
    }


    private val _vodSearchCatalog =
        MutableStateFlow<Pair<String, List<VodMovie>>?>(null)

    val vodSearchCatalog = _vodSearchCatalog.asStateFlow()

    private val _isLoadingVodSearchCatalog = MutableStateFlow(false)

    val isLoadingVodSearchCatalog = _isLoadingVodSearchCatalog.asStateFlow()

    private var vodSearchCatalogJob: Job? = null
    private var vodSearchCatalogListId: String? = null
    private var vodSearchCatalogGeneration = 0L

    fun ensureVodSearchCatalog(query: String) {
        if (query.trim().length < 2) return

        val state = _uiState.value
        if (state.status != ActivationStatus.ACTIVE) return

        val listId = state.contentCategoriesState?.listId ?: return

        val list = state.lists.firstOrNull {
            it.id == listId && it.status == ListStatus.ACTIVE
        } ?: return

        if (_vodSearchCatalog.value?.first == listId) return

        if (vodSearchCatalogListId == listId &&
            vodSearchCatalogJob?.isActive == true
        ) return

        resetVodSearchCatalog()

        val generation = vodSearchCatalogGeneration

        vodSearchCatalogListId = listId
        _isLoadingVodSearchCatalog.value = true

        vodSearchCatalogJob = viewModelScope.launch {
            try {
                val result = repository.fetchAllVodStreamsForSearchOnline(list)

                if (_uiState.value.contentCategoriesState?.listId != listId ||
                    vodSearchCatalogGeneration != generation
                ) return@launch

                when (result) {
                    is VodStreamsLoadResult.Success -> {
                        _vodSearchCatalog.value = listId to result.movies
                    }

                    is VodStreamsLoadResult.Empty -> {
                        _vodSearchCatalog.value = listId to emptyList()
                    }

                    else -> {
                        Log.w(TAG, "Falha ao carregar catalogo geral de Filmes")
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                Log.e(TAG, "Erro ao consultar catalogo geral de Filmes")
            } finally {
                if (vodSearchCatalogGeneration == generation) {
                    _isLoadingVodSearchCatalog.value = false
                }
            }
        }
    }

    private fun resetVodSearchCatalog() {
        vodSearchCatalogGeneration++
        vodSearchCatalogJob?.cancel()
        vodSearchCatalogJob = null
        vodSearchCatalogListId = null
        _vodSearchCatalog.value = null
        _isLoadingVodSearchCatalog.value = false
    }


    fun ensureLiveSearchCatalog(query: String) {
        if (query.trim().length < 2) return

        val state = _uiState.value
        if (state.status != ActivationStatus.ACTIVE) return

        val listId = state.contentCategoriesState?.listId ?: return
        val list = state.lists.firstOrNull {
            it.id == listId && it.status == ListStatus.ACTIVE
        } ?: return

        if (_liveSearchCatalog.value?.first == listId) return
        if (liveSearchCatalogListId == listId &&
            liveSearchCatalogJob?.isActive == true) return

        liveSearchCatalogJob?.cancel()
        liveSearchCatalogListId = listId
        _liveSearchCatalog.value = null
        _isLoadingLiveSearchCatalog.value = true

        liveSearchCatalogJob = viewModelScope.launch {
            try {
                val result = repository.fetchAllLiveStreamsForSearchOnline(list)

                if (_uiState.value.contentCategoriesState?.listId != listId ||
                    liveSearchCatalogListId != listId) return@launch

                when (result) {
                    is LiveStreamsLoadResult.Success -> {
                        _liveSearchCatalog.value = listId to result.channels
                    }
                    is LiveStreamsLoadResult.Empty -> {
                        _liveSearchCatalog.value = listId to emptyList()
                    }
                    else -> {
                        Log.w(TAG, "Falha ao carregar catalogo geral de TV")
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Erro ao consultar catalogo geral de TV", error)
            } finally {
                if (liveSearchCatalogListId == listId) {
                    _isLoadingLiveSearchCatalog.value = false
                }
            }
        }
    }

    private fun resetLiveSearchCatalog() {
        liveSearchCatalogJob?.cancel()
        liveSearchCatalogJob = null
        liveSearchCatalogListId = null
        _liveSearchCatalog.value = null
        _isLoadingLiveSearchCatalog.value = false
    }
    fun openContentCategories(list: DeviceListModel) {
        userManualLoggedOut = false
        if (list.status != ListStatus.ACTIVE) {
            val label = list.status.label
            _uiState.update {
                it.copy(toastFeedback = "Lista $label. Consulta de categorias não permitida.")
            }
            return
        }

        if (_uiState.value.status != ActivationStatus.ACTIVE) {
            _uiState.update {
                it.copy(toastFeedback = "Dispositivo precisa estar ativo no LC Admin para consultar conteúdo.")
            }
            return
        }

        resetLiveSearchCatalog()
        resetVodSearchCatalog()
        resetSeriesSearchCatalog()
        Log.d(TAG, "Abrindo catálogo de categorias para a lista '${list.title}' (ID: ${list.id})")

        val wasOnMyLists = _uiState.value.currentSection == AppScreenSection.MY_LISTS

        // Reseta o estado para garantir que dados de outras listas não apareçam
        // CARREGAMENTO SOB DEMANDA: Inicializa sem disparar rajada paralela de rede
        _uiState.update {
            it.copy(
                selectedListId = list.id,
                isAutoSelectedList = if (wasOnMyLists) false else it.isAutoSelectedList,
                currentSection = AppScreenSection.CONTENT_CATEGORIES,
                homeContinueItems = emptyList(),
                isLoadingHomeContinue = false,
                homeRecentItems = emptyList(),
                isLoadingHomeRecent = false,
                contentCategoriesState = ListContentCategoriesState(
                    listId = list.id,
                    listTitle = list.title,
                    sourceName = list.sourceName,
                    isLoadingLive = false,
                    isLoadingVod = false,
                    isLoadingSeries = false,
                    isLiveLoaded = false,
                    isVodLoaded = false,
                    isSeriesLoaded = false,
                    selectedTab = CategoryType.LIVE
                )
            )
        }
        refreshHomeContinueWatching()
        updateManualProtectionsCache()
    }

    /**
     * Garante o carregamento sob demanda para o tipo especificado (LIVE, VOD ou SERIES).
     * Evita requisições duplicadas e utiliza os dados em cache quando já carregados sem erro.
     */
    fun ensureCategoriesLoaded(type: CategoryType) {
        if (type == CategoryType.LIVE) {
            homeRecentJob?.cancel()
            homeRecentJob = null
            _uiState.update { it.copy(isLoadingHomeRecent = false) }
        }

        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        val isLoaded = when (type) {
            CategoryType.LIVE -> catState.isLiveLoaded
            CategoryType.VOD -> catState.isVodLoaded
            CategoryType.SERIES -> catState.isSeriesLoaded
        }
        val isLoading = catState.isLoadingForType(type)
        val error = catState.getErrorForType(type)
        val categories = catState.getCategoriesForType(type)

        if (isLoading || (isLoaded && error == null && categories.isNotEmpty())) {
            Log.d(TAG, "Categorias para ${type.displayName} já em cache. Nenhuma requisição realizada.")
            return
        }

        Log.i(TAG, "Iniciando consulta sob demanda para ${type.displayName}...")

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val updated = when (type) {
                CategoryType.LIVE -> current.copy(isLoadingLive = true, liveError = null)
                CategoryType.VOD -> current.copy(isLoadingVod = true, vodError = null)
                CategoryType.SERIES -> current.copy(isLoadingSeries = true, seriesError = null)
            }
            state.copy(contentCategoriesState = updated)
        }

        fetchCategoriesForList(currentList, type)
    }

    /**
     * Consulta as categorias reais do tipo especificado no servidor Xtream.
     */
    private fun fetchCategoriesForList(list: DeviceListModel, type: CategoryType) {
        viewModelScope.launch {
            val result = repository.fetchCategoriesOnline(list, type)

            // Garante que o resultado só seja aplicado se a lista ainda for a atualmente visualizada
            _uiState.update { state ->
                val currentCatState = state.contentCategoriesState
                if (currentCatState == null || currentCatState.listId != list.id) {
                    return@update state
                }

                val feedbackMessage = when (result) {
                    is CategoryLoadResult.Empty -> when (type) {
                        CategoryType.LIVE -> "Nenhuma categoria de TV ao vivo encontrada"
                        CategoryType.VOD -> "Nenhuma categoria de filmes encontrada"
                        CategoryType.SERIES -> "Nenhuma categoria de séries encontrada"
                    }
                    is CategoryLoadResult.ParseError -> result.displayMessage
                    is CategoryLoadResult.NetworkError -> result.displayMessage
                    is CategoryLoadResult.AuthError -> result.displayMessage
                    is CategoryLoadResult.Error -> result.displayMessage
                    is CategoryLoadResult.Success -> null
                }

                val updatedState = when (result) {
                    is CategoryLoadResult.Success -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                liveCategories = result.categories,
                                isLiveLoaded = true,
                                isLoadingLive = false,
                                liveError = null
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                vodCategories = result.categories,
                                isVodLoaded = true,
                                isLoadingVod = false,
                                vodError = null
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                seriesCategories = result.categories,
                                isSeriesLoaded = true,
                                isLoadingSeries = false,
                                seriesError = null
                            )
                        }
                    }
                    is CategoryLoadResult.Empty -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                liveCategories = emptyList(),
                                isLiveLoaded = true,
                                isLoadingLive = false,
                                liveError = null
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                vodCategories = emptyList(),
                                isVodLoaded = true,
                                isLoadingVod = false,
                                vodError = null
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                seriesCategories = emptyList(),
                                isSeriesLoaded = true,
                                isLoadingSeries = false,
                                seriesError = null
                            )
                        }
                    }
                    is CategoryLoadResult.ParseError -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                isLiveLoaded = false,
                                isLoadingLive = false,
                                liveError = result.displayMessage
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                isVodLoaded = false,
                                isLoadingVod = false,
                                vodError = result.displayMessage
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                isSeriesLoaded = false,
                                isLoadingSeries = false,
                                seriesError = result.displayMessage
                            )
                        }
                    }
                    is CategoryLoadResult.NetworkError -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                isLiveLoaded = false,
                                isLoadingLive = false,
                                liveError = result.displayMessage
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                isVodLoaded = false,
                                isLoadingVod = false,
                                vodError = result.displayMessage
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                isSeriesLoaded = false,
                                isLoadingSeries = false,
                                seriesError = result.displayMessage
                            )
                        }
                    }
                    is CategoryLoadResult.AuthError -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                isLiveLoaded = false,
                                isLoadingLive = false,
                                liveError = result.displayMessage
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                isVodLoaded = false,
                                isLoadingVod = false,
                                vodError = result.displayMessage
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                isSeriesLoaded = false,
                                isLoadingSeries = false,
                                seriesError = result.displayMessage
                            )
                        }
                    }
                    is CategoryLoadResult.Error -> {
                        when (type) {
                            CategoryType.LIVE -> currentCatState.copy(
                                isLiveLoaded = false,
                                isLoadingLive = false,
                                liveError = result.displayMessage
                            )
                            CategoryType.VOD -> currentCatState.copy(
                                isVodLoaded = false,
                                isLoadingVod = false,
                                vodError = result.displayMessage
                            )
                            CategoryType.SERIES -> currentCatState.copy(
                                isSeriesLoaded = false,
                                isLoadingSeries = false,
                                seriesError = result.displayMessage
                            )
                        }
                    }
                }

                state.copy(
                    contentCategoriesState = updatedState,
                    toastFeedback = feedbackMessage ?: state.toastFeedback
                )
            }
        }
    }

    /**
     * Alterna a aba ativa de categorias (Live TV, Filmes ou Séries).
     */
    fun selectCategoryTab(type: CategoryType) {
        _uiState.update { state ->
            val catState = state.contentCategoriesState ?: return@update state
            state.copy(contentCategoriesState = catState.copy(selectedTab = type))
        }
    }

    /**
     * Recarrega as categorias de um tipo específico caso tenha falhado ou a pedido do usuário.
     */
    fun refreshCategoryType(type: CategoryType) {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        if (catState.isLoadingForType(type)) return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val updated = when (type) {
                CategoryType.LIVE -> current.copy(isLoadingLive = true, liveError = null)
                CategoryType.VOD -> current.copy(isLoadingVod = true, vodError = null)
                CategoryType.SERIES -> current.copy(isLoadingSeries = true, seriesError = null)
            }
            state.copy(contentCategoriesState = updated)
        }

        fetchCategoriesForList(currentList, type)
    }

    /**
     * Recarrega todas as três estruturas de categorias da lista atual.
     */
    fun refreshAllCategoriesForCurrentList() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    isLoadingLive = true,
                    isLoadingVod = true,
                    isLoadingSeries = true,
                    liveError = null,
                    vodError = null,
                    seriesError = null
                )
            )
        }

        fetchCategoriesForList(currentList, CategoryType.LIVE)
        fetchCategoriesForList(currentList, CategoryType.VOD)
        fetchCategoriesForList(currentList, CategoryType.SERIES)
    }

    /**
     * Ação de clique / seleção de uma categoria pelo usuário (via controle remoto ou toque).
     * Diagnostica e direciona a abertura de canais para TV ao vivo.
     */
    fun openCategory(category: XtreamCategory) {
        Log.i(
            TAG,
            "Callback de clique da categoria acionado: nome='${category.categoryName}', category_id='${category.categoryId}', tipo=${category.type.displayName}"
        )

        when (category.type) {
            CategoryType.LIVE -> {
                openLiveCategoryChannels(category)
            }
            CategoryType.VOD -> {
                openVodCategoryMovies(category)
            }
            CategoryType.SERIES -> {
                openSeriesCategory(category)
            }
        }
    }

    /**
     * Abre a visualização dos canais pertencentes à categoria de TV ao vivo selecionada.
     */
    fun openLiveCategoryChannels(category: XtreamCategory) {
        val catState = _uiState.value.contentCategoriesState
        if (catState == null) {
            Log.w(TAG, "Tentativa de abrir canais sem estado de categorias ativo")
            return
        }

        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId }
        if (currentList == null) {
            Log.w(TAG, "Lista atual '${catState.listId}' não encontrada para carregar canais")
            return
        }

        Log.i(
            TAG,
            "Iniciando abertura de canais para a categoria: '${category.categoryName}' (ID: ${category.categoryId}) da lista '${currentList.title}'"
        )

        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            viewModelScope.launch {
                val favoriteIds = repository.getFavoriteIds(currentList.id, "LIVE")
                if (favoriteIds.isEmpty()) {
                    _uiState.update { state ->
                        val current = state.contentCategoriesState ?: return@update state
                        state.copy(
                            contentCategoriesState = current.copy(
                                selectedCategoryForChannels = category,
                                liveStreamsState = LiveStreamsState(
                                    categoryId = category.categoryId,
                                    categoryName = category.categoryName,
                                    channels = emptyList(),
                                    isLoading = false,
                                    errorMessage = "Nenhum canal favoritado nesta lista"
                                )
                            )
                        )
                    }
                    return@launch
                }

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            liveStreamsState = LiveStreamsState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                channels = emptyList(),
                                isLoading = true,
                                errorMessage = null
                            )
                        )
                    )
                }

                val allResult = repository.fetchLiveStreamsForCategoryOnline(
                    currentList,
                    XtreamCategory(categoryId = "", categoryName = "Todas", type = CategoryType.LIVE)
                )

                val favoriteChannels = if (allResult is LiveStreamsLoadResult.Success) {
                    allResult.channels.filter { it.streamId in favoriteIds }
                } else emptyList()

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            liveStreamsState = LiveStreamsState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                channels = favoriteChannels,
                                isLoading = false,
                                errorMessage = if (favoriteChannels.isEmpty()) "Nenhum canal favoritado nesta lista" else null
                            )
                        )
                    )
                }
            }
            return
        }

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = category,
                    liveStreamsState = LiveStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        channels = emptyList(),
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchLiveStreamsForCategory(currentList, category)
    }

    /**
     * Consulta os canais da categoria no servidor Xtream.
     */
    private fun fetchLiveStreamsForCategory(list: DeviceListModel, category: XtreamCategory) {
        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            openLiveCategoryChannels(category)
            return
        }
        viewModelScope.launch {
            Log.d(
                TAG,
                "Executando requisição get_live_streams para category_id='${category.categoryId}'..."
            )

            val result = repository.fetchLiveStreamsForCategoryOnline(list, category)

            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                if (current.selectedCategoryForChannels?.categoryId != category.categoryId) {
                    Log.d(TAG, "Resultado de canais descartado: categoria ativa mudou")
                    return@update state
                }

                val updatedStreamsState = when (result) {
                    is LiveStreamsLoadResult.Success -> {
                        Log.i(
                            TAG,
                            "Canais carregados com sucesso: ${result.channels.size} canais. Estratégia utilizada: ${result.filterStrategyUsed}"
                        )
                        LiveStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            channels = result.channels,
                            isLoading = false,
                            errorMessage = null,
                            strategyUsed = result.filterStrategyUsed
                        )
                    }
                    is LiveStreamsLoadResult.Empty -> {
                        Log.i(
                            TAG,
                            "Nenhum canal encontrado na categoria '${category.categoryName}' (ID: ${category.categoryId}). Estratégia: ${result.filterStrategyUsed}"
                        )
                        LiveStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            channels = emptyList(),
                            isLoading = false,
                            errorMessage = result.displayMessage,
                            strategyUsed = result.filterStrategyUsed
                        )
                    }
                    is LiveStreamsLoadResult.NetworkError -> {
                        Log.w(
                            TAG,
                            "Erro de rede ao carregar canais da categoria '${category.categoryName}': ${result.displayMessage}"
                        )
                        LiveStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            channels = emptyList(),
                            isLoading = false,
                            errorMessage = result.displayMessage
                        )
                    }
                    is LiveStreamsLoadResult.AuthError -> {
                        Log.w(
                            TAG,
                            "Erro de autenticação ao carregar canais da categoria '${category.categoryName}': ${result.displayMessage}"
                        )
                        LiveStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            channels = emptyList(),
                            isLoading = false,
                            errorMessage = result.displayMessage
                        )
                    }
                    is LiveStreamsLoadResult.Error -> {
                        Log.w(
                            TAG,
                            "Erro geral ao carregar canais da categoria '${category.categoryName}': ${result.displayMessage}"
                        )
                        LiveStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            channels = emptyList(),
                            isLoading = false,
                            errorMessage = result.displayMessage
                        )
                    }
                }

                state.copy(
                    contentCategoriesState = current.copy(
                        liveStreamsState = updatedStreamsState
                    )
                )
            }
        }
    }

    /**
     * Tenta novamente carregar os canais da categoria atualmente aberta.
     */
    fun retryLiveStreamsForCurrentCategory() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val category = catState.selectedCategoryForChannels ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        Log.i(TAG, "Tentando novamente carregar canais da categoria '${category.categoryName}'")

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val streams = current.liveStreamsState ?: LiveStreamsState(category.categoryId, category.categoryName)
            state.copy(
                contentCategoriesState = current.copy(
                    liveStreamsState = streams.copy(
                        channels = emptyList(),
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchLiveStreamsForCategory(currentList, category)
    }

    /**
     * Fecha a visualização de canais e retorna à lista de categorias da TV ao vivo.
     */
    fun closeLiveCategoryChannels() {
        Log.i(TAG, "Fechando visualização de canais e retornando para as categorias de TV ao vivo")
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = null,
                    liveStreamsState = null
                )
            )
        }
    }

    /**
     * Abre a visualização dos filmes pertencentes à categoria de VOD selecionada.
     */
    fun openVodCategoryMovies(category: XtreamCategory) {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        Log.i(
            TAG,
            "Iniciando abertura de filmes para a categoria VOD: '${category.categoryName}' (ID: ${category.categoryId}) da lista '${currentList.title}'"
        )

        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            viewModelScope.launch {
                val favoriteIds = repository.getFavoriteIds(currentList.id, "VOD")
                if (favoriteIds.isEmpty()) {
                    _uiState.update { state ->
                        val current = state.contentCategoriesState ?: return@update state
                        state.copy(
                            contentCategoriesState = current.copy(
                                selectedCategoryForChannels = category,
                                vodStreamsState = VodStreamsState(
                                    categoryId = category.categoryId,
                                    categoryName = category.categoryName,
                                    movies = emptyList(),
                                    isLoading = false,
                                    errorMessage = "Nenhum filme favoritado nesta lista"
                                )
                            )
                        )
                    }
                    return@launch
                }

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            vodStreamsState = VodStreamsState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                movies = emptyList(),
                                isLoading = true,
                                errorMessage = null
                            )
                        )
                    )
                }

                val allResult = repository.fetchVodStreamsForCategoryOnline(
                    currentList,
                    XtreamCategory(categoryId = "", categoryName = "Todos", type = CategoryType.VOD)
                )

                val favoriteMovies = if (allResult is VodStreamsLoadResult.Success) {
                    allResult.movies.filter { it.streamId in favoriteIds }
                } else emptyList()

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            vodStreamsState = VodStreamsState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                movies = favoriteMovies,
                                isLoading = false,
                                errorMessage = if (favoriteMovies.isEmpty()) "Nenhum filme favoritado nesta lista" else null
                            )
                        )
                    )
                }
            }
            return
        }

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = category,
                    vodStreamsState = VodStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        movies = emptyList(),
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchVodStreamsForCategory(currentList, category)
    }

    private fun fetchVodStreamsForCategory(list: DeviceListModel, category: XtreamCategory) {
        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            openVodCategoryMovies(category)
            return
        }
        viewModelScope.launch {
            Log.d(
                TAG,
                "Executando requisição get_vod_streams para category_id='${category.categoryId}'..."
            )

            val result = repository.fetchVodStreamsForCategoryOnline(list, category)

            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                if (current.selectedCategoryForChannels?.categoryId != category.categoryId) {
                    Log.d(TAG, "Resultado de filmes descartado: categoria ativa mudou")
                    return@update state
                }

                val updatedVodState = when (result) {
                    is VodStreamsLoadResult.Success -> {
                        Log.i(
                            TAG,
                            "Filmes VOD carregados com sucesso: ${result.movies.size} títulos. Estratégia: ${result.filterStrategyUsed}"
                        )
                        VodStreamsState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            movies = result.movies,
                            isLoading = false,
                            strategyUsed = result.filterStrategyUsed
                        )
                    }
                    is VodStreamsLoadResult.Empty -> VodStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        movies = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage,
                        strategyUsed = result.filterStrategyUsed
                    )
                    is VodStreamsLoadResult.Error -> VodStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        movies = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                    is VodStreamsLoadResult.NetworkError -> VodStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        movies = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                    is VodStreamsLoadResult.AuthError -> VodStreamsState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        movies = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                }

                state.copy(
                    contentCategoriesState = current.copy(vodStreamsState = updatedVodState)
                )
            }
        }
    }

    /**
     * Tenta novamente carregar os filmes da categoria VOD aberta.
     */
    fun retryVodStreamsForCurrentCategory() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val category = catState.selectedCategoryForChannels ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val vods = current.vodStreamsState ?: VodStreamsState(category.categoryId, category.categoryName)
            state.copy(
                contentCategoriesState = current.copy(
                    vodStreamsState = vods.copy(isLoading = true, errorMessage = null)
                )
            )
        }

        fetchVodStreamsForCategory(currentList, category)
    }

    /**
     * Fecha a visualização de filmes VOD e retorna à lista de categorias de filmes.
     */
    fun closeVodCategoryMovies() {
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = null,
                    vodStreamsState = null,
                    vodDetailsState = null
                )
            )
        }
    }

    /**
     * Abre a tela de detalhes de um filme VOD e dispara o carregamento dos dados completos (get_vod_info).
     */
    fun openVodDetails(movie: VodMovie) {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        Log.i(
            TAG,
            "Solicitando detalhes do filme VOD: '${movie.name}' (stream_id=${movie.streamId})"
        )

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    vodDetailsState = VodDetailsState(
                        movie = movie,
                        details = null,
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchVodDetails(currentList, movie)
    }

    /**
     * Requisita via API Xtream (get_vod_info) os detalhes completos do filme VOD.
     */
    private fun fetchVodDetails(
        list: DeviceListModel,
        movie: VodMovie
    ) {
        viewModelScope.launch {
            val result = repository.fetchVodDetailsOnline(
                list = list,
                vodId = movie.streamId
            )

            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                val currentDetailsState = current.vodDetailsState ?: return@update state

                if (currentDetailsState.movie.streamId != movie.streamId) {
                    Log.d(TAG, "Resultado de detalhes VOD descartado: filme ativo mudou")
                    return@update state
                }

                val updatedDetailsState = when (result) {
                    is VodDetailsLoadResult.Success -> {
                        Log.i(TAG, "Detalhes VOD carregados com sucesso para '${movie.name}'")
                        val resolvedExtension = result.details.containerExtension
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }

                        currentDetailsState.copy(
                            movie = currentDetailsState.movie.copy(
                                containerExtension = resolvedExtension ?: currentDetailsState.movie.containerExtension
                            ),
                            details = result.details,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                    is VodDetailsLoadResult.Error -> {
                        Log.w(TAG, "Erro ao carregar detalhes VOD de '${movie.name}': ${result.displayMessage}")
                        currentDetailsState.copy(
                            isLoading = false,
                            errorMessage = result.displayMessage
                        )
                    }
                }

                state.copy(
                    contentCategoriesState = current.copy(
                        vodDetailsState = updatedDetailsState
                    )
                )
            }
        }
    }

    /**
     * Tenta novamente carregar os detalhes do filme VOD ativo.
     */
    fun retryVodDetails() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val detailsState = catState.vodDetailsState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val curDetails = current.vodDetailsState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    vodDetailsState = curDetails.copy(
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchVodDetails(currentList, detailsState.movie)
    }

    /**
     * Fecha os detalhes do filme VOD sem limpar o estado da lista/categoria de filmes já carregados.
     */
    fun closeVodDetails() {
        Log.i(TAG, "Fechando detalhes do filme VOD")
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    vodDetailsState = null
                )
            )
        }
    }

    /**
     * Retorna o conjunto de IDs de filmes VOD considerados concluídos (assistidos >= 92%) para a lista ativa.
     */
    suspend fun getCompletedMovieIdsForList(): Set<String> {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return emptySet()
        val vodSeriesId = "VOD_${listId}"
        val progressList = repository.getSeriesProgress(vodSeriesId)
        val prefix = "${listId}_VOD_"
        return progressList.filter { it.completed }.map { it.episodeId.removePrefix(prefix) }.toSet()
    }

    /**
     * Retorna o progresso de reprodução salvo no Room DB para um filme VOD específico.
     */
    suspend fun getMovieProgress(movie: VodMovie): SeriesProgressEntity? {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId
        val movieKey = "${listId}_VOD_${movie.streamId}"
        return repository.getEpisodeProgress(movieKey)
    }

    /**
     * Inicia a reprodução real de um filme VOD selecionado pelo usuário,
     * buscando a posição salva caso exista progresso anterior.
     */
    fun playVodMovie(movie: VodMovie, returnToHomeOnClose: Boolean = false) {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId
        val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

        if (currentList == null) {
            Log.e(TAG, "Não foi possível iniciar o filme ${movie.name}: lista ativa não encontrada")
            _uiState.update { it.copy(toastFeedback = "Erro: lista ativa não encontrada") }
            return
        }

        viewModelScope.launch {
            if (isMovieProtected(movie)) {
                Log.w(TAG, "Tentativa de reproduzir filme protegido recusada: '${movie.name}'")
                _uiState.update { it.copy(toastFeedback = "Filme protegido pelo Controle dos Pais") }
                return@launch
            }

            val movieKey = "${listId}_VOD_${movie.streamId}"
            val progress = repository.getEpisodeProgress(movieKey)

            val startPositionMs = if (progress != null && !progress.completed && progress.positionMs > 0 && progress.positionMs < 0.92 * progress.durationMs) {
                progress.positionMs
            } else {
                0L
            }

            val movieUrl = XtreamStreamUrlBuilder.buildVodMovieUrl(
                rawDns = currentList.dns,
                username = currentList.username,
                password = currentList.password,
                streamId = movie.streamId,
                containerExtension = movie.containerExtension
            )

            Log.i(
                TAG,
                "Iniciando reprodução do filme VOD: '${movie.name}' (stream_id=${movie.streamId}, startPos=${startPositionMs}ms, returnToHome=$returnToHomeOnClose)"
            )

            val channelModel = LiveStreamChannel(
                streamId = movie.streamId,
                name = movie.name,
                streamIcon = movie.streamIcon,
                categoryId = movie.categoryId,
                streamType = "movie"
            )

            _uiState.update { state ->
                state.copy(
                    currentSection = AppScreenSection.LIVE_PLAYER,
                    livePlayerState = LivePlayerState(
                        channel = channelModel,
                        listId = currentList.id,
                        listTitle = currentList.title,
                        playbackUrl = movieUrl,
                        isPlaying = false,
                        isBuffering = true,
                        errorMessage = null,
                        showControls = true,
                        epgState = null,
                        startPositionMs = startPositionMs,
                        contentTitle = movie.name,
                        contentImage = movie.streamIcon,
                        returnToHomeOnClose = returnToHomeOnClose
                    )
                )
            }
        }
    }

    /**
     * Abre a visualização das séries pertencentes à categoria de Séries selecionada.
     */
    fun openSeriesCategory(category: XtreamCategory) {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        Log.i(
            TAG,
            "Iniciando abertura de séries para a categoria: '${category.categoryName}' (ID: ${category.categoryId}) da lista '${currentList.title}'"
        )

        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            viewModelScope.launch {
                val favoriteIds = repository.getFavoriteIds(currentList.id, "SERIES")
                if (favoriteIds.isEmpty()) {
                    _uiState.update { state ->
                        val current = state.contentCategoriesState ?: return@update state
                        state.copy(
                            contentCategoriesState = current.copy(
                                selectedCategoryForChannels = category,
                                seriesState = SeriesState(
                                    categoryId = category.categoryId,
                                    categoryName = category.categoryName,
                                    seriesList = emptyList(),
                                    isLoading = false,
                                    errorMessage = "Nenhuma série favoritada nesta lista"
                                )
                            )
                        )
                    }
                    return@launch
                }

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            seriesState = SeriesState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                seriesList = emptyList(),
                                isLoading = true,
                                errorMessage = null
                            )
                        )
                    )
                }

                val allResult = repository.fetchSeriesForCategoryOnline(
                    currentList,
                    XtreamCategory(categoryId = "", categoryName = "Todas", type = CategoryType.SERIES)
                )

                val favoriteSeries = if (allResult is SeriesLoadResult.Success) {
                    allResult.series.filter { it.seriesId in favoriteIds }
                } else emptyList()

                _uiState.update { state ->
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            selectedCategoryForChannels = category,
                            seriesState = SeriesState(
                                categoryId = category.categoryId,
                                categoryName = category.categoryName,
                                seriesList = favoriteSeries,
                                isLoading = false,
                                errorMessage = if (favoriteSeries.isEmpty()) "Nenhuma série favoritada nesta lista" else null
                            )
                        )
                    )
                }
            }
            return
        }

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = category,
                    seriesState = SeriesState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        seriesList = emptyList(),
                        isLoading = true,
                        errorMessage = null
                    )
                )
            )
        }

        fetchSeriesForCategory(currentList, category)
    }

    private fun fetchSeriesForCategory(list: DeviceListModel, category: XtreamCategory) {
        if (category.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            openSeriesCategory(category)
            return
        }
        viewModelScope.launch {
            Log.d(
                TAG,
                "Executando requisição get_series para category_id='${category.categoryId}'..."
            )

            val result = repository.fetchSeriesForCategoryOnline(list, category)

            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                if (current.selectedCategoryForChannels?.categoryId != category.categoryId) {
                    Log.d(TAG, "Resultado de séries descartado: categoria ativa mudou")
                    return@update state
                }

                val updatedSeriesState = when (result) {
                    is SeriesLoadResult.Success -> {
                        Log.i(
                            TAG,
                            "Séries carregadas com sucesso: ${result.series.size} títulos. Estratégia: ${result.filterStrategyUsed}"
                        )
                        SeriesState(
                            categoryId = category.categoryId,
                            categoryName = category.categoryName,
                            seriesList = result.series,
                            isLoading = false,
                            strategyUsed = result.filterStrategyUsed
                        )
                    }
                    is SeriesLoadResult.Empty -> SeriesState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        seriesList = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage,
                        strategyUsed = result.filterStrategyUsed
                    )
                    is SeriesLoadResult.Error -> SeriesState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        seriesList = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                    is SeriesLoadResult.NetworkError -> SeriesState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        seriesList = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                    is SeriesLoadResult.AuthError -> SeriesState(
                        categoryId = category.categoryId,
                        categoryName = category.categoryName,
                        seriesList = emptyList(),
                        isLoading = false,
                        errorMessage = result.displayMessage
                    )
                }

                state.copy(
                    contentCategoriesState = current.copy(seriesState = updatedSeriesState)
                )
            }
        }
    }

    /**
     * Tenta novamente carregar as séries da categoria aberta.
     */
    fun retrySeriesForCurrentCategory() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val category = catState.selectedCategoryForChannels ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val seriesSt = current.seriesState ?: SeriesState(category.categoryId, category.categoryName)
            state.copy(
                contentCategoriesState = current.copy(
                    seriesState = seriesSt.copy(isLoading = true, errorMessage = null)
                )
            )
        }

        fetchSeriesForCategory(currentList, category)
    }

    /**
     * Abre a tela de detalhes de uma série (temporadas e episódios) e carrega o histórico de progresso.
     */
    fun openSeriesDetails(series: SeriesItem) {
        val catState = _uiState.value.contentCategoriesState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        Log.i(
            TAG,
            "Solicitando detalhes da série: '${series.name}' (series_id=${series.seriesId})"
        )

        viewModelScope.launch {
            val progressList = repository.getSeriesProgress(currentList.id, series.seriesId)
            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                state.copy(
                    contentCategoriesState = current.copy(
                        seriesDetailsState = SeriesDetailsState(
                            seriesItem = series,
                            details = null,
                            selectedSeasonNum = null,
                            isLoading = true,
                            errorMessage = null,
                            savedProgressList = progressList
                        )
                    )
                )
            }
            fetchSeriesDetails(currentList, series)
        }
    }

    private fun fetchSeriesDetails(list: DeviceListModel, series: SeriesItem) {
        viewModelScope.launch {
            val result = repository.fetchSeriesDetailsOnline(list, series.seriesId)
            val progressList = repository.getSeriesProgress(list.id, series.seriesId)

            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                val currentDetailsState = current.seriesDetailsState ?: return@update state

                if (currentDetailsState.seriesItem.seriesId != series.seriesId) {
                    Log.d(TAG, "Resultado de detalhes de série descartado: série ativa mudou")
                    return@update state
                }

                val updatedDetailsState = when (result) {
                    is SeriesDetailsLoadResult.Success -> {
                        val details = result.details
                        val defaultSeason = details.seasons.firstOrNull()?.seasonNumber ?: 1
                        currentDetailsState.copy(
                            details = details,
                            selectedSeasonNum = defaultSeason,
                            isLoading = false,
                            errorMessage = null,
                            savedProgressList = progressList
                        )
                    }
                    is SeriesDetailsLoadResult.Error -> {
                        currentDetailsState.copy(
                            isLoading = false,
                            errorMessage = result.displayMessage,
                            savedProgressList = progressList
                        )
                    }
                }

                state.copy(
                    contentCategoriesState = current.copy(seriesDetailsState = updatedDetailsState)
                )
            }
        }
    }

    /**
     * Seleciona uma temporada específica para exibir seus episódios.
     */
    fun selectSeasonForSeries(seasonNum: Int) {
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val detailsState = current.seriesDetailsState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    seriesDetailsState = detailsState.copy(selectedSeasonNum = seasonNum)
                )
            )
        }
    }

    /**
     * Tenta novamente carregar os detalhes da série.
     */
    fun retrySeriesDetails() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val detailsState = catState.seriesDetailsState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == catState.listId } ?: return

        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            val curDet = current.seriesDetailsState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    seriesDetailsState = curDet.copy(isLoading = true, errorMessage = null)
                )
            )
        }

        fetchSeriesDetails(currentList, detailsState.seriesItem)
    }

    /**
     * Fecha a visualização de detalhes da série e retorna à grade de séries da categoria.
     */
    fun closeSeriesDetails() {
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(seriesDetailsState = null)
            )
        }
    }

    /**
     * Fecha a visualização de séries e retorna às categorias de séries.
     */
    fun closeSeriesCategory() {
        _uiState.update { state ->
            val current = state.contentCategoriesState ?: return@update state
            state.copy(
                contentCategoriesState = current.copy(
                    selectedCategoryForChannels = null,
                    seriesState = null,
                    seriesDetailsState = null
                )
            )
        }
    }

    /**
     * Inicia a reprodução real de um episódio de série selecionado pelo usuário.
     */
    fun playSeriesEpisode(
        episode: EpisodeItem,
        startPositionMs: Long = 0L,
        returnToHomeOnClose: Boolean = false
    ) {
        val catState = _uiState.value.contentCategoriesState
        val details = catState?.seriesDetailsState?.details
        val seriesItem = catState?.seriesDetailsState?.seriesItem
        val listId = catState?.listId ?: _uiState.value.selectedListId
        val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

        if (currentList == null) {
            Log.e(TAG, "Não foi possível iniciar o episódio: lista ativa não encontrada")
            _uiState.update { it.copy(toastFeedback = "Erro: lista ativa não encontrada") }
            return
        }

        val episodeUrl = XtreamStreamUrlBuilder.buildSeriesEpisodeUrl(
            rawDns = currentList.dns,
            username = currentList.username,
            password = currentList.password,
            episodeId = episode.id,
            containerExtension = episode.containerExtension
        )

        val seriesTitle = details?.title ?: seriesItem?.name ?: "Série"
        val formattedTitle = "$seriesTitle - S${episode.seasonNum}E${episode.episodeNum}: ${episode.title}"
        val sId = details?.seriesId ?: seriesItem?.seriesId ?: ""

        Log.i(
            TAG,
            "Iniciando reprodução de episódio de série: '$formattedTitle' (series_id=$sId, episode_id=${episode.id}, season=${episode.seasonNum}, ep=${episode.episodeNum}, start_pos=${startPositionMs}ms, returnToHome=$returnToHomeOnClose)"
        )

        val channelModel = LiveStreamChannel(
            streamId = episode.id,
            name = formattedTitle,
            streamIcon = episode.image ?: details?.cover ?: seriesItem?.cover,
            categoryId = catState?.selectedCategoryForChannels?.categoryId ?: "",
            streamType = "series"
        )

        val effectiveSeriesItem = seriesItem ?: SeriesItem(
            seriesId = sId,
            name = seriesTitle,
            cover = details?.cover ?: episode.image,
            categoryId = catState?.selectedCategoryForChannels?.categoryId ?: ""
        )

        viewModelScope.launch {
            if (isSeriesProtected(effectiveSeriesItem)) {
                Log.w(TAG, "Tentativa de reproduzir episódio de série protegida recusada: '${effectiveSeriesItem.name}'")
                _uiState.update { it.copy(toastFeedback = "Série protegida pelo Controle dos Pais") }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    currentSection = AppScreenSection.LIVE_PLAYER,
                    livePlayerState = LivePlayerState(
                        channel = channelModel,
                        listId = currentList.id,
                        listTitle = currentList.title,
                        playbackUrl = episodeUrl,
                        isPlaying = false,
                        isBuffering = true,
                        errorMessage = null,
                        showControls = true,
                        epgState = null,
                        startPositionMs = startPositionMs,
                        seriesId = sId,
                        seasonNum = episode.seasonNum,
                        episodeNum = episode.episodeNum,
                        episodeId = episode.id,
                        contentTitle = seriesTitle,
                        contentImage = details?.cover ?: seriesItem?.cover,
                        returnToHomeOnClose = returnToHomeOnClose
                    )
                )
            }
        }
    }

    fun playNextSeriesEpisodeAutomatically() {
        val app = getApplication<Application>()

        if (!AppSettingsManager.isAutoNextEpisodeEnabled(app)) {
            Log.d(TAG, "Próximo episódio automático está desativado")
            return
        }

        val playerState = _uiState.value.livePlayerState ?: return
        val seriesId = playerState.seriesId ?: return
        val seasonNum = playerState.seasonNum ?: return
        val episodeNum = playerState.episodeNum ?: return

        val catState = _uiState.value.contentCategoriesState
        val details = catState?.seriesDetailsState?.details ?: return

        if (details.seriesId != seriesId) {
            Log.w(TAG, "Não foi possível avançar: detalhes da série ativa não correspondem ao player")
            return
        }

        val seriesItem = catState.seriesDetailsState?.seriesItem
        if (seriesItem != null) {
            viewModelScope.launch {
                if (isSeriesProtected(seriesItem)) {
                    Log.w(TAG, "Avanço automático cancelado: série '${seriesItem.name}' é protegida pelo Controle dos Pais")
                    _uiState.update { it.copy(toastFeedback = "Próximo episódio bloqueado pelo Controle dos Pais") }
                    return@launch
                }

                val nextEpisode = getNextEpisode(
                    details = details,
                    currentSeasonNum = seasonNum,
                    currentEpisodeNum = episodeNum
                )

                if (nextEpisode != null) {
                    val returnHome = playerState.returnToHomeOnClose
                    Log.i(
                        TAG,
                        "Avançando automaticamente: S${nextEpisode.seasonNum}E${nextEpisode.episodeNum} (returnToHome=$returnHome)"
                    )
                    playSeriesEpisode(nextEpisode, startPositionMs = 0L, returnToHomeOnClose = returnHome)
                } else {
                    Log.i(TAG, "Não há próximo episódio disponível")
                }
            }
        }
    }

    /**
     * Ação do botão principal da série ("Iniciar série" / "Continuar" / "Assistir novamente").
     */
    fun openPrimarySeriesButton() {
        val catState = _uiState.value.contentCategoriesState ?: return
        val detailsState = catState.seriesDetailsState ?: return
        val listId = catState.listId

        when (val btnState = detailsState.primaryButtonState) {
            is SeriesButtonState.StartSeries -> {
                playSeriesEpisode(btnState.firstEpisode, startPositionMs = 0L)
            }
            is SeriesButtonState.ContinueSeries -> {
                playSeriesEpisode(btnState.targetEpisode, startPositionMs = btnState.startPositionMs)
            }
            is SeriesButtonState.RestartSeries -> {
                viewModelScope.launch {
                    repository.clearSeriesProgress(listId, detailsState.seriesItem.seriesId)
                    refreshSeriesDetailsProgress(listId, detailsState.seriesItem.seriesId)
                    playSeriesEpisode(btnState.firstEpisode, startPositionMs = 0L)
                }
            }
            is SeriesButtonState.NoEpisodesAvailable -> {
                _uiState.update { it.copy(toastFeedback = "Nenhum episódio disponível para esta série") }
            }
        }
    }

    /**
     * Salva o progresso local de reprodução de um episódio de série ou filme VOD no Room DB.
     */
    fun savePlayerEpisodeProgress(
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false
    ) {
        val playerState = _uiState.value.livePlayerState ?: return
        val listId = playerState.listId

        if (durationMs <= 0) return

        val completed = forceCompleted || (positionMs >= 0.92 * durationMs)
        val finalPos = if (completed) durationMs else positionMs

        val seriesId = playerState.seriesId
        val episodeId = playerState.episodeId

        if (seriesId != null && episodeId != null) {
            val seasonNum = playerState.seasonNum ?: 1
            val episodeNum = playerState.episodeNum ?: 1
            val progressKey = "${listId}_SERIES_EP_${episodeId}"
            val contentTitle = playerState.contentTitle
            val contentImage = playerState.contentImage

            viewModelScope.launch {
                repository.saveEpisodeProgress(
                    progressKey = progressKey,
                    listId = listId,
                    contentType = "SERIES",
                    contentId = seriesId,
                    contentTitle = contentTitle,
                    contentImage = contentImage,
                    seriesId = seriesId,
                    episodeId = episodeId,
                    seasonNum = seasonNum,
                    episodeNum = episodeNum,
                    positionMs = finalPos,
                    durationMs = durationMs,
                    completed = completed
                )
                refreshSeriesDetailsProgress(listId, seriesId)
                refreshHomeContinueWatching()

            }
        } else if (playerState.channel.streamType == "movie") {
            val movieId = playerState.channel.streamId
            val movieKey = "${listId}_VOD_${movieId}"
            val vodSeriesId = "VOD_${listId}"
            val contentTitle = playerState.contentTitle ?: playerState.channel.name
            val contentImage = playerState.contentImage ?: playerState.channel.streamIcon

            viewModelScope.launch {
                repository.saveEpisodeProgress(
                    progressKey = movieKey,
                    listId = listId,
                    contentType = "VOD",
                    contentId = movieId,
                    contentTitle = contentTitle,
                    contentImage = contentImage,
                    seriesId = vodSeriesId,
                    episodeId = movieKey,
                    seasonNum = 0,
                    episodeNum = 0,
                    positionMs = finalPos,
                    durationMs = durationMs,
                    completed = completed
                )
                refreshHomeContinueWatching()
        updateManualProtectionsCache()
            }
        }
    }

    /**
     * Atualiza o estado compartilhado 'homeContinueItems' com os conteúdos em andamento
     * para a lista ativa atual.
     */
    fun refreshHomeContinueWatching() {
        val listId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId

        if (listId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    homeContinueItems = emptyList(),
                    isLoadingHomeContinue = false
                )
            }
            return
        }

        _uiState.update { it.copy(isLoadingHomeContinue = true) }

        viewModelScope.launch {
            try {
                val rawList = repository.getRecentInProgressForList(listId, limit = 50)

                val validItems = rawList.mapNotNull { item ->
                    val cType = item.contentType?.trim()?.uppercase()
                    if (cType != "VOD" && cType != "SERIES") return@mapNotNull null

                    val cId = item.contentId?.trim()
                    if (cId.isNullOrBlank()) return@mapNotNull null

                    val rawTitle = item.contentTitle?.trim()
                    if (rawTitle.isNullOrBlank() || rawTitle.equals("null", ignoreCase = true)) return@mapNotNull null

                    if (item.positionMs <= 0 || item.durationMs <= 0 || item.completed) return@mapNotNull null

                    val progressFraction = (item.positionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)

                    val rawImage = item.contentImage?.trim()
                    val imageUrl = if (rawImage.isNullOrBlank() || rawImage.equals("null", ignoreCase = true)) null else rawImage

                    val isSeries = cType == "SERIES"

                    HomeContinueItem(
                        progressKey = item.progressKey,
                        contentType = cType,
                        contentId = cId,
                        title = rawTitle,
                        imageUrl = imageUrl,
                        episodeId = item.episodeId,
                        seriesId = item.seriesId,
                        seasonNum = if (isSeries) item.seasonNum else null,
                        episodeNum = if (isSeries) item.episodeNum else null,
                        positionMs = item.positionMs,
                        durationMs = item.durationMs,
                        progressFraction = progressFraction
                    )
                }

                val vodItems = validItems.filter { it.contentType == "VOD" }.take(12)
                val seriesItems = validItems.filter { it.contentType == "SERIES" }.take(12)
                val combinedItems = vodItems + seriesItems

                _uiState.update { state ->
                    val currentActiveListId = state.contentCategoriesState?.listId ?: state.selectedListId
                    if (currentActiveListId == listId) {
                        state.copy(
                            homeContinueItems = combinedItems,
                            isLoadingHomeContinue = false
                        )
                    } else {
                        Log.d(TAG, "Resultado de 'Continuar assistindo' descartado: lista ativa mudou ($listId != $currentActiveListId)")
                        state
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao carregar itens de 'Continuar assistindo' da Home para listId=$listId", e)
                _uiState.update { state ->
                    val currentActiveListId = state.contentCategoriesState?.listId ?: state.selectedListId
                    if (currentActiveListId == listId) {
                        state.copy(isLoadingHomeContinue = false)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun normalizeRecentTimestamp(raw: String?): Long? {
        val value = raw?.trim()?.toLongOrNull() ?: return null
        if (value <= 0L) return null

        return if (value > 10_000_000_000L) {
            value / 1000L
        } else {
            value
        }
    }

    /**
     * Carrega e combina os conteúdos VOD e Séries recentes do servidor.
     */
    fun refreshHomeRecent() {
        val listId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
        val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

        if (currentList == null) {
            _uiState.update {
                it.copy(
                    homeRecentItems = emptyList(),
                    isLoadingHomeRecent = false
                )
            }
            return
        }

        homeRecentJob?.cancel()

        _uiState.update {
            it.copy(isLoadingHomeRecent = true)
        }

        homeRecentJob = viewModelScope.launch {
            try {
                val syntheticVodCategory = XtreamCategory(
                    categoryId = "",
                    categoryName = "Todos",
                    type = CategoryType.VOD
                )
                val syntheticSeriesCategory = XtreamCategory(
                    categoryId = "",
                    categoryName = "Todos",
                    type = CategoryType.SERIES
                )

                val vodResult = repository.fetchVodStreamsForCategoryOnline(currentList, syntheticVodCategory)
                val seriesResult = repository.fetchSeriesForCategoryOnline(currentList, syntheticSeriesCategory)

                val vodMovies = (vodResult as? VodStreamsLoadResult.Success)?.movies ?: emptyList()
                val seriesList = (seriesResult as? SeriesLoadResult.Success)?.series ?: emptyList()

                val vodItems = vodMovies.mapNotNull { movie ->
                    val ts = normalizeRecentTimestamp(movie.added) ?: return@mapNotNull null
                    val name = movie.name.trim()
                    if (name.isBlank() || name.equals("null", ignoreCase = true)) return@mapNotNull null

                    val rawImg = movie.streamIcon?.trim()
                    val imageUrl = if (rawImg.isNullOrBlank() || rawImg.equals("null", ignoreCase = true)) null else rawImg

                    HomeRecentItem(
                        contentType = "VOD",
                        contentId = movie.streamId,
                        title = name,
                        imageUrl = imageUrl,
                        recentTimestamp = ts,
                        categoryId = movie.categoryId
                    )
                }

                val seriesItems = seriesList.mapNotNull { series ->
                    val ts = normalizeRecentTimestamp(series.lastModified ?: series.added) ?: return@mapNotNull null
                    val name = series.name.trim()
                    if (name.isBlank() || name.equals("null", ignoreCase = true)) return@mapNotNull null

                    val rawImg = series.cover?.trim()
                    val imageUrl = if (rawImg.isNullOrBlank() || rawImg.equals("null", ignoreCase = true)) null else rawImg

                    HomeRecentItem(
                        contentType = "SERIES",
                        contentId = series.seriesId,
                        title = name,
                        imageUrl = imageUrl,
                        recentTimestamp = ts,
                        categoryId = series.categoryId
                    )
                }

                val combined = (vodItems + seriesItems)
                    .sortedByDescending { it.recentTimestamp }
                    .take(20)

                // Proteção contra troca de lista
                val activeListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (activeListId != currentList.id) {
                    Log.d(TAG, "Resultado de 'Recentes' descartado: lista ativa mudou (${currentList.id} != $activeListId)")
                    return@launch
                }

                _uiState.update { state ->
                    val stateListId = state.contentCategoriesState?.listId ?: state.selectedListId
                    if (stateListId == currentList.id) {
                        state.copy(
                            homeRecentItems = combined,
                            isLoadingHomeRecent = false
                        )
                    } else {
                        state
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao carregar itens de 'Recentes' da Home para listId=${currentList.id}", e)
                _uiState.update { state ->
                    val stateListId = state.contentCategoriesState?.listId ?: state.selectedListId
                    if (stateListId == currentList.id) {
                        state.copy(isLoadingHomeRecent = false)
                    } else {
                        state
                    }
                }
            }
        }
    }

    /**
     * Abre a tela de detalhes correspondente para um item selecionado na seção 'Recentes' da Home.
     */
    fun openHomeRecentItem(item: HomeRecentItem) {
        val cType = item.contentType.uppercase().trim()
        Log.i(TAG, "Abrindo detalhes a partir de Recentes da Home: tipo=$cType, title='${item.title}', contentId=${item.contentId}")

        when (cType) {
            "VOD" -> {
                val movieModel = VodMovie(
                    streamId = item.contentId,
                    name = item.title,
                    streamIcon = item.imageUrl,
                    containerExtension = null,
                    categoryId = item.categoryId
                )
                openVodDetails(movieModel)
            }
            "SERIES" -> {
                val seriesModel = SeriesItem(
                    seriesId = item.contentId,
                    name = item.title,
                    cover = item.imageUrl,
                    categoryId = item.categoryId
                )
                openSeriesDetails(seriesModel)
            }
            else -> {
                Log.w(TAG, "Tipo de conteúdo de Recentes não reconhecido: '${item.contentType}'")
            }
        }
    }

    private fun refreshSeriesDetailsProgress(listId: String, seriesId: String) {
        viewModelScope.launch {
            val progressList = repository.getSeriesProgress(listId, seriesId)
            _uiState.update { state ->
                val current = state.contentCategoriesState ?: return@update state
                val detState = current.seriesDetailsState ?: return@update state
                if (detState.seriesItem.seriesId != seriesId) return@update state
                state.copy(
                    contentCategoriesState = current.copy(
                        seriesDetailsState = detState.copy(savedProgressList = progressList)
                    )
                )
            }
        }
    }

    /**
     * Solicitado quando um canal de TV ao vivo recebe foco na navegação D-pad
     * ou é selecionado para reprodução.
     * Busca o EPG curto (get_short_epg, limit=2) para o stream_id especificado.
     *
     * Estratégia:
     * - Cache em memória por stream_id (TTL 5 minutos).
     * - Cancelamento de requisições pendentes se o foco mudar rapidamente.
     * - Debounce de 200ms para evitar rajadas HTTP na rolagem rápida.
     * - Execução 100% assíncrona que nunca bloqueia navegação nem reprodução.
     */
    fun onChannelFocused(streamId: String) {
        if (streamId.isBlank()) return
        if (currentlyFocusedStreamId == streamId && _uiState.value.channelEpgStates[streamId]?.isLoading == true) {
            return
        }

        currentlyFocusedStreamId = streamId
        epgFetchJob?.cancel()

        // 1. Verifica cache em memória
        val cached = epgCache[streamId]
        val now = System.currentTimeMillis()
        if (cached != null && (now - cached.first) < 5 * 60 * 1000L) {
            val cachedState = cached.second
            _uiState.update { state ->
                val updatedMap = state.channelEpgStates + (streamId to cachedState)
                if (state.livePlayerState?.channel?.streamId == streamId) {
                    state.copy(
                        channelEpgStates = updatedMap,
                        livePlayerState = state.livePlayerState.copy(epgState = cachedState)
                    )
                } else {
                    state.copy(channelEpgStates = updatedMap)
                }
            }
            return
        }

        // 2. Define estado inicial de carregamento caso não esteja no cache
        _uiState.update { state ->
            val loadingState = ShortEpgState(streamId = streamId, isLoading = true)
            state.copy(channelEpgStates = state.channelEpgStates + (streamId to loadingState))
        }

        epgFetchJob = viewModelScope.launch {
            // Delay de debounce para evitar rajadas de requisições durante navegação rápida pelo D-pad
            delay(200)

            if (!isActive || currentlyFocusedStreamId != streamId) return@launch

            val catState = _uiState.value.contentCategoriesState
            val listId = catState?.listId ?: _uiState.value.selectedListId ?: _uiState.value.livePlayerState?.listId
            val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

            if (currentList == null || currentList.dns.isBlank()) {
                val noListState = ShortEpgState(streamId = streamId, isLoading = false, hasError = true, errorMessage = "Lista não encontrada")
                _uiState.update { state ->
                    state.copy(channelEpgStates = state.channelEpgStates + (streamId to noListState))
                }
                return@launch
            }

            val epgResult = xtreamEpgClient.fetchShortEpg(
                dns = currentList.dns,
                username = currentList.username,
                password = currentList.password,
                streamId = streamId
            )

            if (!isActive || currentlyFocusedStreamId != streamId) return@launch

            val finalEpgState = when (epgResult) {
                is ShortEpgFetchResult.Success -> ShortEpgState(
                    streamId = streamId,
                    currentProgram = epgResult.currentProgram,
                    nextProgram = epgResult.nextProgram,
                    isLoading = false
                )
                is ShortEpgFetchResult.Error -> ShortEpgState(
                    streamId = streamId,
                    isLoading = false,
                    hasError = true,
                    errorMessage = epgResult.message
                )
            }

            // Armazena no cache
            epgCache[streamId] = Pair(System.currentTimeMillis(), finalEpgState)

            // Atualiza UI
            _uiState.update { state ->
                val updatedMap = state.channelEpgStates + (streamId to finalEpgState)
                if (state.livePlayerState?.channel?.streamId == streamId) {
                    state.copy(
                        channelEpgStates = updatedMap,
                        livePlayerState = state.livePlayerState.copy(epgState = finalEpgState)
                    )
                } else {
                    state.copy(channelEpgStates = updatedMap)
                }
            }
        }
    }

    /**
     * Inicia a reprodução real de um canal de TV ao vivo.
     * Constrói a URL do stream a partir das credenciais da lista atualmente selecionada.
     */
    fun playLiveChannel(channel: LiveStreamChannel) {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId
        val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

        if (currentList == null) {
            Log.e(TAG, "Não foi possível iniciar o canal ${channel.name}: lista ativa não encontrada")
            _uiState.update { it.copy(toastFeedback = "Erro: lista ativa não encontrada") }
            return
        }

        viewModelScope.launch {
            if (isChannelProtected(channel)) {
                Log.w(TAG, "Tentativa de reproduzir canal protegido recusada: '${channel.name}'")
                _uiState.update { it.copy(toastFeedback = "Canal protegido pelo Controle dos Pais") }
                return@launch
            }

            val liveExt = com.example.data.local.AppSettingsManager.getLiveStreamExtension(getApplication())
            val liveFormat = com.example.data.local.AppSettingsManager.getLiveStreamFormat(getApplication())

            // Construção dinâmica da URL de reprodução Xtream respeitando a preferência do usuário
            val streamUrl = XtreamStreamUrlBuilder.buildLiveStreamUrl(
                rawDns = currentList.dns,
                username = currentList.username,
                password = currentList.password,
                streamId = channel.streamId,
                containerExtension = liveExt
            )

            Log.i(TAG, "LIVE_STREAM_FORMAT=$liveFormat (stream_id=${channel.streamId}, ext=.$liveExt) - '${channel.name}' da lista '${currentList.title}'")

            val currentEpg = _uiState.value.channelEpgStates[channel.streamId]

            _uiState.update { state ->
                state.copy(
                    currentSection = AppScreenSection.LIVE_PLAYER,
                    livePlayerState = LivePlayerState(
                        channel = channel,
                        listId = currentList.id,
                        listTitle = currentList.title,
                        playbackUrl = streamUrl,
                        isPlaying = false,
                        isBuffering = true,
                        errorMessage = null,
                        showControls = true,
                        epgState = currentEpg
                    )
                )
            }

            // Caso o EPG do canal ainda não tenha sido consultado, dispara busca assíncrona
            if (currentEpg == null || currentEpg.isLoading) {
                onChannelFocused(channel.streamId)
            }
        }
    }

    /**
     * Troca para o canal ou filme anterior na lista da categoria atualmente aberta.
     * Suporta navegação cíclica (do primeiro item volta para o último).
     */
    fun playPreviousChannel() {
        val currentChannel = _uiState.value.livePlayerState?.channel ?: return
        val catState = _uiState.value.contentCategoriesState

        if (currentChannel.streamType == "movie") {
            val vodList = catState?.vodStreamsState?.movies ?: emptyList()
            if (vodList.isEmpty()) return
            val currentIndex = vodList.indexOfFirst { it.streamId == currentChannel.streamId }
            val targetIndex = if (currentIndex > 0) currentIndex - 1 else vodList.lastIndex
            val targetMovie = vodList[targetIndex]
            playVodMovie(targetMovie)
            return
        }

        val channelsList = (catState?.liveStreamsState?.channels ?: emptyList())
            .filterNot { isChannelProtected(it) }
        if (channelsList.isEmpty()) {
            Log.w(TAG, "Troca de canal ignorada: lista de canais vazia na categoria")
            return
        }

        val currentIndex = channelsList.indexOfFirst { it.streamId == currentChannel.streamId }
        val targetIndex = if (currentIndex > 0) {
            currentIndex - 1
        } else {
            channelsList.lastIndex
        }

        val targetChannel = channelsList[targetIndex]
        Log.i(
            TAG,
            "Troca de canal (Anterior): de '${currentChannel.name}' [pos $currentIndex] para '${targetChannel.name}' [pos $targetIndex]"
        )
        playLiveChannel(targetChannel)
    }

    /**
     * Troca para o próximo canal ou filme na lista da categoria atualmente aberta.
     * Suporta navegação cíclica (do último item avança para o primeiro).
     */
    fun playNextChannel() {
        val currentChannel = _uiState.value.livePlayerState?.channel ?: return
        val catState = _uiState.value.contentCategoriesState

        if (currentChannel.streamType == "movie") {
            val vodList = catState?.vodStreamsState?.movies ?: emptyList()
            if (vodList.isEmpty()) return
            val currentIndex = vodList.indexOfFirst { it.streamId == currentChannel.streamId }
            val targetIndex = if (currentIndex >= 0 && currentIndex < vodList.lastIndex) currentIndex + 1 else 0
            val targetMovie = vodList[targetIndex]
            playVodMovie(targetMovie)
            return
        }

        val channelsList = (catState?.liveStreamsState?.channels ?: emptyList())
            .filterNot { isChannelProtected(it) }
        if (channelsList.isEmpty()) {
            Log.w(TAG, "Troca de canal ignorada: lista de canais vazia na categoria")
            return
        }

        val currentIndex = channelsList.indexOfFirst { it.streamId == currentChannel.streamId }
        val targetIndex = if (currentIndex >= 0 && currentIndex < channelsList.lastIndex) {
            currentIndex + 1
        } else {
            0
        }

        val targetChannel = channelsList[targetIndex]
        Log.i(
            TAG,
            "Troca de canal (Próximo): de '${currentChannel.name}' [pos $currentIndex] para '${targetChannel.name}' [pos $targetIndex]"
        )
        playLiveChannel(targetChannel)
    }

    /**
     * Tenta reproduzir com URL alternativa em caso de falha de codec/container (ex: .ts ou stream direto).
     */
    fun retryPlaybackWithAlternativeFormat(fallbackExtension: String = "ts") {
        val playerState = _uiState.value.livePlayerState ?: return
        val currentList = _uiState.value.lists.firstOrNull { it.id == playerState.listId } ?: return

        val fallbackUrl = XtreamStreamUrlBuilder.buildLiveStreamUrl(
            rawDns = currentList.dns,
            username = currentList.username,
            password = currentList.password,
            streamId = playerState.channel.streamId,
            containerExtension = fallbackExtension
        )

        Log.i(TAG, "Tentando formato alternativo ($fallbackExtension) para o canal '${playerState.channel.name}'")

        _uiState.update { state ->
            val cur = state.livePlayerState ?: return@update state
            state.copy(
                livePlayerState = cur.copy(
                    playbackUrl = fallbackUrl,
                    isBuffering = true,
                    errorMessage = null
                )
            )
        }
    }

    /**
     * Atualiza o estado interno do player durante a reprodução.
     */
    fun updatePlayerState(
        isPlaying: Boolean,
        isBuffering: Boolean,
        errorMessage: String? = null
    ) {
        _uiState.update { state ->
            val cur = state.livePlayerState ?: return@update state
            state.copy(
                livePlayerState = cur.copy(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    errorMessage = errorMessage
                )
            )
        }
    }

    /**
     * Verifica se um conteúdo específico (LIVE, VOD ou SERIES) está favoritado na lista ativa.
     */
    suspend fun isContentFavorite(contentType: String, contentId: String): Boolean {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return false
        return repository.isFavorite(listId, contentType, contentId)
    }

    /**
     * Alterna o estado de favorito do conteúdo e exibe feedback imediato em toast.
     */
    suspend fun toggleFavorite(contentType: String, contentId: String): Boolean {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return false
        val result = repository.toggleFavorite(listId, contentType, contentId)
        val msg = if (result) "Adicionado aos favoritos" else "Removido dos favoritos"
        _uiState.update { it.copy(toastFeedback = msg) }

        val activeCat = catState?.selectedCategoryForChannels
        if (activeCat != null && activeCat.categoryId == com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID) {
            val currentList = _uiState.value.lists.firstOrNull { it.id == listId }
            if (currentList != null) {
                when (contentType) {
                    "LIVE" -> {
                        val favoriteIds = repository.getFavoriteIds(currentList.id, "LIVE")
                        val currentChannels = catState.liveStreamsState?.channels ?: emptyList()
                        val updated = currentChannels.filter { it.streamId in favoriteIds }
                        _uiState.update { state ->
                            val cur = state.contentCategoriesState ?: return@update state
                            state.copy(
                                contentCategoriesState = cur.copy(
                                    liveStreamsState = cur.liveStreamsState?.copy(
                                        channels = updated,
                                        errorMessage = if (updated.isEmpty()) "Nenhum canal favoritado nesta lista" else null
                                    )
                                )
                            )
                        }
                    }
                    "VOD" -> {
                        val favoriteIds = repository.getFavoriteIds(currentList.id, "VOD")
                        val currentMovies = catState.vodStreamsState?.movies ?: emptyList()
                        val updated = currentMovies.filter { it.streamId in favoriteIds }
                        _uiState.update { state ->
                            val cur = state.contentCategoriesState ?: return@update state
                            state.copy(
                                contentCategoriesState = cur.copy(
                                    vodStreamsState = cur.vodStreamsState?.copy(
                                        movies = updated,
                                        errorMessage = if (updated.isEmpty()) "Nenhum filme favoritado nesta lista" else null
                                    )
                                )
                            )
                        }
                    }
                    "SERIES" -> {
                        val favoriteIds = repository.getFavoriteIds(currentList.id, "SERIES")
                        val currentSeries = catState.seriesState?.seriesList ?: emptyList()
                        val updated = currentSeries.filter { it.seriesId in favoriteIds }
                        _uiState.update { state ->
                            val cur = state.contentCategoriesState ?: return@update state
                            state.copy(
                                contentCategoriesState = cur.copy(
                                    seriesState = cur.seriesState?.copy(
                                        seriesList = updated,
                                        errorMessage = if (updated.isEmpty()) "Nenhuma série favoritada nesta lista" else null
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }

        return result
    }

    /**
     * Retorna o conjunto de IDs de conteúdos favoritados para a lista e tipo selecionados.
     */
    suspend fun getFavoriteIds(contentType: String): Set<String> {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return emptySet()
        return repository.getFavoriteIds(listId, contentType)
    }

    /**
     * Verifica se uma categoria ou canal necessita de liberação por PIN do Controle dos Pais.
     */
    suspend fun isContentProtected(
        protectionType: String,
        contentType: String,
        targetId: String,
        name: String? = null
    ): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false
        if (contentType == "LIVE" && protectionType == "CHANNEL") {
            val state = _uiState.value
            val categories = state.contentCategoriesState
            val activeListId = categories?.listId
                ?: state.selectedListId
                ?: return true

            val channel = categories?.liveStreamsState?.channels
                ?.firstOrNull { it.streamId == targetId }
                ?: _liveSearchCatalog.value
                    ?.takeIf { it.first == activeListId }
                    ?.second
                    ?.firstOrNull { it.streamId == targetId }
                ?: return true

            return isChannelProtected(channel)
        }
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return false
        val key = "${listId}_${protectionType}_${contentType}_${targetId}"

        // Se já foi desbloqueado na sessão atual do app, libera o acesso
        if (_sessionUnlockedTargets.value.contains(key)) return false

        // 1. Checa detecção automática por palavras-chave de conteúdo adulto
        if (com.example.util.ParentalControlManager.isAdultContentName(name)) return true

        // 2. Checa se o item possui proteção manual salva no Room DB
        if (repository.isContentProtected(listId, protectionType, contentType, targetId)) return true

        // 3. Se for um canal/mídia individual, checa se a categoria pai é protegida
        if (protectionType == "CHANNEL") {
            val parentCategoryId = when (contentType) {
                "LIVE" -> catState?.liveStreamsState?.channels?.firstOrNull { it.streamId == targetId }?.categoryId
                "VOD" -> catState?.vodStreamsState?.movies?.firstOrNull { it.streamId == targetId }?.categoryId
                "SERIES" -> catState?.seriesCategories?.firstOrNull { cat -> catState.seriesState?.seriesList?.any { it.seriesId == targetId && it.categoryId == cat.categoryId } == true }?.categoryId
                else -> null
            }

            if (!parentCategoryId.isNullOrBlank()) {
                val catKey = "${listId}_CATEGORY_${contentType}_${parentCategoryId}"
                if (!_sessionUnlockedTargets.value.contains(catKey)) {
                    val parentCatName = when (contentType) {
                        "LIVE" -> catState?.liveCategories?.firstOrNull { it.categoryId == parentCategoryId }?.categoryName
                        "VOD" -> catState?.vodCategories?.firstOrNull { it.categoryId == parentCategoryId }?.categoryName
                        "SERIES" -> catState?.seriesCategories?.firstOrNull { it.categoryId == parentCategoryId }?.categoryName
                        else -> null
                    }
                    if (com.example.util.ParentalControlManager.isAdultContentName(parentCatName)) return true
                    if (repository.isContentProtected(listId, "CATEGORY", contentType, parentCategoryId)) return true
                }
            }
        }

        if (protectionType == "CATEGORY" && contentType == "SERIES") {
            val isTargetCategory = catState?.seriesCategories?.any { it.categoryId == targetId } == true
            if (!isTargetCategory) {
                val seriesObj = catState?.seriesState?.seriesList?.firstOrNull { it.seriesId == targetId }
                val parentCategoryId = seriesObj?.categoryId
                if (!parentCategoryId.isNullOrBlank()) {
                    val catKey = "${listId}_CATEGORY_SERIES_${parentCategoryId}"
                    if (!_sessionUnlockedTargets.value.contains(catKey)) {
                        val parentCatName = catState?.seriesCategories?.firstOrNull { it.categoryId == parentCategoryId }?.categoryName
                        if (com.example.util.ParentalControlManager.isAdultContentName(parentCatName)) return true
                        if (repository.isContentProtected(listId, "CATEGORY", "SERIES", parentCategoryId)) return true
                    }
                }
            }
        }

        return false
    }

    suspend fun isMovieProtected(movie: VodMovie): Boolean {
        return isContentProtected("CHANNEL", "VOD", movie.streamId, movie.name)
    }

    suspend fun isSeriesProtected(series: SeriesItem): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return false

        val seriesKey = "${listId}_CHANNEL_SERIES_${series.seriesId}"
        val altSeriesKey = "${listId}_CATEGORY_SERIES_${series.seriesId}"
        if (_sessionUnlockedTargets.value.contains(seriesKey) || _sessionUnlockedTargets.value.contains(altSeriesKey)) return false

        if (com.example.util.ParentalControlManager.isAdultContentName(series.name)) return true
        if (repository.isContentProtected(listId, "CHANNEL", "SERIES", series.seriesId)) return true
        if (repository.isContentProtected(listId, "CATEGORY", "SERIES", series.seriesId)) return true

        if (series.categoryId.isNotBlank()) {
            val catKey = "${listId}_CATEGORY_SERIES_${series.categoryId}"
            if (!_sessionUnlockedTargets.value.contains(catKey)) {
                val parentCat = catState?.seriesCategories?.firstOrNull { it.categoryId == series.categoryId }
                val catName = parentCat?.categoryName
                if (com.example.util.ParentalControlManager.isAdultContentName(catName)) return true
                if (repository.isContentProtected(listId, "CATEGORY", "SERIES", series.categoryId)) return true
            }
        }

        return false
    }

    /**
     * Valida se o PIN digitado corresponde ao PIN atual do Controle dos Pais.
     */
    fun verifyParentalPin(inputPin: String): Boolean {
        val app = getApplication<Application>()
        val currentPin = AppSettingsManager.getParentalPin(app)
        return inputPin.trim() == currentPin.trim()
    }

    /**
     * Retorna a lista de proteções manuais persistidas no Room DB para a lista ativa.
     */
    suspend fun getManualProtectionsForActiveList(): List<com.example.data.local.entity.ParentalProtectionEntity> {
        val listId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId ?: return emptyList()
        return repository.getProtectionsForList(listId)
    }

    /**
     * Adiciona ou remove uma proteção manual por categoria no Room DB.
     */
    fun toggleCategoryProtection(contentType: String, categoryId: String, enableProtection: Boolean) {
        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId ?: _uiState.value.selectedListId ?: return

        viewModelScope.launch {
            val key = "${listId}_CATEGORY_${contentType}_${categoryId}"
            if (enableProtection) {
                repository.addParentalProtection(listId, "CATEGORY", contentType, categoryId)
                _manualProtectionsCache.update { it + key }
                Log.i(TAG, "Proteção manual ADICIONADA para Categoria: $contentType / $categoryId (lista=$listId)")
            } else {
                repository.removeParentalProtection(listId, "CATEGORY", contentType, categoryId)
                _manualProtectionsCache.update { it - key }
                Log.i(TAG, "Proteção manual REMOVIDA para Categoria: $contentType / $categoryId (lista=$listId)")
            }
            _uiState.update { it.copy(lastCheckedTimestamp = System.currentTimeMillis()) }
        }
    }

    private var manualProtectionsLoadJob: Job? = null
    private var manualProtectionsLoadedListId: String? = null

    fun updateManualProtectionsCache() {
        manualProtectionsLoadJob?.cancel()

        val listId = _uiState.value.contentCategoriesState?.listId
            ?: _uiState.value.selectedListId

        manualProtectionsLoadedListId = null

        _uiState.update {
            it.copy(
                parentalProtectionsLoadState =
                    ParentalProtectionsLoadState.LOADING
            )
        }

        _manualProtectionsCache.value = emptySet()

        if (listId == null) {
            _uiState.update {
                it.copy(
                    parentalProtectionsLoadState =
                        ParentalProtectionsLoadState.NOT_LOADED
                )
            }
            return
        }

        manualProtectionsLoadJob = viewModelScope.launch {
            try {
                val protections = repository.getProtectionsForList(listId)

                val currentListId =
                    _uiState.value.contentCategoriesState?.listId
                        ?: _uiState.value.selectedListId

                if (currentListId != listId) return@launch

                _manualProtectionsCache.value =
                    protections.map { it.id }.toSet()

                manualProtectionsLoadedListId = listId

                _uiState.update {
                    it.copy(
                        parentalProtectionsLoadState =
                            ParentalProtectionsLoadState.LOADED
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                val currentListId =
                    _uiState.value.contentCategoriesState?.listId
                        ?: _uiState.value.selectedListId

                if (currentListId != listId) return@launch

                _uiState.update {
                    it.copy(
                        parentalProtectionsLoadState =
                            ParentalProtectionsLoadState.ERROR
                    )
                }
            }
        }
    }

    private fun areManualProtectionsReady(listId: String): Boolean {
        return _uiState.value.parentalProtectionsLoadState ==
                ParentalProtectionsLoadState.LOADED &&
                manualProtectionsLoadedListId == listId
    }

    fun isCategoryProtected(category: XtreamCategory): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId
            ?: _uiState.value.selectedListId
            ?: return true

        if (!areManualProtectionsReady(listId)) return true

        val key = "${listId}_CATEGORY_${category.type.name}_${category.categoryId}"

        if (_sessionUnlockedTargets.value.contains(key)) return false

        if (com.example.util.ParentalControlManager.isAdultContentName(category.categoryName)) return true

        return _manualProtectionsCache.value.contains(key)
    }

    fun isChannelProtected(channel: LiveStreamChannel): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val catState = _uiState.value.contentCategoriesState
        val listId = catState?.listId
            ?: _uiState.value.selectedListId
            ?: return true

        if (!areManualProtectionsReady(listId)) return true

        val channelKey = "${listId}_CHANNEL_LIVE_${channel.streamId}"
        if (_sessionUnlockedTargets.value.contains(channelKey)) return false

        if (channel.categoryId.isNotBlank()) {
            val catKey = "${listId}_CATEGORY_LIVE_${channel.categoryId}"
            if (_sessionUnlockedTargets.value.contains(catKey)) {
                // Categoria pai desbloqueada na sessão
            } else {
                val parentCat = catState?.liveCategories?.firstOrNull {
                    it.categoryId == channel.categoryId
                }
                if (parentCat != null) {
                    if (isCategoryProtected(parentCat)) return true
                } else if (_manualProtectionsCache.value.contains(catKey)) {
                    return true
                }
            }
        }

        if (com.example.util.ParentalControlManager.isAdultContentName(channel.name)) return true

        return _manualProtectionsCache.value.contains(channelKey)
    }

    fun isChannelProtectedInSearch(channel: LiveStreamChannel): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val state = _uiState.value
        val catState = state.contentCategoriesState
        val listId = catState?.listId ?: state.selectedListId ?: return true

        if (!areManualProtectionsReady(listId)) return true

        if (com.example.util.ParentalControlManager.isAdultContentName(channel.name)) return true

        val channelKey = "${listId}_CHANNEL_LIVE_${channel.streamId}"
        if (_manualProtectionsCache.value.contains(channelKey)) return true

        if (channel.categoryId.isNotBlank()) {
            val catKey = "${listId}_CATEGORY_LIVE_${channel.categoryId}"
            if (_manualProtectionsCache.value.contains(catKey)) return true

            val parentCat = catState?.liveCategories?.firstOrNull { it.categoryId == channel.categoryId }
            if (parentCat != null && com.example.util.ParentalControlManager.isAdultContentName(parentCat.categoryName)) return true
        }

        return false
    }

    fun isSeriesProtectedInSearch(series: SeriesItem): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val state = _uiState.value
        val catState = state.contentCategoriesState
        val listId = catState?.listId
            ?: state.selectedListId
            ?: return true

        if (!areManualProtectionsReady(listId)) return true

        if (com.example.util.ParentalControlManager
                .isAdultContentName(series.name)) return true

        val seriesKey = "${listId}_CHANNEL_SERIES_${series.seriesId}"
        if (_manualProtectionsCache.value.contains(seriesKey)) return true

        val categoryId = series.categoryId
        if (categoryId.isBlank()) return true

        val catKey = "${listId}_CATEGORY_SERIES_${categoryId}"
        if (_manualProtectionsCache.value.contains(catKey)) return true

        val parentCat = catState?.seriesCategories?.firstOrNull {
            it.categoryId == categoryId
        } ?: return true

        return com.example.util.ParentalControlManager
            .isAdultContentName(parentCat.categoryName)
    }


    fun isMovieProtectedInSearch(movie: VodMovie): Boolean {
        val app = getApplication<Application>()
        if (!AppSettingsManager.isParentalControlEnabled(app)) return false

        val state = _uiState.value
        val catState = state.contentCategoriesState
        val listId = catState?.listId
            ?: state.selectedListId
            ?: return true

        if (!areManualProtectionsReady(listId)) return true

        if (com.example.util.ParentalControlManager
                .isAdultContentName(movie.name)) return true

        val movieKey = "${listId}_CHANNEL_VOD_${movie.streamId}"
        if (_manualProtectionsCache.value.contains(movieKey)) return true

        val categoryId = movie.categoryId
        if (categoryId.isNullOrBlank()) return true

        val catKey = "${listId}_CATEGORY_VOD_${categoryId}"
        if (_manualProtectionsCache.value.contains(catKey)) return true

        val parentCat = catState?.vodCategories?.firstOrNull {
            it.categoryId == categoryId
        } ?: return true

        return com.example.util.ParentalControlManager
            .isAdultContentName(parentCat.categoryName)
    }

    /**
     * Tenta autenticar o PIN do Controle dos Pais.
     * Se correto, desbloqueia temporariamente o item para a sessão atual.
     */
    fun unlockContentWithPin(
        protectionType: String,
        contentType: String,
        targetId: String,
        inputPin: String
    ): Boolean {
        val app = getApplication<Application>()
        val currentPin = AppSettingsManager.getParentalPin(app)

        if (inputPin.trim() == currentPin.trim()) {
            val catState = _uiState.value.contentCategoriesState
            val listId = catState?.listId ?: _uiState.value.selectedListId ?: ""
            val key = "${listId}_${protectionType}_${contentType}_${targetId}"
            _sessionUnlockedTargets.update { it + key }
            _uiState.update { it.copy(lastCheckedTimestamp = System.currentTimeMillis()) }
            return true
        } else {
            _uiState.update { it.copy(toastFeedback = "PIN incorreto") }
            return false
        }
    }

    /**
     * Alterna o estado de ativado/desativado do Controle dos Pais mediante validação de PIN.
     */
    fun toggleParentalControlState(currentPinInput: String): Boolean {
        val app = getApplication<Application>()
        val currentPin = AppSettingsManager.getParentalPin(app)

        if (currentPinInput.trim() == currentPin.trim()) {
            val newState = !AppSettingsManager.isParentalControlEnabled(app)
            AppSettingsManager.setParentalControlEnabled(app, newState)
            val msg = if (newState) "Controle dos Pais ativado" else "Controle dos Pais desativado"
            _uiState.update { it.copy(toastFeedback = msg) }
            return true
        } else {
            _uiState.update { it.copy(toastFeedback = "PIN incorreto") }
            return false
        }
    }

    /**
     * Altera o PIN do Controle dos Pais.
     * Exige o PIN atual correto e confirmação de 4 dígitos numéricos para o novo PIN.
     */
    fun changeParentalPin(currentPinInput: String, newPin: String, confirmPin: String): Boolean {
        val app = getApplication<Application>()
        val currentPin = AppSettingsManager.getParentalPin(app)

        if (currentPinInput.trim() != currentPin.trim()) {
            _uiState.update { it.copy(toastFeedback = "PIN atual incorreto") }
            return false
        }

        if (newPin.trim() != confirmPin.trim()) {
            _uiState.update { it.copy(toastFeedback = "Os PINs digitados não coincidem") }
            return false
        }

        if (newPin.trim().length != 4 || !newPin.trim().all { it.isDigit() }) {
            _uiState.update { it.copy(toastFeedback = "O novo PIN deve ter 4 dígitos numéricos") }
            return false
        }

        AppSettingsManager.setParentalPin(app, newPin.trim())
        _uiState.update { it.copy(toastFeedback = "PIN alterado com sucesso") }
        return true
    }

    /**
     * Alterna ou define a visibilidade dos controles na tela de reprodução.
     */
    fun togglePlayerControls(visible: Boolean? = null) {
        _uiState.update { state ->
            val cur = state.livePlayerState ?: return@update state
            state.copy(
                livePlayerState = cur.copy(
                    showControls = visible ?: !cur.showControls,
                    lastUserInteractionTime = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Fecha a tela de reprodução e retorna para a visualização anterior.
     * Se o player foi aberto pelo 'Continuar assistindo' da Home, retorna diretamente para a Home.
     */
    fun closeLivePlayer() {
        val shouldReturnToHome = _uiState.value.livePlayerState?.returnToHomeOnClose == true
        Log.i(TAG, "Fechando player (returnToHomeOnClose=$shouldReturnToHome)")

        _uiState.update { state ->
            val currentCatState = state.contentCategoriesState
            val updatedCatState = if (shouldReturnToHome && currentCatState != null) {
                currentCatState.copy(
                    seriesDetailsState = null,
                    vodDetailsState = null,
                    selectedCategoryForChannels = null
                )
            } else {
                currentCatState
            }

            state.copy(
                currentSection = AppScreenSection.CONTENT_CATEGORIES,
                contentCategoriesState = updatedCatState,
                livePlayerState = null
            )
        }
    }

    /**
     * Inicia a retomada direta de um item de 'Continuar assistindo' selecionado na Home TV/Wide.
     * Busca os detalhes pontuais do filme ou série no servidor sem carregar catálogos completos.
     */
    fun playHomeContinueItem(item: HomeContinueItem) {
        val listId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
        val currentList = _uiState.value.lists.firstOrNull { it.id == listId }

        if (currentList == null) {
            Log.e(TAG, "Não foi possível retomar o item '${item.title}': lista ativa não encontrada")
            _uiState.update { it.copy(toastFeedback = "Erro: lista ativa não encontrada") }
            return
        }

        val cType = item.contentType.uppercase().trim()

        if (cType == "VOD") {
            Log.i(TAG, "Solicitando retomada de Filme da Home: '${item.title}' (vod_id=${item.contentId})")
            viewModelScope.launch {
                val result = repository.fetchVodDetailsOnline(currentList, item.contentId)

                val activeListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (activeListId != currentList.id) {
                    Log.d(TAG, "Resultado de retomada da Home descartado: lista ativa mudou (${currentList.id} != $activeListId)")
                    return@launch
                }

                val resolvedExtension = (result as? VodDetailsLoadResult.Success)?.details?.containerExtension

                if (resolvedExtension.isNullOrBlank()) {
                    Log.w(TAG, "Falha ao obter extensão do filme '${item.title}'")
                    _uiState.update { it.copy(toastFeedback = "Não foi possível obter informações do filme") }
                    return@launch
                }

                val movieModel = VodMovie(
                    streamId = item.contentId,
                    name = item.title,
                    streamIcon = item.imageUrl,
                    containerExtension = resolvedExtension,
                    categoryId = ""
                )

                val prePlayActiveListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (prePlayActiveListId != currentList.id) {
                    Log.d(TAG, "Resultado de retomada VOD descartado antes de iniciar o player: lista ativa mudou")
                    return@launch
                }

                playVodMovie(movieModel, returnToHomeOnClose = true)
            }
        } else if (cType == "SERIES") {
            val seriesId = item.seriesId.ifBlank { item.contentId }
            Log.i(TAG, "Solicitando retomada de Série da Home: '${item.title}' (series_id=$seriesId, episode_id=${item.episodeId})")

            viewModelScope.launch {
                val result = repository.fetchSeriesDetailsOnline(currentList, seriesId)

                val activeListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (activeListId != currentList.id) {
                    Log.d(TAG, "Resultado de retomada da Home descartado: lista ativa mudou (${currentList.id} != $activeListId)")
                    return@launch
                }

                if (result !is SeriesDetailsLoadResult.Success) {
                    Log.w(TAG, "Falha ao obter detalhes da série '$seriesId'")
                    _uiState.update { it.copy(toastFeedback = "Não foi possível obter informações da série") }
                    return@launch
                }

                val details = result.details
                var targetEpisode = com.example.domain.model.findEpisodeById(details, item.episodeId)

                if (targetEpisode == null && item.seasonNum != null && item.episodeNum != null) {
                    val seasonEps = details.episodesBySeason[item.seasonNum] ?: emptyList()
                    targetEpisode = seasonEps.firstOrNull { it.episodeNum == item.episodeNum }
                }

                if (targetEpisode == null) {
                    Log.w(TAG, "Episódio '${item.episodeId}' não encontrado para a série '$seriesId'")
                    _uiState.update { it.copy(toastFeedback = "Episódio não encontrado") }
                    return@launch
                }

                val seriesItem = SeriesItem(
                    seriesId = seriesId,
                    name = item.title,
                    cover = item.imageUrl,
                    categoryId = ""
                )

                val progressList = repository.getSeriesProgress(currentList.id, seriesId)

                val postProgressActiveListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (postProgressActiveListId != currentList.id) {
                    Log.d(TAG, "Resultado de retomada de Série descartado após consultar progresso: lista ativa mudou")
                    return@launch
                }

                _uiState.update { state ->
                    val stateListId = state.contentCategoriesState?.listId ?: state.selectedListId
                    if (stateListId != currentList.id) {
                        Log.d(TAG, "Resultado de retomada de Série descartado no update: lista ativa mudou")
                        return@update state
                    }
                    val current = state.contentCategoriesState ?: return@update state
                    state.copy(
                        contentCategoriesState = current.copy(
                            seriesDetailsState = SeriesDetailsState(
                                seriesItem = seriesItem,
                                details = details,
                                selectedSeasonNum = targetEpisode.seasonNum,
                                isLoading = false,
                                errorMessage = null,
                                savedProgressList = progressList
                            )
                        )
                    )
                }

                val prePlaySeriesActiveListId = _uiState.value.contentCategoriesState?.listId ?: _uiState.value.selectedListId
                if (prePlaySeriesActiveListId != currentList.id) {
                    Log.d(TAG, "Resultado de retomada de Série descartado antes de iniciar o player: lista ativa mudou")
                    return@launch
                }

                playSeriesEpisode(
                    episode = targetEpisode,
                    startPositionMs = item.positionMs,
                    returnToHomeOnClose = true
                )
            }
        }
    }

    /**
     * Fecha a tela de catálogo de categorias.
     * Se a lista foi selecionada automaticamente (apenas 1 lista ativa disponível),
     * retorna para a tela de Ativação / Home para evitar navegar para um seletor desnecessário.
     * Se havia 2 ou mais listas ativas, retorna normalmente para a tela de Minhas Listas.
     */
    fun closeContentCategories() {
        val isAuto = _uiState.value.isAutoSelectedList
        _uiState.update {
            it.copy(
                currentSection = if (isAuto) AppScreenSection.ACTIVATION else AppScreenSection.MY_LISTS,
                contentCategoriesState = null
            )
        }
    }
}

