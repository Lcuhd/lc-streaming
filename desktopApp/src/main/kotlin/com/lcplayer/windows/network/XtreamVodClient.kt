package com.lcplayer.windows.network

import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetails
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.model.VodStreamsResult
import com.lcplayer.windows.model.XtreamCategorySummary
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP responsável por consultar categorias de Filmes (get_vod_categories),
 * catálogo de Filmes VOD (get_vod_streams), detalhes completos de filmes (get_vod_info)
 * e construir a URL de reprodução de filmes na API do Xtream Codes.
 *
 * Diretrizes de Segurança e Resiliência:
 * 1. ISOLAMENTO DE CREDENCIAIS:
 *    - NUNCA expõe em logs ou mensagens de erro credenciais (username, password) ou URLs completas com tokens.
 * 2. CARREGAMENTO RESILIENTE:
 *    - Processa respostas em JSONArray de forma tolerante a falhas individuais por elemento.
 *    - Suporta 'stream_id', 'name', 'stream_icon', 'rating', 'container_extension' e detalhes de 'get_vod_info'.
 * 3. FILTRAGEM ESTRITA DE CATEGORIA:
 *    - Valida e filtra os filmes localmente por category_id para garantir isolamento da categoria selecionada.
 *    - NUNCA retorna filmes pertencentes a outras categorias.
 *    - Aplica a mesma estratégia de fallback do LC Player Android.
 */
