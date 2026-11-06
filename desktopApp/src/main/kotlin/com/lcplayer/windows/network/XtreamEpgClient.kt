package com.lcplayer.windows.network

import com.lcplayer.windows.model.EpgProgram
import com.lcplayer.windows.model.ShortEpgFetchResult
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP seguro em Kotlin/JVM para consulta do EPG curto (get_short_epg) de um canal de TV no Xtream Codes.
 *
 * Diretrizes de Segurança e Resiliência:
 * 1. ISOLAMENTO DE CREDENCIAIS:
 *    - NUNCA registra em logs ou mensagens de erro/exceção senhas, nomes de usuário ou URLs completas com tokens.
 * 2. COMPATIBILIDADE DE DADOS:
 *    - Suporta respostas com raiz 'epg_listings' ou Array JSON direto.
 *    - Decodifica automaticamente textos de título e descrição em Base64 retornados por alguns servidores Xtream.
 *    - Converte timestamps Unix e datas para a hora local (HH:mm) do sistema operando no Windows.
 */
class XtreamEpgClient(
    private val client: OkHttpClient = createDefaultOkHttpClient()
) {

    companion object {
        private fun createDefaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        /**
         * Constrói a URL para a requisição get_short_epg no padrão Xtream Codes.
         * Retorna null se qualquer parâmetro obrigatório for em branco ou se o DNS for malformado.
         */
        fun buildShortEpgUrl(
            dns: String,
            username: String,
            password: String,
            streamId: String,
            limit: Int = 2
        ): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty() || streamId.isBlank()) {
                return null
            }

            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") {
                return null
            }

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_short_epg")
                    .addQueryParameter("stream_id", streamId.trim())
                    .addQueryParameter("limit", limit.toString())
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Decodifica Base64 se a string for um texto codificado em Base64 válido.
         * Retorna o texto original caso não seja Base64 ou se a decodificação falhar.
         */
        fun decodeBase64IfNeeded(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val trimmed = raw.trim()
            if (trimmed.length >= 4 && trimmed.length % 4 == 0 && !trimmed.contains(" ") && trimmed.matches(Regex("^[A-Za-z0-9+/=]+$"))) {
                try {
                    val bytes = Base64.getDecoder().decode(trimmed)
                    val decoded = String(bytes, Charsets.UTF_8).trim()
                    if (decoded.isNotBlank() && decoded.all { it >= ' ' || it == '\n' || it == '\r' || it == '\t' }) {
                        return decoded
                    }
                } catch (_: Exception) {
                }
            }
            return trimmed
        }

        /**
         * Formata um Unix Timestamp (em segundos UTC) para o fuso horário local do aparelho (ex: "14:30").
         */
        fun formatTimestampToLocalTime(timestampSeconds: Long?): String? {
            if (timestampSeconds == null || timestampSeconds <= 0) return null
            return try {
                val date = Date(timestampSeconds * 1000L)
                val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
                sdf.timeZone = TimeZone.getDefault()
                sdf.format(date)
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Converte strings de data no formato do servidor (incluindo datas UTC terminadas em Z) para o fuso/horário local "HH:mm".
         */
        fun parseServerDateToLocalTime(rawDate: String?): String? {
            if (rawDate.isNullOrBlank()) return null
            val trimmed = rawDate.trim()

            val formatsWithTz = listOf(
                Pair("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "UTC"),
                Pair("yyyy-MM-dd'T'HH:mm:ss'Z'", "UTC"),
                Pair("yyyy-MM-dd'T'HH:mm:ssZ", "UTC"),
                Pair("yyyy-MM-dd HH:mm:ss Z", "UTC"),
                Pair("yyyy-MM-dd HH:mm:ss", "UTC"),
                Pair("yyyy-MM-dd'T'HH:mm:ss", "UTC")
            )

            for ((fmt, tzId) in formatsWithTz) {
                try {
                    val sdf = SimpleDateFormat(fmt, Locale.US)
                    sdf.timeZone = TimeZone.getTimeZone(tzId)
                    val parsedDate = sdf.parse(trimmed)
                    if (parsedDate != null) {
                        val outSdf = SimpleDateFormat("HH:mm", Locale.getDefault())
                        outSdf.timeZone = TimeZone.getDefault()
                        return outSdf.format(parsedDate)
                    }
                } catch (_: Exception) {
                }
            }

            return null
        }

        /**
         * Extrai exclusivamente o host do DNS para logs seguros, sem incluir credenciais ou caminhos.
         */
        fun extractSafeHost(dns: String): String {
            return try {
                dns.trim()
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .substringBefore("/")
                    .substringBefore(":")
            } catch (_: Exception) {
                "servidor"
            }
        }
    }

    /**
     * Consulta o EPG curto (get_short_epg) para o canal especificado.
     */
    fun fetchShortEpg(
        dns: String,
        username: String,
        password: String,
        streamId: String
    ): ShortEpgFetchResult {
        if (dns.isBlank() || username.isEmpty() || password.isEmpty() || streamId.isBlank()) {
            return ShortEpgFetchResult.Error(streamId, "Parâmetros inválidos para consulta de EPG")
        }

        val requestUrl = buildShortEpgUrl(dns, username, password, streamId)
            ?: return ShortEpgFetchResult.Error(streamId, "Endereço do servidor ou parâmetros da requisição inválidos")

        val request = try {
            Request.Builder()
                .url(requestUrl)
                .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
                .get()
                .build()
        } catch (_: Exception) {
            return ShortEpgFetchResult.Error(streamId, "Endereço do servidor ou parâmetros da requisição inválidos")
        }

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return ShortEpgFetchResult.Error(streamId, "Autenticação recusada pelo servidor do provedor")
                    }
                    return ShortEpgFetchResult.Error(streamId, "Servidor do provedor retornou erro HTTP ${response.code}")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                parseEpgJson(bodyStr, streamId)
            }
        } catch (_: SocketTimeoutException) {
            ShortEpgFetchResult.Error(streamId, "Tempo limite de conexão excedido ao consultar EPG")
        } catch (_: IOException) {
            ShortEpgFetchResult.Error(streamId, "Erro de conexão ao consultar EPG no servidor")
        } catch (_: JSONException) {
            ShortEpgFetchResult.Error(streamId, "Resposta de EPG malformada retornada pelo servidor")
        } catch (_: Exception) {
            ShortEpgFetchResult.Error(streamId, "Erro inesperado ao processar EPG")
        }
    }

    private fun parseEpgJson(rawBody: String, streamId: String): ShortEpgFetchResult {
        if (rawBody.isBlank()) {
            return ShortEpgFetchResult.Success(streamId, currentProgram = null, nextProgram = null)
        }

        val programs = mutableListOf<EpgProgram>()

        try {
            var listingsArray: JSONArray? = null

            if (rawBody.startsWith("{")) {
                val rootObj = JSONObject(rawBody)
                if (rootObj.has("epg_listings")) {
                    listingsArray = rootObj.optJSONArray("epg_listings")
                }
            } else if (rawBody.startsWith("[")) {
                listingsArray = JSONArray(rawBody)
            } else {
                return ShortEpgFetchResult.Error(streamId, "Formato EPG não reconhecido pelo servidor")
            }

            if (listingsArray != null && listingsArray.length() > 0) {
                for (i in 0 until listingsArray.length()) {
                    val itemObj = listingsArray.optJSONObject(i) ?: continue
                    val program = parseSingleEpgItem(itemObj)
                    if (program != null) {
                        programs.add(program)
                    }
                }
            }
        } catch (_: Exception) {
            return ShortEpgFetchResult.Error(streamId, "Resposta de EPG malformada retornada pelo servidor")
        }

        if (programs.isEmpty()) {
            return ShortEpgFetchResult.Success(streamId, currentProgram = null, nextProgram = null)
        }

        val currentProgram = programs.firstOrNull { it.isNowPlaying } ?: programs.firstOrNull()
        val nextProgram = if (programs.size > 1) {
            if (currentProgram == programs[0]) programs[1] else programs[0]
        } else null

        return ShortEpgFetchResult.Success(
            streamId = streamId,
            currentProgram = currentProgram,
            nextProgram = nextProgram
        )
    }

    private fun parseSingleEpgItem(obj: JSONObject): EpgProgram? {
        val rawTitle = obj.optString("title").ifBlank { obj.optString("name") }
        val decodedTitle = decodeBase64IfNeeded(rawTitle)
        if (decodedTitle.isBlank()) return null

        val rawDesc = obj.optString("description").ifBlank { obj.optString("desc") }
        val decodedDesc = decodeBase64IfNeeded(rawDesc).ifBlank { null }

        val id = obj.optString("id").ifBlank { obj.optString("epg_id") }.ifBlank { null }

        val startTs = parseLongOpt(obj, "start_timestamp")
        val stopTs = parseLongOpt(obj, "stop_timestamp") ?: parseLongOpt(obj, "end_timestamp")

        val nowTsSeconds = System.currentTimeMillis() / 1000L
        val isNowPlaying = when {
            obj.has("now_playing") -> obj.optInt("now_playing", 0) == 1 || obj.optBoolean("now_playing", false)
            startTs != null && stopTs != null -> nowTsSeconds in startTs..stopTs
            else -> false
        }

        val startTimeFormatted = formatTimestampToLocalTime(startTs)
            ?: parseServerDateToLocalTime(obj.optString("start"))

        val endTimeFormatted = formatTimestampToLocalTime(stopTs)
            ?: parseServerDateToLocalTime(obj.optString("end").ifBlank { obj.optString("stop") })

        return EpgProgram(
            id = id,
            title = decodedTitle,
            description = decodedDesc,
            startTimeFormatted = startTimeFormatted,
            endTimeFormatted = endTimeFormatted,
            startTimestamp = startTs,
            endTimestamp = stopTs,
            isNowPlaying = isNowPlaying
        )
    }

    private fun parseLongOpt(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return try {
            val strVal = obj.optString(key).trim()
            strVal.toLongOrNull()
        } catch (_: Exception) {
            null
        }
    }
}
