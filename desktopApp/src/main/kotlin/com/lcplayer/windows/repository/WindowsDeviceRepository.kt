package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repositório responsável por gerenciar a identidade persistente do dispositivo no Windows
 * e efetuar a verificação do status online na API do LC Admin.
 *
 * Diretrizes de arquitetura:
 * 1. PERSISTÊNCIA E ATUALIZAÇÃO SEGURA:
 *    - Atualiza o status local no arquivo identity.json APENAS em respostas válidas de sucesso da API.
 *    - Preserva intactos Device ID, KEY e timestamp de criação.
 * 2. RESILIÊNCIA EM FALHAS DE REDE/HTTP:
 *    - Em erros de conexão, timeouts, HTTP 4xx, 5xx ou respostas malformadas, o último status conhecido no disco NÃO é sobrescrito.
 * 3. EXECUÇÃO ASSÍNCRONA:
 *    - Chamadas de I/O de disco e rede rodam no ioDispatcher (Dispatchers.IO por padrão).
 * 4. PRIVACIDADE E SEGURANÇA:
 *    - Não registra credenciais, chaves ou conteúdos sensíveis em logs.
 */
class WindowsDeviceRepository(
    private val identityStorage: WindowsIdentityStorage = WindowsIdentityStorage(),
    private val apiClient: WindowsLcAdminApiClient = WindowsLcAdminApiClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    /**
     * Retorna as credenciais persistidas locais.
     * Reutiliza a identidade existente e NUNCA gera novas credenciais se já existir uma identidade válida no disco.
     */
    suspend fun getDeviceCredentials(): DeviceCredentials = withContext(ioDispatcher) {
        identityStorage.getOrInitializeCredentials()
    }

    /**
     * Efetua a consulta online do status do dispositivo na API do LC Admin.
     *
     * Em respostas com sucesso da API, atualiza o status salvo no disco mantendo Device ID, KEY e createdAt intactos.
     * Em erros de rede ou respostas inválidas, preserva o status salvo sem alterar o disco.
     */
    suspend fun checkDeviceStatusOnline(): WindowsLcAdminResponse = withContext(ioDispatcher) {
        val credentials = identityStorage.getOrInitializeCredentials()
        val response = apiClient.checkDeviceStatus(credentials.deviceId, credentials.key)

        val now = System.currentTimeMillis()

        when (response) {
            is WindowsLcAdminResponse.Success -> {
                identityStorage.updateStatus(
                    status = response.activationStatus,
                    lastCheckedAt = now
                )
            }
            is WindowsLcAdminResponse.Error -> {
                // Em falhas de conexão/HTTP, preserva o último status local gravado no disco
            }
        }

        response
    }
}
