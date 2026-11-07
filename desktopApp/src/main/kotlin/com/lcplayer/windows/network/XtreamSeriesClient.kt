package com.lcplayer.windows.network

import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.SeasonItem
import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.SeriesDetails
import com.lcplayer.windows.model.SeriesDetailsResult
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.SeriesStreamsResult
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
 * Cliente HTTP responsável por consultar categorias de Séries (get_series_categories),
 * o catálogo de Séries (get_series) e os detalhes com temporadas e episódios (get_series_info)
 * na API do Xtream Codes.
 *
 * Diretrizes de Segurança e Resiliência:
 * 1. ISOLAMENTO DE CREDENCIAIS:
 *    - NUNCA expõe em logs ou mensagens de erro credenciais (username, password) ou URLs completas com tokens.
 * 2. CARREGAMENTO RESILIENTE:
 *    - Processa respostas em JSONArray/JSONObject de forma tolerante a falhas por elemento.
 *    - Ordena temporadas e episódios numericamente.
 * 3. FILTRAGEM ESTRITA DE CATEGORIA:
 *    - Valida e filtra as séries localmente por category_id para garantir isolamento da categoria selecionada.
 *    - Aplica a mesma estratégia de fallback do LC Player Android.
 */
class XtreamSeriesClient(
    private val client: OkHttpClient = createDefaultOkHttpClient()
) {

    companion object {
        private fun createDefaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        fun buildSeriesCategoriesUrl(dns: String, username: String, password: String): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_series_categories")
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        fun buildSeriesUrl(dns: String, username: String, password: String, categoryId: String? = null): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                val builder = baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_series")

                if (!categoryId.isNullOrBlank()) {
                    builder.addQueryParameter("category_id", categoryId.trim())
                }

                builder.build().toString()
            } catch (_: Exception) {
                null
            }
        }

        fun buildSeriesInfoUrl(dns: String, username: String, password: String, seriesId: String): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty() || seriesId.isBlank()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", username)
                    .addQueryParameter("password", password)
                    .addQueryParameter("action", "get_series_info")
                    .addQueryParameter("series_id", seriesId.trim())
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Constrói a URL de reprodução direta para um episódio de série no formato Xtream Codes:
         * <DNS>/series/<USER>/<PASS>/<EPISODE_ID>.<EXTENSION>
         */
        fun buildSeriesStreamPlaybackUrl(
            dns: String,
            username: String,
            password: String,
            episodeId: String,
            extension: String? = "mkv"
        ): String? {
            if (dns.isBlank() || username.isEmpty() || password.isEmpty() || episodeId.isBlank()) return null
            val baseUrl = dns.trim().toHttpUrlOrNull() ?: return null
            if (baseUrl.scheme != "http" && baseUrl.scheme != "https") return null

            val cleanEpId = episodeId.trim()
            if (cleanEpId.isEmpty()) return null

            val rawExt = extension?.trim()?.removePrefix(".")
            val finalExt = if (rawExt.isNullOrBlank()) {
                "mkv"
            } else if (rawExt.matches(Regex("^[a-zA-Z0-9]+$"))) {
                rawExt
            } else {
                return null
            }

            return try {
                baseUrl.newBuilder()
                    .addPathSegment("series")
                    .addPathSegment(username)
                    .addPathSegment(password)
                    .addPathSegment("$cleanEpId.$finalExt")
                    .build()
                    .toString()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Verifica se a série pertence à categoria solicitada.
         */
        fun seriesMatchesCategory(series: SeriesItem, targetCategoryId: String): Boolean {
            if (targetCategoryId.isBlank() || targetCategoryId == "ALL") return true
            if (series.categoryId.isBlank()) return false
            return series.categoryId.trim().equals(targetCategoryId.trim(), ignoreCase = true)
        }
    }

    /**
     * Consulta as categorias reais de Séries para a lista especificada.
     */
    fun fetchSeriesCategories(dns: String, username: String, password: String): SeriesCategoriesResult {
        val requestUrl = buildSeriesCategoriesUrl(dns, username, password)
            ?: return SeriesCategoriesResult.AuthError("Parâmetros da requisição inválidos")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return SeriesCategoriesResult.AuthError("Autenticação recusada pelo servidor do provedor")
                    }
                    return SeriesCategoriesResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    return SeriesCategoriesResult.Success(emptyList())
                }

                val jsonArray = try {
                    JSONArray(bodyStr)
                } catch (_: JSONException) {
                    return SeriesCategoriesResult.NetworkError("Resposta de categorias de Séries malformada retornada pelo servidor")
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

                SeriesCategoriesResult.Success(categories)
            }
        } catch (_: SocketTimeoutException) {
            SeriesCategoriesResult.NetworkError("Tempo limite de conexão excedido ao consultar categorias de Séries")
        } catch (_: IOException) {
            SeriesCategoriesResult.NetworkError("Erro de conexão ao consultar categorias de Séries no servidor")
        } catch (_: Exception) {
            SeriesCategoriesResult.NetworkError("Erro inesperado ao consultar categorias de Séries")
        }
    }

    /**
     * Consulta as séries (action=get_series) para uma categoria com filtragem estrita e fallback.
     */
    fun fetchSeriesForCategory(
        dns: String,
        username: String,
        password: String,
        categoryId: String,
        categoryName: String = ""
    ): SeriesStreamsResult {
        if (categoryId.isBlank()) {
            return SeriesStreamsResult.AuthError("Categoria de Séries não informada", categoryId)
        }

        // ETAPA 1: Consulta direta com category_id
        val requestUrl = buildSeriesUrl(dns, username, password, categoryId)
            ?: return SeriesStreamsResult.AuthError("Parâmetros da requisição inválidos", categoryId)

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        val directResult = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return SeriesStreamsResult.AuthError("Autenticação recusada pelo servidor do provedor", categoryId)
                    }
                    return SeriesStreamsResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}", categoryId)
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    null
                } else {
                    val jsonArray = try {
                        JSONArray(bodyStr)
                    } catch (_: JSONException) {
                        return SeriesStreamsResult.NetworkError("Resposta de Séries malformada retornada pelo servidor", categoryId)
                    }
                    parseSeriesJsonArray(jsonArray, categoryId)
                }
            }
        } catch (_: SocketTimeoutException) {
            return SeriesStreamsResult.NetworkError("Tempo limite de conexão excedido ao consultar Séries", categoryId)
        } catch (_: IOException) {
            return SeriesStreamsResult.NetworkError("Erro de conexão ao consultar Séries no servidor", categoryId)
        } catch (_: Exception) {
            return SeriesStreamsResult.NetworkError("Erro inesperado ao consultar Séries", categoryId)
        }

        // Filtra estritamente as séries recebidas na consulta direta por categoryId
        val directFiltered = directResult?.filter { seriesMatchesCategory(it, categoryId) }.orEmpty()

        if (directFiltered.isNotEmpty()) {
            return SeriesStreamsResult.Success(directFiltered, categoryId)
        }

        // ETAPA 2 (FALLBACK): Se a consulta direta veio vazia ou sem séries da categoria, consulta o catálogo geral e filtra localmente
        val fallbackResult = fetchAllSeries(dns, username, password)
        return when (fallbackResult) {
            is SeriesStreamsResult.Success -> {
                val matchingFromFallback = fallbackResult.seriesList.filter { seriesMatchesCategory(it, categoryId) }
                SeriesStreamsResult.Success(matchingFromFallback, categoryId)
            }
            else -> SeriesStreamsResult.Success(emptyList(), categoryId)
        }
    }

    /**
     * Consulta o catálogo completo de Séries (get_series) sem filtro de categoria no servidor.
     */
    fun fetchAllSeries(dns: String, username: String, password: String): SeriesStreamsResult {
        val requestUrl = buildSeriesUrl(dns, username, password, categoryId = null)
            ?: return SeriesStreamsResult.AuthError("Parâmetros da requisição inválidos", categoryId = "ALL")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) {
                        return SeriesStreamsResult.AuthError("Autenticação recusada pelo servidor do provedor", categoryId = "ALL")
                    }
                    return SeriesStreamsResult.NetworkError("Servidor do provedor retornou erro HTTP ${response.code}", categoryId = "ALL")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank()) {
                    return SeriesStreamsResult.Success(emptyList(), categoryId = "ALL")
                }

                val jsonArray = try {
                    JSONArray(bodyStr)
                } catch (_: JSONException) {
                    return SeriesStreamsResult.NetworkError("Resposta de Séries malformada retornada pelo servidor", categoryId = "ALL")
                }

                val seriesList = parseSeriesJsonArray(jsonArray, fallbackCategoryId = "ALL")
                SeriesStreamsResult.Success(seriesList, categoryId = "ALL")
            }
        } catch (_: SocketTimeoutException) {
            SeriesStreamsResult.NetworkError("Tempo limite de conexão excedido ao consultar catálogo de Séries", categoryId = "ALL")
        } catch (_: IOException) {
            SeriesStreamsResult.NetworkError("Erro de conexão ao consultar catálogo de Séries no servidor", categoryId = "ALL")
        } catch (_: Exception) {
            SeriesStreamsResult.NetworkError("Erro inesperado ao consultar catálogo de Séries", categoryId = "ALL")
        }
    }

    /**
     * Consulta os detalhes completos de uma série com temporadas e episódios (action=get_series_info).
     */
    fun fetchSeriesDetails(
        dns: String,
        username: String,
        password: String,
        seriesId: String
    ): SeriesDetailsResult {
        if (seriesId.isBlank()) {
            return SeriesDetailsResult.Error("Identificador da série não informado")
        }

        val requestUrl = buildSeriesInfoUrl(dns, username, password, seriesId)
            ?: return SeriesDetailsResult.Error("Parâmetros da requisição de detalhes inválidos")

        val request = Request.Builder()
            .url(requestUrl)
            .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return SeriesDetailsResult.Error("Servidor retornou erro HTTP ${response.code} ao carregar episódios")
                }

                val bodyStr = response.body?.string().orEmpty().trim()
                if (bodyStr.isBlank() || bodyStr == "[]") {
                    return SeriesDetailsResult.Error("Nenhum detalhe ou episódio retornado pelo servidor")
                }

                parseSeriesDetailsJson(bodyStr, seriesId)
            }
        } catch (_: SocketTimeoutException) {
            SeriesDetailsResult.Error("Tempo limite excedido ao consultar episódios da série")
        } catch (_: IOException) {
            SeriesDetailsResult.Error("Erro de conexão ao consultar episódios da série")
        } catch (_: Exception) {
            SeriesDetailsResult.Error("Erro inesperado ao consultar episódios da série")
        }
    }

    private fun parseSeriesDetailsJson(rawBody: String, seriesId: String): SeriesDetailsResult {
        return try {
            if (!rawBody.startsWith("{")) {
                return SeriesDetailsResult.Error("Resposta de detalhes em formato incompatível")
            }

            val rootObj = JSONObject(rawBody)

            // 1. Informações básicas da Série
            val infoObj = rootObj.optJSONObject("info")
            val title = infoObj?.optString("name")?.ifBlank { infoObj.optString("title") }?.trim()
                ?.ifBlank { "Série $seriesId" } ?: "Série $seriesId"

            val coverRaw = infoObj?.optString("cover")?.ifBlank { infoObj.optString("stream_icon") }?.trim().orEmpty()
            val cover = if (coverRaw.isNotBlank() && coverRaw != "null") coverRaw else null
            val backdropRaw = infoObj?.optString("backdrop_path")?.ifBlank { infoObj.optString("backdrop") }?.trim().orEmpty()
            val backdrop = if (backdropRaw.isNotBlank() && backdropRaw != "null") backdropRaw else null

            val plot = infoObj?.optString("plot")?.trim()?.ifBlank { null }
            val rating = infoObj?.optString("rating")?.trim()?.ifBlank { null }
            val genre = infoObj?.optString("genre")?.trim()?.ifBlank { null }
            val releaseDate = infoObj?.optString("releaseDate")?.ifBlank { infoObj.optString("release_date") }?.trim()?.ifBlank { null }

            // 2. Mapeamento de Episódios por Temporada
            val episodesBySeason = mutableMapOf<Int, MutableList<EpisodeItem>>()

            val episodesObj = rootObj.optJSONObject("episodes")
            if (episodesObj != null) {
                val keys = episodesObj.keys()
                while (keys.hasNext()) {
                    val seasonKeyStr = keys.next()
                    val seasonNum = seasonKeyStr.toIntOrNull() ?: continue
                    val episodeArray = episodesObj.optJSONArray(seasonKeyStr) ?: continue

                    val listForSeason = episodesBySeason.getOrPut(seasonNum) { mutableListOf() }
                    for (i in 0 until episodeArray.length()) {
                        val epObj = episodeArray.optJSONObject(i) ?: continue
                        val item = parseSingleEpisodeObject(epObj, seasonNum)
                        if (item != null) {
                            listForSeason.add(item)
                        }
                    }
                }
            } else {
                val episodesArray = rootObj.optJSONArray("episodes")
                if (episodesArray != null) {
                    for (i in 0 until episodesArray.length()) {
                        val epObj = episodesArray.optJSONObject(i) ?: continue
                        val sNum = epObj.optInt("season", epObj.optInt("season_num", 1))
                        val item = parseSingleEpisodeObject(epObj, sNum)
                        if (item != null) {
                            episodesBySeason.getOrPut(sNum) { mutableListOf() }.add(item)
                        }
                    }
                }
            }

            // Ordena os episódios de cada temporada numericamente
            for ((key, list) in episodesBySeason) {
                episodesBySeason[key] = list.sortedBy { it.episodeNum }.toMutableList()
            }

            // 3. Temporadas (da chave "seasons" ou geradas dinamicamente)
            val seasonsList = mutableListOf<SeasonItem>()
            val seasonsArray = rootObj.optJSONArray("seasons")

            if (seasonsArray != null && seasonsArray.length() > 0) {
                for (i in 0 until seasonsArray.length()) {
                    val sObj = seasonsArray.optJSONObject(i) ?: continue
                    val sNum = sObj.optInt("season_number", sObj.optInt("season", i + 1))
                    val sName = sObj.optString("name").ifBlank {
                        if (sNum == 0) "Especiais" else "Temporada $sNum"
                    }
                    val sCount = sObj.optInt("episode_count", episodesBySeason[sNum]?.size ?: 0)
                    val sCoverRaw = sObj.optString("cover").trim()
                    val sCover = if (sCoverRaw.isNotBlank() && sCoverRaw != "null") sCoverRaw else cover

                    seasonsList.add(
                        SeasonItem(
                            seasonNumber = sNum,
                            name = sName,
                            episodeCount = sCount,
                            airDate = sObj.optString("air_date").ifBlank { null },
                            cover = sCover
                        )
                    )
                }
            }

            // Se o objeto 'seasons' veio vazio, constrói dinamicamente a partir das temporadas encontradas nos episódios
            if (seasonsList.isEmpty() && episodesBySeason.isNotEmpty()) {
                val sortedSeasonNums = episodesBySeason.keys.sorted()
                for (sNum in sortedSeasonNums) {
                    val epCount = episodesBySeason[sNum]?.size ?: 0
                    seasonsList.add(
                        SeasonItem(
                            seasonNumber = sNum,
                            name = if (sNum == 0) "Especiais" else "Temporada $sNum",
                            episodeCount = epCount,
                            cover = cover
                        )
                    )
                }
            }

            // Ordena as temporadas numericamente (colocando temporada 0 / Especiais ao final se desejado)
            val sortedSeasons = seasonsList.sortedBy { if (it.seasonNumber == 0) 999 else it.seasonNumber }

            SeriesDetailsResult.Success(
                SeriesDetails(
                    seriesId = seriesId,
                    title = title,
                    cover = cover,
                    backdrop = backdrop,
                    plot = plot,
                    rating = rating,
                    genre = genre,
                    releaseDate = releaseDate,
                    seasons = sortedSeasons,
                    episodesBySeason = episodesBySeason
                )
            )
        } catch (_: Exception) {
            SeriesDetailsResult.Error("Resposta de detalhes em formato incompatível")
        }
    }

    private fun parseSingleEpisodeObject(obj: JSONObject, seasonNum: Int): EpisodeItem? {
        val id = obj.optString("id").ifBlank { obj.optString("episode_id") }.trim()
        if (id.isBlank()) return null

        val episodeNum = obj.optInt("episode_num", obj.optInt("episode", 1))
        val title = obj.optString("title").ifBlank { obj.optString("name") }.trim().ifBlank { "Episódio $episodeNum" }
        val containerExt = obj.optString("container_extension").ifBlank { "mkv" }.trim()

        val infoObj = obj.optJSONObject("info")
        val plot = infoObj?.optString("plot")?.ifBlank { obj.optString("plot") }?.trim()?.ifBlank { null }
        val imageRaw = infoObj?.optString("movie_image")?.ifBlank { obj.optString("cover") }?.trim().orEmpty()
        val image = if (imageRaw.isNotBlank() && imageRaw != "null") imageRaw else null
        val duration = infoObj?.optString("duration")?.ifBlank { obj.optString("duration") }?.trim()?.ifBlank { null }
        val rating = infoObj?.optString("rating")?.ifBlank { obj.optString("rating") }?.trim()?.ifBlank { null }
        val releaseDate = infoObj?.optString("release_date")?.ifBlank { obj.optString("releaseDate") }?.trim()?.ifBlank { null }

        return EpisodeItem(
            id = id,
            episodeNum = episodeNum,
            seasonNum = seasonNum,
            title = title,
            containerExtension = containerExt,
            plot = plot,
            image = image,
            duration = duration,
            rating = rating,
            releaseDate = releaseDate
        )
    }

    private fun parseSeriesJsonArray(jsonArray: JSONArray, fallbackCategoryId: String): List<SeriesItem> {
        val seriesList = mutableListOf<SeriesItem>()
        for (i in 0 until jsonArray.length()) {
            val item = jsonArray.optJSONObject(i) ?: continue
            val seriesId = item.optString("series_id").trim().ifBlank { item.optString("id").trim() }
            val name = item.optString("name").trim().ifBlank { item.optString("title").trim() }

            if (seriesId.isBlank() || name.isBlank()) continue

            val cover = item.optString("cover").trim().ifBlank {
                item.optString("stream_icon").trim().ifBlank { null }
            }
            val plot = item.optString("plot").trim().ifBlank { null }
            val rating = item.optString("rating").trim().ifBlank { null }
            val rating5based = item.optDouble("rating_5based", 0.0).takeIf { it > 0.0 }
            val genre = item.optString("genre").trim().ifBlank { null }
            val releaseDate = item.optString("releaseDate").trim().ifBlank {
                item.optString("release_date").trim().ifBlank { null }
            }
            val catId = item.optString("category_id").trim().ifBlank { fallbackCategoryId }
            val lastModified = item.optString("last_modified").trim().ifBlank { null }

            seriesList.add(
                SeriesItem(
                    seriesId = seriesId,
                    name = name,
                    cover = cover,
                    plot = plot,
                    rating = rating,
                    rating5based = rating5based,
                    genre = genre,
                    releaseDate = releaseDate,
                    categoryId = catId,
                    lastModified = lastModified
                )
            )
        }
        return seriesList
    }
}
