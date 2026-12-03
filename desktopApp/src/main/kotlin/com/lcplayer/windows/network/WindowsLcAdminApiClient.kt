package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.formatExpiresAt
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP responsável pela consulta de status e listas do dispositivo na API do LC Admin.
 *
 * Diretrizes de segurança:
 * - Não registra Device ID, KEY, credenciais de listas ou corpo completo das requisições em logs.
 * - Suporta URL base configurável para testes automatizados sem chamadas reais ao servidor.
 */
class WindowsLcAdminApiClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = createDefaultOkHttpClient()
) {

    companion object {
        const val DEFAULT_BASE_URL = "https://api.lcstreaming.com.br"
        const val PAIRING_BASE_URL = "https://painel.lcstreaming.com.br"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun createDefaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        private fun getSupabaseKey(): String? {
            val key = System.getenv("SUPABASE_PUBLISHABLE_KEY")
                ?: System.getProperty("supabase.publishable.key")
            return key?.trim()?.takeIf { it.isNotBlank() }
        }
    }

    private val pairingClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val statusEndpointUrl = "${baseUrl.trimEnd('/')}/api/public/device-status"
    private val listsEndpointUrl = "${baseUrl.trimEnd('/')}/api/public/device-lists"
    private val pairingEndpointUrl = if (baseUrl != DEFAULT_BASE_URL) {
        "${baseUrl.trimEnd('/')}/api/public/pairing-token"
    } else {
        "$PAIRING_BASE_URL/api/public/pairing-token"
    }

    /**
     * Efetua a requisição POST para consultar o status atual do dispositivo.
     */
    fun checkDeviceStatus(deviceId: String, key: String): WindowsLcAdminResponse {
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("key", key)
        }.toString()

        val request = Request.Builder()
            .url(statusEndpointUrl)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val httpCode = response.code
                val bodyString = response.body?.string().orEmpty()

                when (httpCode) {
                    200 -> parseHttp200Response(httpCode, bodyString)
                    400 -> WindowsLcAdminResponse.Error(
                        httpCode = 400,
                        displayMessage = "Erro na verificação"
                    )
                    401 -> WindowsLcAdminResponse.Error(
                        httpCode = 401,
                        displayMessage = "Erro de autorização"
                    )
                    429 -> WindowsLcAdminResponse.Error(
                        httpCode = 429,
                        displayMessage = "Muitas tentativas. Tente novamente."
                    )
                    503 -> WindowsLcAdminResponse.Error(
                        httpCode = 503,
                        displayMessage = "Serviço temporariamente indisponível"
                    )
                    else -> WindowsLcAdminResponse.Error(
                        httpCode = httpCode,
                        displayMessage = "Erro no servidor (HTTP $httpCode)"
                    )
                }
            }
        } catch (e: SocketTimeoutException) {
            WindowsLcAdminResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: UnknownHostException) {
            WindowsLcAdminResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: IOException) {
            WindowsLcAdminResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: Exception) {
            WindowsLcAdminResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        }
    }

    /**
     * Consulta as listas vinculadas ao dispositivo no endpoint /device-lists.
     */
    fun fetchDeviceLists(deviceId: String, key: String): WindowsLcAdminListsResponse {
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("key", key)
        }.toString()

        val request = Request.Builder()
            .url(listsEndpointUrl)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val httpCode = response.code
                val bodyString = response.body?.string().orEmpty()

                when (httpCode) {
                    200 -> parseListsHttp200Response(httpCode, bodyString)
                    400 -> WindowsLcAdminListsResponse.Error(
                        httpCode = 400,
                        displayMessage = "Erro ao carregar listas"
                    )
                    401 -> WindowsLcAdminListsResponse.Error(
                        httpCode = 401,
                        displayMessage = "Erro de conexão"
                    )
                    429 -> WindowsLcAdminListsResponse.Error(
                        httpCode = 429,
                        displayMessage = "Muitas tentativas. Tente novamente em alguns instantes."
                    )
                    503 -> WindowsLcAdminListsResponse.Error(
                        httpCode = 503,
                        displayMessage = "Serviço temporariamente indisponível"
                    )
                    else -> WindowsLcAdminListsResponse.Error(
                        httpCode = httpCode,
                        displayMessage = "Erro ao carregar listas (HTTP $httpCode)"
                    )
                }
            }
        } catch (e: SocketTimeoutException) {
            WindowsLcAdminListsResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: UnknownHostException) {
            WindowsLcAdminListsResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: IOException) {
            WindowsLcAdminListsResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        } catch (e: Exception) {
            WindowsLcAdminListsResponse.Error(
                httpCode = null,
                displayMessage = "Erro de conexão",
                isNetworkOrTimeout = true,
                technicalException = e
            )
        }
    }

    private fun parseHttp200Response(httpCode: Int, bodyString: String): WindowsLcAdminResponse {
        val parsedJson = try {
            JSONObject(bodyString)
        } catch (e: JSONException) {
            return WindowsLcAdminResponse.Error(
                httpCode = httpCode,
                displayMessage = "Resposta do servidor inválida",
                technicalException = e
            )
        }

        val statusRaw = parsedJson.optString("status", "").trim().lowercase()

        val activationStatus = when (statusRaw) {
            "active", "ativo" -> ActivationStatus.ACTIVE
            "pending", "not_registered", "waiting", "aguardando" -> ActivationStatus.WAITING_ACTIVATION
            "blocked", "bloqueado" -> ActivationStatus.BLOCKED
            "expired", "vencido" -> ActivationStatus.EXPIRED
            else -> ActivationStatus.WAITING_ACTIVATION
        }

        val displayMsg = when (activationStatus) {
            ActivationStatus.ACTIVE -> "Dispositivo ativado"
            ActivationStatus.BLOCKED -> "Dispositivo bloqueado"
            ActivationStatus.EXPIRED -> "Acesso vencido"
            else -> "Aguardando ativação"
        }

        return WindowsLcAdminResponse.Success(
            httpCode = httpCode,
            statusString = statusRaw,
            activationStatus = activationStatus,
            displayMessage = displayMsg
        )
    }

    private fun parseListsHttp200Response(httpCode: Int, bodyString: String): WindowsLcAdminListsResponse {
        val parsedJson = try {
            JSONObject(bodyString)
        } catch (e: JSONException) {
            return WindowsLcAdminListsResponse.Error(
                httpCode = httpCode,
                displayMessage = "Erro ao carregar listas",
                technicalException = e
            )
        }

        // Valida que o campo 'lists' está presente, não é nulo e é um JSONArray válido
        if (!parsedJson.has("lists") || parsedJson.isNull("lists")) {
            return WindowsLcAdminListsResponse.Error(
                httpCode = httpCode,
                displayMessage = "Erro ao carregar listas"
            )
        }

        val listsArray = try {
            parsedJson.getJSONArray("lists")
        } catch (e: JSONException) {
            return WindowsLcAdminListsResponse.Error(
                httpCode = httpCode,
                displayMessage = "Erro ao carregar listas",
                technicalException = e
            )
        }

        val rawStatus = parsedJson.optString("status", "").trim().lowercase()

        val deviceStatus = when (rawStatus) {
            "active", "ativo", "ok", "success", "1" -> ActivationStatus.ACTIVE
            "blocked", "bloqueado" -> ActivationStatus.BLOCKED
            "expired", "vencido" -> ActivationStatus.EXPIRED
            else -> ActivationStatus.WAITING_ACTIVATION
        }

        val parsedLists = mutableListOf<DeviceListModel>()

        for (i in 0 until listsArray.length()) {
            val itemObj = try {
                listsArray.getJSONObject(i)
            } catch (e: JSONException) {
                // Elemento do array 'lists' não é um JSONObject válido -> Resposta estruturalmente inválida
                return WindowsLcAdminListsResponse.Error(
                    httpCode = httpCode,
                    displayMessage = "Erro ao carregar listas",
                    technicalException = e
                )
            }

            // Exige que o ID da lista esteja presente, não nulo e não em branco
            if (!itemObj.has("id") || itemObj.isNull("id")) {
                return WindowsLcAdminListsResponse.Error(
                    httpCode = httpCode,
                    displayMessage = "Erro ao carregar listas"
                )
            }

            val id = try {
                itemObj.getString("id").trim()
            } catch (e: JSONException) {
                return WindowsLcAdminListsResponse.Error(
                    httpCode = httpCode,
                    displayMessage = "Erro ao carregar listas",
                    technicalException = e
                )
            }

            if (id.isBlank()) {
                return WindowsLcAdminListsResponse.Error(
                    httpCode = httpCode,
                    displayMessage = "Erro ao carregar listas"
                )
            }

            val title = itemObj.optString("title", "Lista ${i + 1}")
            val sourceName = itemObj.optString("source_name", "Servidor")
            val dns = itemObj.optString("dns", "")
            val username = itemObj.optString("username", "")
            val password = itemObj.optString("password", "")

            val itemStatusRaw = if (itemObj.has("status") && !itemObj.isNull("status")) {
                itemObj.optString("status", "active")
            } else {
                "active"
            }

            val expiresAt = if (itemObj.isNull("expires_at")) null else itemObj.optString("expires_at", null)
            val displayOrder = itemObj.optInt("display_order", i + 1)

            parsedLists.add(
                DeviceListModel(
                    id = id,
                    title = title,
                    sourceName = sourceName,
                    dns = dns,
                    username = username,
                    password = password,
                    status = ListStatus.fromString(itemStatusRaw),
                    rawStatus = itemStatusRaw,
                    expiresAt = expiresAt,
                    formattedExpiration = formatExpiresAt(expiresAt),
                    displayOrder = displayOrder
                )
            )
        }

        val sortedLists = parsedLists.sortedBy { it.displayOrder }

        val displayMsg = when (deviceStatus) {
            ActivationStatus.ACTIVE -> if (sortedLists.isEmpty()) "Nenhuma lista configurada" else "Listas carregadas com sucesso"
            ActivationStatus.BLOCKED -> "Dispositivo bloqueado"
            ActivationStatus.EXPIRED -> "Acesso vencido"
            else -> "Aguardando ativação"
        }

        return WindowsLcAdminListsResponse.Success(
            httpCode = httpCode,
            rawStatus = rawStatus,
            deviceStatus = deviceStatus,
            lists = sortedLists,
            displayMessage = displayMsg
        )
    }

    fun requestPairingToken(deviceId: String, key: String, installId: String): PairingTokenResponse {
        val apiKey = getSupabaseKey()
            ?: return PairingTokenResponse.Error(null, "Chave pública do Supabase (SUPABASE_PUBLISHABLE_KEY) não configurada.")

        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("key", key)
            put("platform", "windows")
            put("install_id", installId)
            put("request_id", java.util.UUID.randomUUID().toString())
        }.toString()

        val request = Request.Builder()
            .url(pairingEndpointUrl)
            .addHeader("Content-Type", "application/json")
            .addHeader("apikey", apiKey)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            pairingClient.newCall(request).execute().use { response ->
                val httpCode = response.code
                val bodyString = response.body?.string().orEmpty()
                if (httpCode == 200) {
                    val json = JSONObject(bodyString)
                    val status = json.optString("status")
                    if (status != "ok") {
                        return@use PairingTokenResponse.Error(200, "Status de pareamento inválido: $status")
                    }
                    val url = json.optString("pairing_url")
                    if (!url.startsWith("https://painel.lcstreaming.com.br/parear#t=")) {
                        return@use PairingTokenResponse.Error(200, "URL de pareamento inválida")
                    }
                    val code = json.optString("code")
                    if (code.length != 6) {
                        return@use PairingTokenResponse.Error(200, "Código de pareamento inválido (esperado 6 caracteres)")
                    }
                    val expiresAtStr = json.optString("expires_at")
                    val expiresAtMillis = parseExpiresAt(expiresAtStr)
                    if (expiresAtMillis <= System.currentTimeMillis()) {
                        return@use PairingTokenResponse.Error(200, "Token de pareamento expirado ou data inválida")
                    }

                    PairingTokenResponse.Success(PairingTokenResult(url, code, expiresAtMillis))
                } else {
                    val errorMsg = try {
                        val errJson = JSONObject(bodyString)
                        errJson.optString("error").takeIf { it.isNotBlank() }
                    } catch (_: Exception) {
                        null
                    }
                    val displayMsg = errorMsg ?: "Erro ao gerar QR Code (HTTP $httpCode)"
                    PairingTokenResponse.Error(httpCode, displayMsg)
                }
            }
        } catch (_: Exception) {
            PairingTokenResponse.Error(null, "Erro de conexão ao gerar QR Code")
        }
    }

    private fun parseExpiresAt(expiresAtStr: String?): Long {
        if (expiresAtStr.isNullOrBlank()) return 0L
        return try {
            java.time.Instant.parse(expiresAtStr).toEpochMilli()
        } catch (_: Exception) {
            try {
                java.time.OffsetDateTime.parse(expiresAtStr).toInstant().toEpochMilli()
            } catch (_: Exception) {
                0L
            }
        }
    }
}

data class PairingTokenResult(
    val pairingUrl: String,
    val code: String,
    val expiresAtMillis: Long
)

sealed class PairingTokenResponse {
    data class Success(val result: PairingTokenResult) : PairingTokenResponse()
    data class Error(val httpCode: Int?, val displayMessage: String) : PairingTokenResponse()
}
