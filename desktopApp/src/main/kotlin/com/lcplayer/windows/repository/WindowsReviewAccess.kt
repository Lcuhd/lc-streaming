package com.lcplayer.windows.repository

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.toSummary
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sessao provisoria. Nao usa a identidade, o cache ou os arquivos do aparelho. */
internal class WindowsReviewSession internal constructor(lists: List<DeviceListModel>) : AutoCloseable {
    private val lock = Any()
    private var authorizedLists: List<DeviceListModel> = lists.toList()
    private var closed = false

    fun listSummaries(): List<DeviceListSummary> = synchronized(lock) {
        authorizedLists.map { it.toSummary() }
    }

    // Restrito a camada de dados; nunca enviar o modelo completo para a UI.
    internal fun authorizedList(listId: String): DeviceListModel? = synchronized(lock) {
        if (closed) null else authorizedLists.singleOrNull { it.id == listId }
    }

    override fun close() = synchronized(lock) {
        closed = true
        authorizedLists = emptyList()
    }
}

internal sealed class WindowsReviewAccessResult {
    class Granted(val session: WindowsReviewSession) : WindowsReviewAccessResult()
    data class Rejected(val displayMessage: String) : WindowsReviewAccessResult()
}

/** Consultas somente de autenticacao; nenhum acesso a armazenamento local. */
internal class WindowsReviewAuthenticator(
    private val checkStatus: (String, String) -> WindowsLcAdminResponse,
    private val fetchLists: (String, String) -> WindowsLcAdminListsResponse,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(apiClient: WindowsLcAdminApiClient = WindowsLcAdminApiClient(),
                ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : this(
        apiClient::checkDeviceStatus, apiClient::fetchDeviceLists, ioDispatcher
    )

    suspend fun authenticate(deviceId: String, key: String): WindowsReviewAccessResult {
        val id = deviceId.trim()
        val secret = key.trim()
        if (id.isBlank() || secret.isBlank()) {
            return WindowsReviewAccessResult.Rejected("Informe Device ID e KEY.")
        }
        return withContext(ioDispatcher) {
            try {
                val status = checkStatus(id, secret)
                if (status !is WindowsLcAdminResponse.Success || status.activationStatus != ActivationStatus.ACTIVE) {
                    return@withContext WindowsReviewAccessResult.Rejected("Credenciais de avaliacao invalidas, dispositivo inativo ou verificacao indisponivel.")
                }
                val response = fetchLists(id, secret)
                if (response !is WindowsLcAdminListsResponse.Success || response.deviceStatus != ActivationStatus.ACTIVE) {
                    return@withContext WindowsReviewAccessResult.Rejected("Nao foi possivel acessar as listas autorizadas.")
                }
                val authorized = response.lists.groupBy { it.id }.values.mapNotNull { group ->
                    group.singleOrNull()?.takeIf {
                        it.status == ListStatus.ACTIVE && it.id.isNotBlank() &&
                            it.dns.isNotBlank() && it.username.isNotBlank() && it.password.isNotBlank()
                    }
                }
                if (authorized.isEmpty()) {
                    return@withContext WindowsReviewAccessResult.Rejected("Nenhuma lista ativa e autorizada para avaliacao.")
                }
                WindowsReviewAccessResult.Granted(WindowsReviewSession(authorized))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Nao propagar mensagens tecnicas que possam conter dados sensiveis.
                WindowsReviewAccessResult.Rejected("Erro de conexao no acesso de avaliacao.")
            }
        }
    }
}
