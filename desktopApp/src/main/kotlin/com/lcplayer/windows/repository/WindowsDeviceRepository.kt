package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.toSummary
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
import com.lcplayer.windows.network.XtreamLiveClient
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
 * e consulta de conteúdos de TV ao vivo na API do Xtream.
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
 *    - Expõe para a UI e ViewModel estritamente metadados seguros através de DeviceListSummary, LiveCategoriesResult e LiveStreamsResult.
 * 3. IDENTIFICAÇÃO E AUTORIZAÇÃO ESTRITA DE LISTAS:
 *    - Exige um ID não vazio estrito para consultas de conteúdo Xtream (fetchLiveCategoriesForList e fetchLiveStreamsForCategory).
 *    - Rejeita consultas se a lista não existir em memória, estiver inativa/bloqueada ou sem credenciais, sem escolher outra lista.
 *    - Pós-valida a autorização após a resposta da rede para descartar resultados caso a lista tenha sido revogada durante a requisição.
 * 4. CARREGAMENTO SOB DEMANDA:
 *    - Nenhuma chamada à API Xtream ocorre de forma automática no startup do aplicativo.
 * 5. PREFERÊNCIA DA LISTA PRINCIPAL:
 *    - Persiste somente o ID estável (String) da lista principal no disco. NUNCA armazena credenciais Xtream na preferência.
 * 6. RESILIÊNCIA E PRESERVAÇÃO DE ESTADO:
 *    - Uma falha em /device-lists não invalida nem reverte uma confirmação de ativação bem-sucedida em /device-status.
 *    - Em erros de rede ou perda de autorização, descarta as listas anteriormente carregadas da memória.
 *    - Preserva intactos no disco o Device ID e a KEY em todos os cenários de falha.
 */