class XtreamVodClient(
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

        fun buildVodCategoriesUrl(dns: String, username: String, password: String): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_vod_categories")
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        fun buildVodStreamsUrl(dns: String, username: String, password: String, categoryId: String? = null): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                val builder = baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_vod_streams")

                if (!categoryId.isNullOrBlank()) {
                    builder.addQueryParameter("category_id", categoryId.trim())
                }

                builder.build().toString()
            } catch (_: Exception) {
                null
            }
        }

        fun buildVodInfoUrl(dns: String, username: String, password: String, vodId: String): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty() || vodId.isBlank()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_vod_info")
                    .addQueryParameter("vod_id", vodId.trim())
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Constrói a URL de reprodução direta de filmes VOD no formato Xtream:
         * <DNS>/movie/<USER>/<PASS>/<STREAM_ID>.<EXTENSION>
         */
        fun buildVodStreamPlaybackUrl(
            dns: String,
            username: String,
            password: String,
            streamId: String,
            extension: String? = "mp4"
        ): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty() || streamId.isBlank()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            val cleanExt = extension?.trim()?.removePrefix(".")?.ifBlank { "mp4" } ?: "mp4"
            val safeExt = if (cleanExt.matches(Regex("^[a-zA-Z0-9]+$"))) cleanExt else "mp4"

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("movie")
                    .addPathSegment(username)
                    .addPathSegment(password)
                    .addPathSegment("$streamId.$safeExt")
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Verifica se o filme pertence à categoria solicitada.
         */
        fun movieMatchesCategory(movie: VodMovie, targetCategoryId: String): Boolean {
            if (targetCategoryId.isBlank() || targetCategoryId == "ALL") return true
            if (movie.categoryId.isBlank()) return false
            return movie.categoryId.trim().equals(targetCategoryId.trim(), ignoreCase = true)
        }
    }

    /**
     * Consulta as categorias reais de Filmes VOD para a lista especificada.
     */
    fun fetchVodCategories(dns: String, username: String, password: String): VodCategoriesResult {
        val requestUrl = buildVodCategoriesUrl(dns, username, password)
            ?: return VodCategoriesResult.AuthError("Parâmetros da requisição inválidos")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return VodCategoriesResult.AuthError("Autenticação recusada pelo servidor do provedor")
                    }
                    return VodCategoriesResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    return VodCategoriesResult.Success(emptyList())
                }

                val jsonArray = try {
                    JSONArray(bodyStr)
                } catch (_: JSONException) {
                    return VodCategoriesResult.NetworkError("Resposta de categorias VOD malformada retornada pelo servidor")
                }

                val categories = mutableListOf<XtreamCategorySummary>()
                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.optJSONObject(i) ?: continue
                    val id = item.optString("category_id").trim().ifBlank { item.optString("id").trim() }
                    val name = item.optString("category_name").trim().ifBlank { item.optString("name").trim() }

                    if (id.isNotBlank() && name.isNotBlank()) {
                        categories.add(XtreamCategorySummary(id = id, name = name))
                    }
                }

                VodCategoriesResult.Success(categories)
            }
        } catch (_: SocketTimeoutException) {
            VodCategoriesResult.NetworkError("Tempo limite de conexão excedido ao consultar categorias de Filmes")
        } catch (_: IOException) {
            VodCategoriesResult.NetworkError("Erro de conexão ao consultar categorias de Filmes no servidor")
        } catch (_: Exception) {
            VodCategoriesResult.NetworkError("Erro inesperado ao consultar categorias de Filmes")
        }
    }

    /**
     * Consulta os filmes (VOD streams) para uma categoria com filtragem estrita e fallback do Android.
     */
    fun fetchVodStreamsForCategory(
        dns: String,
        username: String,
        password: String,
        categoryId: String,
        categoryName: String = ""
    ): VodStreamsResult {
        if (categoryId.isBlank()) {
            return VodStreamsResult.AuthError("Categoria de Filmes não informada", categoryId)
        }

        // ETAPA 1: Consulta direta com category_id
        val requestUrl = buildVodStreamsUrl(dns, username, password, categoryId)
            ?: return VodStreamsResult.AuthError("Parâmetros da requisição inválidos", categoryId)

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        val directResult = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return VodStreamsResult.AuthError("Autenticação recusada pelo servidor do provedor", categoryId)
                    }
                    return VodStreamsResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}", categoryId)
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    null
                } else {
                    val jsonArray = try {
                        JSONArray(bodyStr)
                    } catch (_: JSONException) {
                        return VodStreamsResult.NetworkError("Resposta de Filmes malformada retornada pelo servidor", categoryId)
                    }
                    parseVodMoviesJsonArray(jsonArray, categoryId)
                }
            }
        } catch (_: SocketTimeoutException) {
            return VodStreamsResult.NetworkError("Tempo limite de conexão excedido ao consultar Filmes", categoryId)
        } catch (_: IOException) {
            return VodStreamsResult.NetworkError("Erro de conexão ao consultar Filmes no servidor", categoryId)
        } catch (_: Exception) {
            return VodStreamsResult.NetworkError("Erro inesperado ao consultar Filmes", categoryId)
        }

        // Filtra estritamente os filmes recebidos na consulta direta por categoryId
        val directFiltered = directResult?.filter { movieMatchesCategory(it, categoryId) }.orEmpty()

        if (directFiltered.isNotEmpty()) {
            return VodStreamsResult.Success(directFiltered, categoryId)
        }

        // ETAPA 2 (FALLBACK): Se a consulta direta veio vazia ou sem filmes da categoria, consulta o catálogo geral e filtra localmente
        val fallbackResult = fetchAllVodStreams(dns, username, password)
        return when (fallbackResult) {
            is VodStreamsResult.Success -> {
                val matchingFromFallback = fallbackResult.movies.filter { movieMatchesCategory(it, categoryId) }
                VodStreamsResult.Success(matchingFromFallback, categoryId)
            }
            else -> VodStreamsResult.Success(emptyList(), categoryId)
        }
    }

    /**
     * Consulta o catálogo completo de Filmes (VOD streams) sem filtro de categoria no servidor.
     */
    fun fetchAllVodStreams(dns: String, username: String, password: String): VodStreamsResult {
        val requestUrl = buildVodStreamsUrl(dns, username, password, categoryId = null)
            ?: return VodStreamsResult.AuthError("Parâmetros da requisição inválidos", categoryId = "ALL")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return VodStreamsResult.AuthError("Autenticação recusada pelo servidor do provedor", categoryId = "ALL")
                    }
                    return VodStreamsResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}", categoryId = "ALL")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    return VodStreamsResult.Success(emptyList(), categoryId = "ALL")
                }

                val jsonArray = try {
                    JSONArray(bodyStr)
                } catch (_: JSONException) {
                    return VodStreamsResult.NetworkError("Resposta de Filmes malformada retornada pelo servidor", categoryId = "ALL")
                }

                val movies = parseVodMoviesJsonArray(jsonArray, fallbackCategoryId = "ALL")
                VodStreamsResult.Success(movies, categoryId = "ALL")
            }
        } catch (_: SocketTimeoutException) {
            VodStreamsResult.NetworkError("Tempo limite de conexão excedido ao consultar catálogo de Filmes", categoryId = "ALL")
        } catch (_: IOException) {
            VodStreamsResult.NetworkError("Erro de conexão ao consultar catálogo de Filmes no servidor", categoryId = "ALL")
        } catch (_: Exception) {
            VodStreamsResult.NetworkError("Erro inesperado ao consultar catálogo de Filmes", categoryId = "ALL")
        }
    }

    /**
     * Consulta os detalhes completos do filme especificado (action=get_vod_info).
     */
    fun fetchVodDetails(
        dns: String,
        username: String,
        password: String,
        vodId: String
    ): VodDetailsResult {
        if (vodId.isBlank()) {
            return VodDetailsResult.Error("Identificador do filme não informado")
        }

        val requestUrl = buildVodInfoUrl(dns, username, password, vodId)
            ?: return VodDetailsResult.Error("Parâmetros da requisição de detalhes inválidos")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return VodDetailsResult.Error("Servidor retornou erro HTTP ${response.code} ao carregar detalhes")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank() || bodyStr == "[]") {
                    return VodDetailsResult.Error("Nenhum detalhe retornado pelo servidor")
                }

                parseVodDetailsJson(bodyStr, vodId)
            }
        } catch (_: SocketTimeoutException) {
            VodDetailsResult.Error("Tempo limite excedido ao consultar detalhes do filme")
        } catch (_: IOException) {
            VodDetailsResult.Error("Erro de conexão ao consultar detalhes do filme")
        } catch (_: Exception) {
            VodDetailsResult.Error("Erro inesperado ao consultar detalhes do filme")
        }
    }

    private fun parseVodDetailsJson(rawBody: String, vodId: String): VodDetailsResult {
        return try {
            val rootObj = JSONObject(rawBody)
            val movieDataObj = rootObj.optJSONObject("movie_data")
            val infoObj = rootObj.optJSONObject("info") ?: movieDataObj ?: rootObj

            fun getSafeString(vararg keys: String): String? {
                val targets = listOfNotNull(infoObj, movieDataObj, rootObj)
                for (key in keys) {
                    for (target in targets) {
                        if (target.has(key) && !target.isNull(key)) {
                            val v = target.optString(key).trim()
                            if (v.isNotBlank() && v != "null") {
                                return v
                            }
                        }
                    }
                }
                return null
            }

            val title = getSafeString("name", "title") ?: "Filme $vodId"
            val movieImage = getSafeString("movie_image", "stream_icon", "cover")
            val backdrop = getSafeString("backdrop_path", "backdrop", "cover_big")
            val plot = getSafeString("plot", "description")
            val cast = getSafeString("cast", "actors")
            val director = getSafeString("director")
            val genre = getSafeString("genre")
            val releaseDate = getSafeString("releaseDate", "release_date", "releasedate")
            val duration = getSafeString("duration", "duration_secs")
            val rating = getSafeString("rating")
            val ageRating = getSafeString("age_rating", "age", "mpaa")
            val containerExt = getSafeString("container_extension", "extension")

            VodDetailsResult.Success(
                VodDetails(
                    streamId = vodId,
                    title = title,
                    movieImage = movieImage,
                    backdrop = backdrop,
                    plot = plot,
                    cast = cast,
                    director = director,
                    genre = genre,
                    releaseDate = releaseDate,
                    duration = duration,
                    rating = rating,
                    ageRating = ageRating,
                    containerExtension = containerExt
                )
            )
        } catch (_: Exception) {
            VodDetailsResult.Error("Resposta de detalhes em formato incompatível")
        }
    }

    private fun parseVodMoviesJsonArray(jsonArray: JSONArray, fallbackCategoryId: String): List<VodMovie> {
        val movies = mutableListOf<VodMovie>()
        for (i in 0 until jsonArray.length()) {
            val item = jsonArray.optJSONObject(i) ?: continue
            val streamId = item.optString("stream_id").trim().ifBlank { item.optString("vod_id").trim() }
            val name = item.optString("name").trim().ifBlank { item.optString("title").trim() }

            if (streamId.isBlank() || name.isBlank()) continue

            val streamIcon = item.optString("stream_icon").trim().ifBlank {
                item.optString("cover").trim().ifBlank { null }
            }
            val rating = item.optString("rating").trim().ifBlank { null }
            val rating5based = item.optDouble("rating_5based", 0.0).takeIf { it > 0.0 }
            val containerExt = item.optString("container_extension").trim().ifBlank { "mp4" }
            val catId = item.optString("category_id").trim().ifBlank { fallbackCategoryId }
            val added = item.optString("added").trim().ifBlank { null }

            movies.add(
                VodMovie(
                    streamId = streamId,
                    name = name,
                    streamIcon = streamIcon,
                    rating = rating,
                    rating5based = rating5based,
                    containerExtension = containerExt,
                    categoryId = catId,
                    added = added
                )
            )
        }
        return movies
    }
}
