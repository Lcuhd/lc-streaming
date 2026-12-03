package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsContentProgressStorage
import com.lcplayer.windows.identity.WindowsFavoritesStorage
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.security.*
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import com.lcplayer.windows.model.SeriesDetailsResult
import com.lcplayer.windows.model.SeriesStreamsResult
import com.lcplayer.windows.model.ShortEpgFetchResult
import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodStreamsResult
import com.lcplayer.windows.model.toSummary
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
import com.lcplayer.windows.network.PairingTokenResponse
import com.lcplayer.windows.network.PairingTokenResult
import com.lcplayer.windows.network.XtreamEpgClient
import com.lcplayer.windows.network.XtreamLiveClient
import com.lcplayer.windows.network.XtreamSeriesClient
import com.lcplayer.windows.network.XtreamVodClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resultado da operação coordenada de verificação do dispositivo.
 *
 * NOTA DE SEGURANÇA:
 * Esta classe NUNCA expõe modelos com credenciais sensíveis (DeviceListModel ou WindowsLcAdminListsResponse).
 * Expõe estritamente metadados sanitizados (DeviceListSummary) para a camada do ViewModel / UI.
 */
sealed class DeviceCheckResult {
    data class Success(
        val activationStatus: ActivationStatus,
        val displayMessage: String,
        val listSummaries: List<DeviceListSummary> = emptyList(),
        val listErrorMessage: String? = null
    ) : DeviceCheckResult()

    data class Error(
        val httpCode: Int?,
        val displayMessage: String,
        val isNetworkOrTimeout: Boolean = false
    ) : DeviceCheckResult()
}

/**
 * Repositório responsável por gerenciar a identidade persistente do dispositivo no Windows
 * e efetuar a verificação coordenada de status, carregamento de listas na API do LC Admin
 * e consulta de conteúdos de TV ao vivo, EPG, Filmes (VOD) e Séries na API do Xtream.
 *
 * Diretrizes de arquitetura e segurança:
 * 1. FLUXO CENTRALIZADO DE VERIFICAÇÃO:
 *    - Executa uma única consulta atual a /api/public/device-status.
 *    - Somente se o status retornado ONLINE for ACTIVE, efetua a consulta a /api/public/device-lists.
 *    - Nunca utiliza o status armazenado no disco como autorização para buscar listas.
 * 2. ISOLAMENTO RIGOROSO DE CREDENCIAIS NA MEMÓRIA:
 *    - Credenciais Xtream (dns, username, password) pertencentes a DeviceListModel são mantidas
 *      exclusivamente em memória dentro da camada do repositório para listas com status ACTIVE.
 *    - Listas com status bloqueado ou vencido NÃO mantêm credenciais armazenadas na memória.
 *    - Resolve DNS, username e password exclusivamente no repositório ao realizar chamadas Xtream.
 *    - Expõe para a UI e ViewModel estritamente metadados seguros através de DeviceListSummary, LiveCategoriesResult, LiveStreamsResult, ShortEpgFetchResult, VodCategoriesResult, VodStreamsResult, VodDetailsResult, SeriesCategoriesResult, SeriesStreamsResult e SeriesDetailsResult.
 * 3. IDENTIFICAÇÃO E AUTORIZAÇÃO ESTRITA DE LISTAS:
 *    - Exige um ID não vazio estrito para consultas de conteúdo Xtream.
 *    - Rejeita consultas se a lista não existir em memória, estiver inativa/bloqueada ou sem credenciais.
 * 4. CARREGAMENTO SOB DEMANDA:
 *    - Nenhuma chamada à API Xtream ocorre de forma automática no startup do aplicativo.
 * 5. PREFERÊNCIA DA LISTA PRINCIPAL:
 *    - Persiste somente o ID estável (String) da lista principal no disco. NUNCA armazena credenciais Xtream na preferência.
 */
