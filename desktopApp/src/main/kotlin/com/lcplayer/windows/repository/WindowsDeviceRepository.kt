package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.toSummary
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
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
 * e efetuar a verificação coordenada de status e carregamento de listas na API do LC Admin.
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
 *    - Expõe para a UI e ViewModel estritamente metadados seguros através de DeviceListSummary e DeviceCheckResult.
 * 3. PREFERÊNCIA DA LISTA PRINCIPAL:
 *    - Persiste somente o ID estável (String) da lista principal no disco. NUNCA armazena credenciais Xtream na preferência.
 * 4. RESILIÊNCIA E PRESERVAÇÃO DE ESTADO:
 *    - Uma falha em /device-lists não invalida nem reverte uma confirmação de ativação bem-sucedida em /device-status.
 *    - Em erros de rede ou perda de autorização, descarta as listas anteriormente carregadas da memória.
 *    - Preserva intactos no disco o Device ID e a KEY em todos os cenários de falha.
 */
class WindowsDeviceRepository(
    private val identityStorage: WindowsIdentityStorage = WindowsIdentityStorage(),
    private val apiClient: WindowsLcAdminApiClient = WindowsLcAdminApiClient(),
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
