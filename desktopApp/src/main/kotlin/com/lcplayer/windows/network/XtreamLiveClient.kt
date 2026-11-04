package com.lcplayer.windows.network

import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamChannelSummary
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.XtreamCategorySummary
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP seguro em Kotlin/JVM para consulta de categorias e canais de TV ao vivo em servidores Xtream Codes.
 *
 * Diretrizes estritas de segurança:
 * 1. ISOLAMENTO DE CREDENCIAIS:
 *    - NUNCA registra em logs ou mensagens de erro/exceção senhas, nomes de usuário ou a URL completa com parâmetros.
 *    - Extrai e registra exclusivamente o host seguro (domínio/IP) para diagnósticos técnicos.
 * 2. COMPATIBILIDADE E RESILIÊNCIA XTREAM:
 *    - Tenta consulta direta por category_id e aplica filtragem local.
 *    - Caso a consulta direta retorne vazia ou sem correspondências da categoria solicitada, executa o fallback geral em 'get_live_streams' e filtra localmente por category_id.
 * 3. PRESERVAÇÃO DE ESTADOS DE ERRO DE REDE:
 *    - Falhas de conexão, timeouts e erros HTTP de rede no fallback NUNCA são transformados em 'Success(emptyList())'.
 * 4. PARSING E CONSTRUÇÃO SEGURA DE URLS:
 *    - Protege a construção de URLs e objetos Request contra exceções não tratadas por URLs malformadas.
 */