open class WindowsDeviceRepository(
    private val identityStorage: WindowsIdentityStorage = WindowsIdentityStorage(),
    private val apiClient: WindowsLcAdminApiClient = WindowsLcAdminApiClient(),
    private val progressStorage: WindowsContentProgressStorage = WindowsContentProgressStorage(),
    private val xtreamLiveClient: XtreamLiveClient = XtreamLiveClient(),
    private val xtreamEpgClient: XtreamEpgClient = XtreamEpgClient(),
    private val xtreamVodClient: XtreamVodClient = XtreamVodClient(),
    private val xtreamSeriesClient: XtreamSeriesClient = XtreamSeriesClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val favoritesStorage: WindowsFavoritesStorage = WindowsFavoritesStorage()
) {

    internal fun getIdentityStorageInternal(): WindowsIdentityStorage = identityStorage

    private val reviewLock = Any()
    private var reviewAuthenticator: WindowsReviewAuthenticator? = null
    @Volatile private var reviewClosed = false

    internal fun isReviewRepository(): Boolean = synchronized(reviewLock) { reviewAuthenticator != null }

    /** Abre outro repositorio; nunca troca a identidade do repositorio normal. */
    internal suspend fun openReviewRepository(
        deviceId: String,
        key: String,
        parentalPin: String? = null,
        authenticator: WindowsReviewAuthenticator = WindowsReviewAuthenticator(apiClient, ioDispatcher)
    ): WindowsReviewRepositoryResult = withContext(ioDispatcher) {
        if (isReviewRepository()) return@withContext WindowsReviewRepositoryResult.Rejected("Encerre a avaliacao atual primeiro.")
        val id = deviceId.trim()
        val secret = key.trim()
        if (id.isBlank() || secret.isBlank()) return@withContext WindowsReviewRepositoryResult.Rejected("Informe Device ID e KEY.")
        var local = identityStorage.getOrInitializeCredentials()
        if (local.parentalControlEnabled || local.parentalPinHash != null || local.parentalPinSalt != null) {
            if (parentalPin.isNullOrBlank()) return@withContext WindowsReviewRepositoryResult.PinRequired
            when (val verified = identityStorage.verifyParentalPin(parentalPin)) {
                is ParentalVerificationResult.Success -> local = verified.updatedCredentials
                else -> return@withContext WindowsReviewRepositoryResult.Rejected("PIN parental invalido ou bloqueado.")
            }
        }
        when (val result = authenticator.authenticate(id, secret)) {
            is WindowsReviewAccessResult.Rejected -> WindowsReviewRepositoryResult.Rejected(result.displayMessage)
            is WindowsReviewAccessResult.Granted -> result.session.use { authorized ->
                // Preserva as regras parentais do aparelho, mas nao a lista principal ou os dados pessoais.
                val reviewIdentity = WindowsIdentityStorage.inMemory(local.copy(
                    deviceId = id, key = secret, status = ActivationStatus.ACTIVE,
                    lastCheckedAt = System.currentTimeMillis(), primaryListId = null
                ))
                val isolated = WindowsDeviceRepository(
                    identityStorage = reviewIdentity, apiClient = apiClient,
                    progressStorage = WindowsContentProgressStorage.inMemory(),
                    ioDispatcher = ioDispatcher, favoritesStorage = WindowsFavoritesStorage.inMemory()
                )
                synchronized(isolated.reviewLock) {
                    isolated.reviewAuthenticator = authenticator
                    isolated.inMemoryLists = authorized.listSummaries().mapNotNull { authorized.authorizedList(it.id) }
                }
                WindowsReviewRepositoryResult.Granted(isolated)
            }
        }
    }

    internal fun closeReviewRepository() = synchronized(reviewLock) {
        check(reviewAuthenticator != null) { "Repositorio normal nao pode ser encerrado como avaliacao" }
        if (!reviewClosed) {
            reviewClosed = true
            inMemoryLists = emptyList()
            identityStorage.closeMemorySession()
            favoritesStorage.closeMemorySession()
            progressStorage.closeMemorySession()
        }
    }

    private suspend fun refreshReviewRepository(authenticator: WindowsReviewAuthenticator): DeviceCheckResult {
        val credentials = synchronized(reviewLock) {
            if (reviewClosed) null else identityStorage.getOrInitializeCredentials()
        } ?: return DeviceCheckResult.Error(null, "Avaliacao encerrada")
        val result = authenticator.authenticate(credentials.deviceId, credentials.key)
        return synchronized(reviewLock) {
            when (result) {
                is WindowsReviewAccessResult.Granted -> result.session.use { authorized ->
                    if (reviewClosed) return@synchronized DeviceCheckResult.Error(null, "Avaliacao encerrada")
                    inMemoryLists = authorized.listSummaries().mapNotNull { authorized.authorizedList(it.id) }
                    identityStorage.updateStatus(ActivationStatus.ACTIVE)
                    DeviceCheckResult.Success(ActivationStatus.ACTIVE, "Listas de avaliacao atualizadas", getListSummaries())
                }
                is WindowsReviewAccessResult.Rejected -> {
                    if (reviewClosed) return@synchronized DeviceCheckResult.Error(null, "Avaliacao encerrada")
                    inMemoryLists = emptyList()
                    identityStorage.updateStatus(ActivationStatus.WAITING_ACTIVATION)
                    DeviceCheckResult.Error(null, result.displayMessage)
                }
            }
        }
    }

    suspend fun addFavorite(listId: String, contentType: FavoriteContentType, contentId: String): FavoriteItem = withContext(ioDispatcher) {
        favoritesStorage.addFavorite(listId, contentType, contentId)
    }

    suspend fun removeFavorite(listId: String, contentType: FavoriteContentType, contentId: String): Boolean = withContext(ioDispatcher) {
        favoritesStorage.removeFavorite(listId, contentType, contentId)
    }

    suspend fun isFavorite(listId: String, contentType: FavoriteContentType, contentId: String): Boolean = withContext(ioDispatcher) {
        favoritesStorage.isFavorite(listId, contentType, contentId)
    }

    suspend fun getFavoritesForList(listId: String): List<FavoriteItem> = withContext(ioDispatcher) {
        favoritesStorage.getFavoritesForList(listId)
    }

    // Armazenamento de listas em memória restrito à camada de dados
    @Volatile
    private var inMemoryLists: List<DeviceListModel> = emptyList()

    /**
     * Retorna as credenciais persistidas locais.
     * Reutiliza a identidade existente e NUNCA gera novas credenciais se já existir uma identidade válida no disco.
     */
    suspend fun getDeviceCredentials(): DeviceCredentials = withContext(ioDispatcher) {
        identityStorage.getOrInitializeCredentials()
    }

    suspend fun requestPairingToken(): PairingTokenResponse = withContext(ioDispatcher) {
        if (isReviewRepository()) return@withContext PairingTokenResponse.Error(null, "Avaliação não permite pareamento")
        val creds = identityStorage.getOrInitializeCredentials()
        val installId = identityStorage.getOrGenerateInstallId()
        apiClient.requestPairingToken(creds.deviceId, creds.key, installId)
    }

    /**
     * Executa a verificação coordenada completa no LC Admin:
     * 1. Consulta /api/public/device-status enviando device_id e key no formato JSON.
     * 2. Se e SOMENTE se o status retornado for ACTIVE, consulta /api/public/device-lists.
     * 3. Atualiza os status locais no disco e o cache seguro em memória.
     */
    open suspend fun checkDeviceStatusAndListsOnline(): DeviceCheckResult = withContext(ioDispatcher) {
        val review = synchronized(reviewLock) { reviewAuthenticator }
        if (review != null) return@withContext refreshReviewRepository(review)
        val creds = identityStorage.getOrInitializeCredentials()

        val statusResponse = apiClient.checkDeviceStatus(creds.deviceId, creds.key)

        when (statusResponse) {
            is WindowsLcAdminResponse.Success -> {
                val currentStatus = statusResponse.activationStatus

                if (currentStatus == ActivationStatus.ACTIVE) {
                    val listsResponse = apiClient.fetchDeviceLists(creds.deviceId, creds.key)

                    when (listsResponse) {
                        is WindowsLcAdminListsResponse.Success -> {
                            val activeStatusInLists = listsResponse.deviceStatus
                            if (activeStatusInLists != ActivationStatus.ACTIVE) {
                                identityStorage.updateStatus(activeStatusInLists)
                                inMemoryLists = emptyList()
                                return@withContext DeviceCheckResult.Success(
                                    activationStatus = activeStatusInLists,
                                    displayMessage = "Status atualizado pelo servidor: ${activeStatusInLists.name}",
                                    listSummaries = emptyList()
                                )
                            }

                            identityStorage.updateStatus(ActivationStatus.ACTIVE)

                            val activeListsOnly = listsResponse.lists.filter { it.status == ListStatus.ACTIVE }
                            inMemoryLists = activeListsOnly

                            val summaries = listsResponse.lists.map { it.toSummary() }

                            DeviceCheckResult.Success(
                                activationStatus = ActivationStatus.ACTIVE,
                                displayMessage = "Dispositivo ativo e listas sincronizadas com sucesso",
                                listSummaries = summaries,
                                listErrorMessage = null
                            )
                        }
                        is WindowsLcAdminListsResponse.Error -> {
                            identityStorage.updateStatus(ActivationStatus.ACTIVE)
                            inMemoryLists = emptyList()

                            DeviceCheckResult.Success(
                                activationStatus = ActivationStatus.ACTIVE,
                                displayMessage = "Dispositivo ativo, mas ocorreu uma falha ao carregar as listas",
                                listSummaries = emptyList(),
                                listErrorMessage = listsResponse.displayMessage
                            )
                        }
                    }
                } else {
                    identityStorage.updateStatus(currentStatus)
                    inMemoryLists = emptyList()

                    DeviceCheckResult.Success(
                        activationStatus = currentStatus,
                        displayMessage = "Status do dispositivo: ${currentStatus.name}",
                        listSummaries = emptyList()
                    )
                }
            }
            is WindowsLcAdminResponse.Error -> {
                inMemoryLists = emptyList()

                DeviceCheckResult.Error(
                    httpCode = statusResponse.httpCode,
                    displayMessage = statusResponse.displayMessage,
                    isNetworkOrTimeout = statusResponse.isNetworkOrTimeout
                )
            }
        }
    }

    /**
     * Retorna a lista dos resumos sanitizados (DeviceListSummary) armazenados em memória.
     */
    fun getListSummaries(): List<DeviceListSummary> {
        return inMemoryLists.map { it.toSummary() }
    }

    /**
     * Apenas para testes e inspeção da camada de dados (NÃO exposto para a UI).
     */
    internal fun getInMemoryLists(): List<DeviceListModel> = inMemoryLists

    /**
     * Salva o ID da lista principal selecionada no arquivo de preferências do disco.
     */
    fun savePrimaryListId(listId: String?) {
        identityStorage.savePrimaryListId(listId)
    }

    /**
     * Retorna o ID da lista principal salva no arquivo de preferências.
     */
    fun getPrimaryListId(): String? {
        return identityStorage.getPrimaryListId()
    }

    /**
     * Salva a preferência de formato de hora.
     */
    fun saveTimeFormat(is24h: Boolean) {
        identityStorage.saveTimeFormat(is24h)
    }

    /**
     * Retorna a preferência de formato de hora.
     */
    fun is24HourFormat(): Boolean {
        return identityStorage.is24HourFormat()
    }

    /**
     * Salva a preferência de próximo episódio automático.
     */
    fun saveAutoPlayNextEpisode(enabled: Boolean) {
        identityStorage.saveAutoPlayNextEpisode(enabled)
    }

    /**
     * Retorna a preferência de próximo episódio automático.
     */
    fun isAutoPlayNextEpisode(): Boolean {
        return identityStorage.isAutoPlayNextEpisode()
    }

    fun setParentalPin(pin: String): ParentalVerificationResult {
        return identityStorage.setParentalPin(pin)
    }

    fun verifyParentalPin(pin: String): ParentalVerificationResult {
        return identityStorage.verifyParentalPin(pin)
    }

    fun changeParentalPin(oldPin: String, newPin: String): ParentalVerificationResult {
        return identityStorage.changeParentalPin(oldPin, newPin)
    }

    suspend fun saveParentalControlEnabled(enabled: Boolean): DeviceCredentials = withContext(ioDispatcher) {
        identityStorage.saveParentalControlEnabled(enabled)
    }

    suspend fun saveProtectedContentKeys(keys: List<String>): DeviceCredentials = withContext(ioDispatcher) {
        identityStorage.saveProtectedContentKeys(keys)
    }

    suspend fun isContentProtected(listId: String?, contentType: String, categoryId: String?, itemId: String?): Boolean = withContext(ioDispatcher) {
        val creds = identityStorage.getOrInitializeCredentials()
        if (!creds.parentalControlEnabled) return@withContext false
        val keys = creds.protectedContentKeys
        if (keys.isEmpty()) return@withContext false

        val lId = listId?.trim().orEmpty()
        val catIdStr = categoryId?.trim()
        val itemIdStr = itemId?.trim()

        for (k in keys) {
            if (!catIdStr.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "category", catIdStr)) {
                return@withContext true
            }
            if (!itemIdStr.isNullOrBlank() && ParentalProtectionUtils.matchesProtectedKey(k, lId, contentType, "item", itemIdStr)) {
                return@withContext true
            }
        }
        false
    }

    /**
     * Consulta as categorias de TV ao vivo da lista especificada em 'get_live_categories'.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchLiveCategoriesForList(listId: String): LiveCategoriesResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext LiveCategoriesResult.AuthError(
                displayMessage = "Identificador de lista não fornecido"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext LiveCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext LiveCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não está ativa"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext LiveCategoriesResult.AuthError(
                displayMessage = "Credenciais da lista incompletas"
            )
        }

        val result = xtreamLiveClient.fetchLiveCategories(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext LiveCategoriesResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta"
            )
        }

        result
    }

    /**
     * Consulta os canais de TV ao vivo da categoria especificada na lista informada.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchLiveStreamsForCategory(
        listId: String,
        categoryId: String,
        categoryName: String
    ): LiveStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = categoryId
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = categoryId
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = categoryId
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = categoryId
            )
        }

        val result = xtreamLiveClient.fetchLiveStreamsForCategory(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            categoryId = categoryId,
            categoryName = categoryName
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = categoryId
            )
        }

        result
    }

    /**
     * Consulta o catálogo completo de canais de TV ao vivo da lista especificada sem filtro de categoria.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchAllLiveStreams(listId: String): LiveStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = "ALL"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = "ALL"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = "ALL"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = "ALL"
            )
        }

        val result = xtreamLiveClient.fetchAllLiveStreams(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext LiveStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = "ALL"
            )
        }

        result
    }

    /**
     * Gera a URL de reprodução direta para o canal e lista ativas especificadas.
     * Valida se a lista existe em memória e possui status ACTIVE.
     * Retorna null se as credenciais ou parâmetros forem inválidos, malformados ou se a lista for revogada/inativa.
     */
    suspend fun getLiveStreamPlaybackUrl(
        listId: String,
        streamId: String,
        extension: String
    ): String? = withContext(ioDispatcher) {
        if (listId.isBlank() || streamId.isBlank()) return@withContext null

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext null

        if (targetList.dns.isBlank() || targetList.username.isEmpty() || targetList.password.isEmpty()) {
            return@withContext null
        }

        XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            streamId = streamId,
            extension = extension
        )
    }

    /**
     * Consulta o EPG curto (programa atual e próximo) para o canal e lista ativas especificadas.
     * Valida se a lista existe em memória e possui status ACTIVE.
     * Retorna ShortEpgFetchResult.Error se a lista não for encontrada, estiver revogada ou credenciais forem inválidas.
     */
    suspend fun fetchShortEpgForChannel(
        listId: String,
        streamId: String
    ): ShortEpgFetchResult = withContext(ioDispatcher) {
        if (listId.isBlank() || streamId.isBlank()) {
            return@withContext ShortEpgFetchResult.Error(streamId, "Identificador de lista ou canal não fornecido")
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext ShortEpgFetchResult.Error(streamId, "Lista selecionada não encontrada ou não autorizada")

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext ShortEpgFetchResult.Error(streamId, "Credenciais da lista incompletas")
        }

        xtreamEpgClient.fetchShortEpg(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            streamId = streamId
        )
    }

    /**
     * Consulta as categorias de Filmes (VOD) da lista especificada em 'get_vod_categories'.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchVodCategoriesForList(listId: String): VodCategoriesResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext VodCategoriesResult.AuthError(
                displayMessage = "Identificador de lista não fornecido"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext VodCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext VodCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não está ativa"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext VodCategoriesResult.AuthError(
                displayMessage = "Credenciais da lista incompletas"
            )
        }

        val result = xtreamVodClient.fetchVodCategories(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext VodCategoriesResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta"
            )
        }

        result
    }

    /**
     * Consulta os Filmes VOD da categoria especificada na lista informada.
     */
    suspend fun fetchVodStreamsForCategory(
        listId: String,
        categoryId: String,
        categoryName: String
    ): VodStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = categoryId
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext VodStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = categoryId
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = categoryId
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = categoryId
            )
        }

        val result = xtreamVodClient.fetchVodStreamsForCategory(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            categoryId = categoryId,
            categoryName = categoryName
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = categoryId
            )
        }

        result
    }

    /**
     * Consulta o catálogo completo de Filmes (VOD) da lista especificada sem filtro de categoria.
     */
    suspend fun fetchAllVodStreams(listId: String): VodStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = "ALL"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext VodStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = "ALL"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = "ALL"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = "ALL"
            )
        }

        val result = xtreamVodClient.fetchAllVodStreams(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext VodStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = "ALL"
            )
        }

        result
    }

    /**
     * Consulta os detalhes completos de um Filme VOD (action=get_vod_info) na lista ativamente selecionada.
     */
    suspend fun fetchVodDetailsForMovie(
        listId: String,
        vodId: String
    ): VodDetailsResult = withContext(ioDispatcher) {
        if (listId.isBlank() || vodId.isBlank()) {
            return@withContext VodDetailsResult.Error("Identificador de lista ou filme não fornecido")
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext VodDetailsResult.Error("Lista selecionada não encontrada ou não autorizada")

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext VodDetailsResult.Error("Credenciais da lista incompletas")
        }

        xtreamVodClient.fetchVodDetails(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            vodId = vodId
        )
    }

    /**
     * Gera a URL de reprodução direta para o filme VOD e lista ativas especificadas.
     * Estrutura: <DNS>/movie/<USER>/<PASS>/<STREAM_ID>.<EXTENSION>
     * Valida se a lista existe em memória e possui status ACTIVE.
     * Retorna null se as credenciais ou parâmetros forem inválidos, malformados ou se a lista for revogada/inativa.
     */
    suspend fun getVodStreamPlaybackUrl(
        listId: String,
        streamId: String,
        extension: String? = "mp4"
    ): String? = withContext(ioDispatcher) {
        if (listId.isBlank() || streamId.isBlank()) return@withContext null

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext null

        if (targetList.dns.isBlank() || targetList.username.isEmpty() || targetList.password.isEmpty()) {
            return@withContext null
        }

        XtreamVodClient.buildVodStreamPlaybackUrl(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            streamId = streamId,
            extension = extension
        )
    }

    /**
     * Consulta as categorias de Séries da lista especificada em 'get_series_categories'.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchSeriesCategoriesForList(listId: String): SeriesCategoriesResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext SeriesCategoriesResult.AuthError(
                displayMessage = "Identificador de lista não fornecido"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext SeriesCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext SeriesCategoriesResult.AuthError(
                displayMessage = "Lista selecionada não está ativa"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext SeriesCategoriesResult.AuthError(
                displayMessage = "Credenciais da lista incompletas"
            )
        }

        val result = xtreamSeriesClient.fetchSeriesCategories(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext SeriesCategoriesResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta"
            )
        }

        result
    }

    /**
     * Consulta as Séries da categoria especificada na lista informada (action=get_series).
     */
    suspend fun fetchSeriesForCategory(
        listId: String,
        categoryId: String,
        categoryName: String
    ): SeriesStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = categoryId
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = categoryId
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = categoryId
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = categoryId
            )
        }

        val result = xtreamSeriesClient.fetchSeriesForCategory(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            categoryId = categoryId,
            categoryName = categoryName
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = categoryId
            )
        }

        result
    }

    /**
     * Consulta o catálogo completo de Séries da lista especificada sem filtro de categoria.
     */
    suspend fun fetchAllSeries(listId: String): SeriesStreamsResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Identificador de lista não fornecido",
                categoryId = "ALL"
            )
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Lista selecionada não encontrada ou não autorizada",
                categoryId = "ALL"
            )

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Lista selecionada não está ativa",
                categoryId = "ALL"
            )
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Credenciais da lista incompletas",
                categoryId = "ALL"
            )
        }

        val result = xtreamSeriesClient.fetchAllSeries(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext SeriesStreamsResult.AuthError(
                displayMessage = "Autorização da lista foi revogada durante a consulta",
                categoryId = "ALL"
            )
        }

        result
    }

    /**
     * Consulta os detalhes completos de uma Série com temporadas e episódios (action=get_series_info) na lista ativamente selecionada.
     * Valida o status da lista e a exata identidade de credenciais antes e após a requisição para impedir o vazamento de respostas se a autorização for revogada ou alterada.
     */
    suspend fun fetchSeriesDetailsForSeries(
        listId: String,
        seriesId: String
    ): SeriesDetailsResult = withContext(ioDispatcher) {
        if (listId.isBlank() || seriesId.isBlank()) {
            return@withContext SeriesDetailsResult.Error("Identificador de lista ou série não fornecido")
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext SeriesDetailsResult.Error("Lista selecionada não encontrada ou não autorizada")

        val initialDns = targetList.dns
        val initialUsername = targetList.username
        val initialPassword = targetList.password

        if (initialDns.isBlank() || initialUsername.isBlank() || initialPassword.isBlank()) {
            return@withContext SeriesDetailsResult.Error("Credenciais da lista incompletas")
        }

        val result = xtreamSeriesClient.fetchSeriesDetails(
            dns = initialDns,
            username = initialUsername,
            password = initialPassword,
            seriesId = seriesId
        )

        val currentList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
        if (currentList == null ||
            currentList.dns != initialDns ||
            currentList.username != initialUsername ||
            currentList.password != initialPassword
        ) {
            return@withContext SeriesDetailsResult.Error("Autorização da lista foi revogada durante a consulta")
        }

        result
    }

    /**
     * Gera a URL de reprodução direta para o episódio de série e lista ativas especificadas.
     * Estrutura: <DNS>/series/<USER>/<PASS>/<EPISODE_ID>.<EXTENSION>
     * Valida se a lista existe em memória e possui status ACTIVE.
     * Retorna null se as credenciais ou parâmetros forem inválidos, malformados ou se a lista for revogada/inativa.
     */
    suspend fun getSeriesStreamPlaybackUrl(
        listId: String,
        episodeId: String,
        extension: String? = "mkv"
    ): String? = withContext(ioDispatcher) {
        if (listId.isBlank() || episodeId.isBlank()) return@withContext null

        val creds = identityStorage.getOrInitializeCredentials()
        if (creds.status != ActivationStatus.ACTIVE) {
            return@withContext null
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext null

        if (targetList.dns.isBlank() || targetList.username.isEmpty() || targetList.password.isEmpty()) {
            return@withContext null
        }

        XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password,
            episodeId = episodeId,
            extension = extension
        )
    }

    /**
     * Salva o progresso de reprodução local para um Filme VOD ou Episódio de Série.
     * Trata exceções de armazenamento sem interromper o aplicativo.
     */
    suspend fun saveContentProgress(
        listId: String,
        contentType: ProgressContentType,
        contentId: String,
        episodeId: String? = null,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    ): ContentProgressItem? = withContext(ioDispatcher) {
        if (listId.isBlank() || contentId.isBlank()) return@withContext null
        try {
            progressStorage.saveProgress(
                listId = listId,
                contentType = contentType,
                contentId = contentId,
                episodeId = episodeId,
                positionMs = positionMs,
                durationMs = durationMs,
                forceCompleted = forceCompleted,
                updatedAt = updatedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Obtém o progresso de reprodução local para a chave informada.
     */
    suspend fun getContentProgress(progressKey: String): ContentProgressItem? = withContext(ioDispatcher) {
        if (progressKey.isBlank()) return@withContext null
        try {
            progressStorage.getProgress(progressKey)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Retorna a lista de itens de progresso para a lista informada.
     */
    open suspend fun getContentProgressForList(listId: String): List<ContentProgressItem> = withContext(ioDispatcher) {
        if (listId.isBlank()) return@withContext emptyList()
        try {
            progressStorage.getProgressForList(listId)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Retorna o progresso de episódios de uma série específica.
     */
    suspend fun getSeriesProgress(listId: String, seriesId: String): List<ContentProgressItem> = withContext(ioDispatcher) {
        if (listId.isBlank() || seriesId.isBlank()) return@withContext emptyList()
        try {
            progressStorage.getSeriesProgress(listId, seriesId)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Marca ou desmarca manualmente a conclusão de um conteúdo (✓).
     */
    suspend fun markContentCompleted(
        listId: String,
        contentType: ProgressContentType,
        contentId: String,
        episodeId: String? = null,
        completed: Boolean
    ): ContentProgressItem? = withContext(ioDispatcher) {
        if (listId.isBlank() || contentId.isBlank()) return@withContext null
        try {
            progressStorage.markCompleted(
                listId = listId,
                contentType = contentType,
                contentId = contentId,
                episodeId = episodeId,
                completed = completed
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Mantido para compatibilidade.
     */
    suspend fun checkDeviceStatusOnline(): WindowsLcAdminResponse = withContext(ioDispatcher) {
        val result = checkDeviceStatusAndListsOnline()
        when (result) {
            is DeviceCheckResult.Success -> {
                WindowsLcAdminResponse.Success(
                    httpCode = 200,
                    statusString = result.activationStatus.name.lowercase(),
                    activationStatus = result.activationStatus,
                    displayMessage = result.displayMessage
                )
            }
            is DeviceCheckResult.Error -> {
                WindowsLcAdminResponse.Error(
                    httpCode = result.httpCode,
                    displayMessage = result.displayMessage,
                    isNetworkOrTimeout = result.isNetworkOrTimeout
                )
            }
        }
    }
}
