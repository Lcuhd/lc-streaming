package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus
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
 * Cliente HTTP responsável pela consulta de status do dispositivo na API do LC Admin.
 *
 * Diretrizes de segurança:
 * - Não registra Device ID, KEY ou corpo completo das requisições em logs.
 * - Suporta URL base configurável para testes automatizados sem chamadas reais.
 */
class WindowsLcAdminApiClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = createDefaultOkHttpClient()
) {

    companion object {
        const val DEFAULT_BASE_URL = "https://api.lcstreaming.com.br"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun createDefaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    private val statusEndpointUrl = "${baseUrl.trimEnd('/')}/api/public/device-status"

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
}