class XtreamLiveClient(
    private val client: OkHttpClient = createDefaultOkHttpClient()
) {

    companion object {
        private fun createDefaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        /**
         * Constrói a URL para a consulta de categorias no padrão Xtream Codes.
         */
        fun buildCategoryUrl(
            dns: String,
            username: String,
            password: String,
            action: String = "get_live_categories"
        ): String {
            val cleanDns = dns.trim().trimEnd('/')
            val encodedUser = URLEncoder.encode(username.trim(), "UTF-8")
            val encodedPass = URLEncoder.encode(password.trim(), "UTF-8")
            return "$cleanDns/player_api.php?username=$encodedUser&password=$encodedPass&action=$action"
        }

        /**
         * Constrói a URL para consulta de canais ao vivo (com category_id opcional).
         */
        fun buildLiveStreamsUrl(
            dns: String,
            username: String,
            password: String,
            categoryId: String? = null
        ): String {
            val cleanDns = dns.trim().trimEnd('/')
            val encodedUser = URLEncoder.encode(username.trim(), "UTF-8")
            val encodedPass = URLEncoder.encode(password.trim(), "UTF-8")
            val base = "$cleanDns/player_api.php?username=$encodedUser&password=$encodedPass&action=get_live_streams"
            return if (!categoryId.isNullOrBlank()) {
                val encodedCat = URLEncoder.encode(categoryId.trim(), "UTF-8")
                "$base&category_id=$encodedCat"
            } else {
                base
            }
        }

        /**
         * Constrói a URL de reprodução direta de um canal de TV ao vivo no padrão Xtream Codes utilizando HttpUrl.Builder.
         * Formato: $cleanDns/live/$username/$password/$cleanStreamId.$ext
         * - Rejeita endereços-base malformados ou esquemas não HTTP/HTTPS.
         * - Valida extensões suportadas ("m3u8", "ts" ou "").
         * - Preserva credenciais sem remoção de espaços secretos.
         * - Garante codificação de caminho usando %20 para espaços em vez de +.
         * Retorna null se qualquer parâmetro for inválido ou malformado.
         */
        fun buildLiveStreamPlaybackUrl(
            dns: String,
            username: String,
            password: String,
            streamId: String,
            extension: String
        ): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty()) {
                return null
            }

            val cleanStreamId = streamId.trim()
            if (cleanStreamId.isBlank()) {
                return null
            }

            // Valida estritamente a extensão de vídeo (aceita apenas "m3u8", "ts" ou "")
            val cleanExt = extension.trim().lowercase().removePrefix(".")
            if (cleanExt.isNotEmpty() && cleanExt != "m3u8" && cleanExt != "ts") {
                return null
            }

            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null

            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") {
                return null
            }

            val streamSegment = if (cleanExt.isNotEmpty()) "$cleanStreamId.$cleanExt" else cleanStreamId

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("live")
                    .addPathSegment(username)
                    .addPathSegment(password)
                    .addPathSegment(streamSegment)
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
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
     * Consulta as categorias de TV ao vivo no endpoint 'get_live_categories'.
     */
    fun fetchLiveCategories(
        dns: String,
        username: String,
        password: String
    ): LiveCategoriesResult {
        if (dns.isBlank() || username.isBlank() || password.isBlank()) {
            return LiveCategoriesResult.AuthError("Credenciais da lista não fornecidas")
        }

        val request = try {
            val requestUrl = buildCategoryUrl(dns, username, password, "get_live_categories")
            Request.Builder()
                .url(requestUrl)
                .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
                .get()
                .build()
        } catch (e: Exception) {
            return LiveCategoriesResult.NetworkError("Endereço do servidor ou parâmetros da requisição inválidos")
        }

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return LiveCategoriesResult.AuthError("Autenticação recusada pelo servidor do provedor")
                    }
                    return LiveCategoriesResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isEmpty()) {
                    return LiveCategoriesResult.Success(emptyList())
                }

                if (bodyStr.startsWith("{")) {
                    val jsonObj = try { JSONObject(bodyStr) } catch (_: Exception) { null }
                    if (jsonObj != null) {
                        val userAuth = jsonObj.optJSONObject("user_info")?.optInt("auth", 1) ?: 1
                        if (userAuth == 0 || jsonObj.optString("status").equals("error", ignoreCase = true)) {
                            return LiveCategoriesResult.AuthError("Autenticação inválida na lista informada")
                        }
                    }
                }

                if (!bodyStr.startsWith("[")) {
                    return LiveCategoriesResult.NetworkError("Resposta de categorias em formato não reconhecido pelo servidor")
                }

                val jsonArray = JSONArray(bodyStr)
                val categories = mutableListOf<XtreamCategorySummary>()

                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.optJSONObject(i) ?: continue
                    val catId = obj.optString("category_id").ifBlank { obj.optString("id") }
                    val catName = obj.optString("category_name").ifBlank { obj.optString("name") }

                    if (catId.isNotBlank() && catName.isNotBlank()) {
                        categories.add(XtreamCategorySummary(id = catId, name = catName))
                    }
                }

                LiveCategoriesResult.Success(categories)
            }
        } catch (e: SocketTimeoutException) {
            LiveCategoriesResult.NetworkError("Tempo limite de conexão excedido ao consultar categorias", isTimeout = true)
        } catch (e: IOException) {
            LiveCategoriesResult.NetworkError("Erro de conexão ao consultar categorias no servidor")
        } catch (e: JSONException) {
            LiveCategoriesResult.NetworkError("Resposta de categorias malformada retornada pelo servidor")
        } catch (e: Exception) {
            LiveCategoriesResult.NetworkError("Erro inesperado ao processar resposta de categorias")
        }
    }

    /**
     * Consulta os canais de TV ao vivo da categoria especificada em 'get_live_streams'.
     * Executa etapa direta por category_id e fallback para busca geral com filtro local se necessário.
     */
    fun fetchLiveStreamsForCategory(
        dns: String,
        username: String,
        password: String,
        categoryId: String,
        categoryName: String
    ): LiveStreamsResult {
        if (dns.isBlank() || username.isBlank() || password.isBlank()) {
            return LiveStreamsResult.AuthError(
                displayMessage = "Credenciais da lista não fornecidas",
                categoryId = categoryId
            )
        }

        // ETAPA 1: Requisição preferencial direta com category_id
        val directUrl = try {
            buildLiveStreamsUrl(dns, username, password, categoryId)
        } catch (e: Exception) {
            return LiveStreamsResult.NetworkError(
                displayMessage = "Endereço do servidor ou parâmetros da requisição inválidos",
                categoryId = categoryId
            )
        }

        val directResponse = executeStreamsRequest(directUrl, categoryId)

        when (directResponse) {
            is InternalStreamsResponse.Success -> {
                val filteredDirect = directResponse.channels.filter { it.categoryId == categoryId }
                if (filteredDirect.isNotEmpty()) {
                    return LiveStreamsResult.Success(categoryId, categoryName, filteredDirect)
                }
                // Se a consulta direta não retornou nenhum canal para a categoria 'categoryId'
                // (servidor ignorou o parâmetro de categoria ou não filtrou na rota direta), prossegue para o Fallback!
            }
            is InternalStreamsResponse.AuthError -> {
                return LiveStreamsResult.AuthError(directResponse.displayMessage, categoryId)
            }
            is InternalStreamsResponse.NetworkError -> {
                return LiveStreamsResult.NetworkError(
                    displayMessage = directResponse.displayMessage,
                    categoryId = categoryId,
                    isTimeout = directResponse.isTimeout
                )
            }
        }

        // ETAPA 2: Fallback — Consulta geral 'get_live_streams' e filtra localmente por category_id
        val fallbackUrl = try {
            buildLiveStreamsUrl(dns, username, password, categoryId = null)
        } catch (e: Exception) {
            return LiveStreamsResult.NetworkError(
                displayMessage = "Endereço do servidor ou parâmetros da requisição inválidos",
                categoryId = categoryId
            )
        }

        return when (val fallbackResponse = executeStreamsRequest(fallbackUrl, categoryId)) {
            is InternalStreamsResponse.Success -> {
                val filteredFallback = fallbackResponse.channels.filter { it.categoryId == categoryId }
                LiveStreamsResult.Success(categoryId, categoryName, filteredFallback)
            }
            is InternalStreamsResponse.AuthError -> {
                LiveStreamsResult.AuthError(fallbackResponse.displayMessage, categoryId)
            }
            is InternalStreamsResponse.NetworkError -> {
                LiveStreamsResult.NetworkError(
                    displayMessage = fallbackResponse.displayMessage,
                    categoryId = categoryId,
                    isTimeout = fallbackResponse.isTimeout
                )
            }
        }
    }

    /**
     * Consulta o catálogo completo de canais de TV ao vivo no endpoint 'get_live_streams' sem filtro de categoria.
     */
    fun fetchAllLiveStreams(
        dns: String,
        username: String,
        password: String
    ): LiveStreamsResult {
        if (dns.isBlank() || username.isBlank() || password.isBlank()) {
            return LiveStreamsResult.AuthError(
                displayMessage = "Credenciais da lista não fornecidas",
                categoryId = "ALL"
            )
        }

        val url = try {
            buildLiveStreamsUrl(dns, username, password, categoryId = null)
        } catch (e: Exception) {
            return LiveStreamsResult.NetworkError(
                displayMessage = "Endereço do servidor ou parâmetros da requisição inválidos",
                categoryId = "ALL"
            )
        }

        return when (val response = executeStreamsRequest(url, categoryId = "ALL")) {
            is InternalStreamsResponse.Success -> {
                LiveStreamsResult.Success(
                    categoryId = "ALL",
                    categoryName = "Todos os Canais",
                    channels = response.channels
                )
            }
            is InternalStreamsResponse.AuthError -> {
                LiveStreamsResult.AuthError(response.displayMessage, categoryId = "ALL")
            }
            is InternalStreamsResponse.NetworkError -> {
                LiveStreamsResult.NetworkError(
                    displayMessage = response.displayMessage,
                    categoryId = "ALL",
                    isTimeout = response.isTimeout
                )
            }
        }
    }

    private fun executeStreamsRequest(url: String, categoryId: String): InternalStreamsResponse {
        val request = try {
            Request.Builder()
                .url(url)
                .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
                .get()
                .build()
        } catch (e: Exception) {
            return InternalStreamsResponse.NetworkError("Endereço do servidor ou parâmetros da requisição inválidos")
        }

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return InternalStreamsResponse.AuthError("Autenticação recusada pelo servidor do provedor")
                    }
                    return InternalStreamsResponse.NetworkError("Servidor retornou erro HTTP ${response.code}")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isEmpty()) {
                    return InternalStreamsResponse.Success(emptyList())
                }

                if (bodyStr.startsWith("{")) {
                    val jsonObj = try { JSONObject(bodyStr) } catch (_: Exception) { null }
                    if (jsonObj != null) {
                        val userAuth = jsonObj.optJSONObject("user_info")?.optInt("auth", 1) ?: 1
                        if (userAuth == 0 || jsonObj.optString("status").equals("error", ignoreCase = true)) {
                            return InternalStreamsResponse.AuthError("Autenticação inválida na lista informada")
                        }
                    }
                }

                if (!bodyStr.startsWith("[")) {
                    return InternalStreamsResponse.NetworkError("Resposta de canais em formato não reconhecido pelo servidor")
                }

                val jsonArray = JSONArray(bodyStr)
                val channels = mutableListOf<LiveStreamChannelSummary>()

                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.optJSONObject(i) ?: continue
                    val streamId = obj.optString("stream_id").ifBlank { obj.optString("id") }
                    val name = obj.optString("name").ifBlank { obj.optString("title") }
                    val icon = obj.optString("stream_icon").ifBlank { null }
                    val catId = obj.optString("category_id")
                    val num = obj.optInt("num", 0).takeIf { it > 0 }

                    if (streamId.isNotBlank() && name.isNotBlank()) {
                        channels.add(
                            LiveStreamChannelSummary(
                                streamId = streamId,
                                name = name,
                                streamIcon = icon,
                                categoryId = catId,
                                num = num
                            )
                        )
                    }
                }

                InternalStreamsResponse.Success(channels)
            }
        } catch (e: SocketTimeoutException) {
            InternalStreamsResponse.NetworkError("Tempo limite de conexão excedido ao consultar canais", isTimeout = true)
        } catch (e: IOException) {
            InternalStreamsResponse.NetworkError("Erro de conexão ao consultar canais no servidor")
        } catch (e: JSONException) {
            InternalStreamsResponse.NetworkError("Resposta de canais malformada retornada pelo servidor")
        } catch (e: Exception) {
            InternalStreamsResponse.NetworkError("Erro inesperado ao processar resposta de canais")
        }
    }

    private sealed class InternalStreamsResponse {
        data class Success(val channels: List<LiveStreamChannelSummary>) : InternalStreamsResponse()
        data class AuthError(val displayMessage: String) : InternalStreamsResponse()
        data class NetworkError(val displayMessage: String, val isTimeout: Boolean = false) : InternalStreamsResponse()
    }
}
