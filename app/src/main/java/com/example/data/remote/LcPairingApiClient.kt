package com.example.data.remote

import com.example.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class PairingTokenResult {
    data class Success(
        val pairingUrl: String,
        val code: String,
        val expiresAt: String
    ) : PairingTokenResult()

    data class Error(
        val httpCode: Int?,
        val errorCode: String,
        val networkError: Boolean = false
    ) : PairingTokenResult()
}

enum class PairingDeviceStatus {
    NOT_REGISTERED,
    PENDING,
    ACTIVE,
    EXPIRED,
    BLOCKED
}

sealed class PairingStatusResult {
    data class Success(
        val status: PairingDeviceStatus
    ) : PairingStatusResult()

    data class Error(
        val httpCode: Int?,
        val errorCode: String,
        val networkError: Boolean = false
    ) : PairingStatusResult()
}

/**
 * Cliente isolado para o pareamento QR Code do LC Player.
 *
 * Nao substitui o cliente de ativacao manual.
 * As chamadas sao sincronas e devem ocorrer fora da thread principal.
 */
class LcPairingApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build(),
    private val baseUrl: String = DEFAULT_BASE_URL
) {

    companion object {
        private const val DEFAULT_BASE_URL = "https://painel.lcstreaming.com.br"

        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    fun requestPairingToken(
        deviceId: String,
        key: String,
        platform: String,
        installId: String,
        requestId: String? = null
    ): PairingTokenResult {
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("key", key)
            put("platform", platform)
            put("install_id", installId)

            if (!requestId.isNullOrBlank()) {
                put("request_id", requestId)
            }
        }

        val result = postJson("$baseUrl/api/public/pairing-token", payload)

        if (result.error != null) {
            return PairingTokenResult.Error(
                httpCode = result.httpCode,
                errorCode = result.error,
                networkError = result.networkError
            )
        }

        return try {
            val json = JSONObject(result.body.orEmpty())

            val url = json.getString("pairing_url")
            val code = json.getString("code")
            val expiresAt = json.getString("expires_at")

            if (json.optString("status") != "ok" ||
                !url.startsWith("$DEFAULT_BASE_URL/parear#t=") ||
                code.length != 6 ||
                expiresAt.isBlank()
            ) {
                PairingTokenResult.Error(result.httpCode, "invalid_response")
            } else {
                PairingTokenResult.Success(url, code, expiresAt)
            }
        } catch (_: Exception) {
            PairingTokenResult.Error(result.httpCode, "invalid_response")
        }
    }

    fun checkPairingDeviceStatus(
        deviceId: String,
        key: String
    ): PairingStatusResult {
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("key", key)
        }

        val result = postJson("$baseUrl/api/public/device-status", payload)

        if (result.error != null) {
            return PairingStatusResult.Error(
                httpCode = result.httpCode,
                errorCode = result.error,
                networkError = result.networkError
            )
        }

        return try {
            val status = when (
                JSONObject(result.body.orEmpty()).getString("status")
            ) {
                "not_registered" -> PairingDeviceStatus.NOT_REGISTERED
                "pending" -> PairingDeviceStatus.PENDING
                "active" -> PairingDeviceStatus.ACTIVE
                "expired" -> PairingDeviceStatus.EXPIRED
                "blocked" -> PairingDeviceStatus.BLOCKED
                else -> return PairingStatusResult.Error(
                    result.httpCode,
                    "unknown_status"
                )
            }

            PairingStatusResult.Success(status)
        } catch (_: Exception) {
            PairingStatusResult.Error(result.httpCode, "invalid_response")
        }
    }

    private data class HttpResult(
        val httpCode: Int?,
        val body: String?,
        val error: String? = null,
        val networkError: Boolean = false
    )

    private fun postJson(
        url: String,
        payload: JSONObject
    ): HttpResult {
        val apiKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

        if (apiKey.isBlank()) {
            return HttpResult(null, null, "missing_api_key")
        }

        val body = payload.toString()

        if (body.toByteArray(Charsets.UTF_8).size > 2048) {
            return HttpResult(null, null, "payload_too_large")
        }

        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("apikey", apiKey)
            .post(body.toRequestBody(JSON_TYPE))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()

                if (!response.isSuccessful) {
                    val errorCode = try {
                        JSONObject(responseBody).optString(
                            "error",
                            "http_error"
                        )
                    } catch (_: Exception) {
                        "http_error"
                    }

                    HttpResult(
                        httpCode = response.code,
                        body = null,
                        error = errorCode
                    )
                } else {
                    HttpResult(
                        httpCode = response.code,
                        body = responseBody
                    )
                }
            }
        } catch (_: IOException) {
            HttpResult(
                httpCode = null,
                body = null,
                error = "network_error",
                networkError = true
            )
        }
    }
}