class WindowsDeviceRepository(
    private val identityStorage: WindowsIdentityStorage = WindowsIdentityStorage(),
    private val apiClient: WindowsLcAdminApiClient = WindowsLcAdminApiClient(),
    private val xtreamLiveClient: XtreamLiveClient = XtreamLiveClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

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

    /**
     * Retorna o ID estável da lista principal preferida salva localmente.
     */
    fun getPrimaryListId(): String? {
        return identityStorage.getPrimaryListId()
    }

    /**
     * Salva ou limpa o ID da lista principal preferida.
     */
    fun savePrimaryListId(primaryListId: String?) {
        identityStorage.savePrimaryListId(primaryListId)
    }

    /**
     * Retorna os modelos completos das listas mantidas estritamente em memória.
     */
    fun getInMemoryLists(): List<DeviceListModel> {
        return inMemoryLists
    }

    /**
     * Retorna resumos seguros de metadados das listas (sem DNS, username e password) para exibição na UI.
     */
    fun getListSummaries(): List<DeviceListSummary> {
        return inMemoryLists.map { it.toSummary() }
    }

    /**
     * Executa a operação coordenada online:
     * 1. Consulta /api/public/device-status.
     * 2. Se e somente se o dispositivo estiver ACTIVE online, consulta /api/public/device-lists.
     * 3. Atualiza o status salvo no disco e mantém as listas ativas carregadas na memória do repositório.
     * 4. Retorna um DeviceCheckResult contendo apenas metadados e status sanitizados.
     */
    suspend fun checkDeviceStatusAndListsOnline(): DeviceCheckResult = withContext(ioDispatcher) {
        val credentials = identityStorage.getOrInitializeCredentials()

        // 1. Consulta única do status do dispositivo
        val statusResponse = apiClient.checkDeviceStatus(credentials.deviceId, credentials.key)
        val now = System.currentTimeMillis()

        when (statusResponse) {
            is WindowsLcAdminResponse.Success -> {
                // Atualiza o status local no disco de forma legítima
                identityStorage.updateStatus(statusResponse.activationStatus, now)

                if (statusResponse.activationStatus != ActivationStatus.ACTIVE) {
                    // Se não estiver ativo online, descarta qualquer lista mantida anteriormente na memória
                    inMemoryLists = emptyList()
                    return@withContext DeviceCheckResult.Success(
                        activationStatus = statusResponse.activationStatus,
                        displayMessage = statusResponse.displayMessage,
                        listSummaries = emptyList(),
                        listErrorMessage = null
                    )
                }

                // 2. Dispositivo confirmado como ACTIVE online -> Consulta as listas
                val listsResponse = apiClient.fetchDeviceLists(credentials.deviceId, credentials.key)

                when (listsResponse) {
                    is WindowsLcAdminListsResponse.Success -> {
                        // Atualiza status no disco com o status retornado em /device-lists
                        identityStorage.updateStatus(listsResponse.deviceStatus, now)

                        val summaries = if (listsResponse.deviceStatus == ActivationStatus.ACTIVE) {
                            // Armazena em memória apenas listas ativas com credenciais
                            inMemoryLists = listsResponse.lists.filter { it.status == ListStatus.ACTIVE }
                            listsResponse.lists.map { it.toSummary() }
                        } else {
                            inMemoryLists = emptyList()
                            emptyList()
                        }

                        DeviceCheckResult.Success(
                            activationStatus = listsResponse.deviceStatus,
                            displayMessage = listsResponse.displayMessage,
                            listSummaries = summaries,
                            listErrorMessage = null
                        )
                    }
                    is WindowsLcAdminListsResponse.Error -> {
                        // Falha em /device-lists: descarta listas da memória, mas PRESERVA a confirmação online e o status no disco
                        inMemoryLists = emptyList()
                        DeviceCheckResult.Success(
                            activationStatus = statusResponse.activationStatus,
                            displayMessage = statusResponse.displayMessage,
                            listSummaries = emptyList(),
                            listErrorMessage = listsResponse.displayMessage
                        )
                    }
                }
            }
            is WindowsLcAdminResponse.Error -> {
                // Falha ao consultar status online: descarta listas anteriores da memória e preserva disco intacto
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
     * Consulta as categorias de TV ao vivo da lista especificada.
     * Exige um ID de lista não vazio e valida a autorização antes e após a requisição.
     */
    suspend fun fetchLiveCategoriesForList(listId: String): LiveCategoriesResult = withContext(ioDispatcher) {
        if (listId.isBlank()) {
            return@withContext LiveCategoriesResult.AuthError("Identificador de lista não fornecido")
        }

        val targetList = inMemoryLists.firstOrNull { it.id == listId }
            ?: return@withContext LiveCategoriesResult.AuthError("Lista selecionada não encontrada ou não autorizada")

        if (targetList.status != ListStatus.ACTIVE) {
            return@withContext LiveCategoriesResult.AuthError("Lista selecionada não está ativa")
        }

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
            return@withContext LiveCategoriesResult.AuthError("Credenciais da lista incompletas")
        }

        val result = xtreamLiveClient.fetchLiveCategories(
            dns = targetList.dns,
            username = targetList.username,
            password = targetList.password
        )

        // Pós-verificação de autorização: garante que a lista continua autorizada em memória após a requisição
        val isStillAuthorized = inMemoryLists.any { it.id == listId && it.status == ListStatus.ACTIVE }
        if (!isStillAuthorized) {
            return@withContext LiveCategoriesResult.AuthError("Autorização da lista foi revogada durante a consulta")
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

        // Pós-verificação de autorização: garante que a lista continua autorizada em memória após a requisição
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

        // Pós-verificação de autorização: garante que a lista continua autorizada em memória após a requisição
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
     * Retorna null se as credenciais ou parâmetros forem inválidos ou se a lista for revogada/inativa.
     */
    suspend fun getLiveStreamPlaybackUrl(
        listId: String,
        streamId: String,
        extension: String = "m3u8"
    ): String? = withContext(ioDispatcher) {
        if (listId.isBlank() || streamId.isBlank()) return@withContext null

        val targetList = inMemoryLists.firstOrNull { it.id == listId && it.status == ListStatus.ACTIVE }
            ?: return@withContext null

        if (targetList.dns.isBlank() || targetList.username.isBlank() || targetList.password.isBlank()) {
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
