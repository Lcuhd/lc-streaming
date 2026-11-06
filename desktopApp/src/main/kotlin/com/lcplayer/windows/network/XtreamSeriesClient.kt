package com.lcplayer.windows.network

import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.SeriesStreamsResult
import com.lcplayer.windows.model.XtreamCategorySummary
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP responsável por consultar categorias de Séries (get_series_categories)
 * e o catálogo de Séries (get_series) na API do Xtream Codes.
 *
 * Diretrizes de Segurança e Resiliência:
 * 1. ISOLAMENTO DE CREDENCIAIS:
 *    - NUNCA expõe em logs ou mensagens de erro credenciais (username, password) ou URLs completas com tokens.
 * 2. CARREGAMENTO RESILIENTE:
 *    - Processa respostas em JSONArray de forma tolerante a falhas individuais por elemento.
 *    - Suporta 'series_id', 'name', 'cover', 'rating', 'genre', 'releaseDate' e 'category_id'.
 * 3. FILTRAGEM ESTRITA DE CATEGORIA:
 *    - Valida e filtra as séries localmente por category_id para garantir isolamento da categoria selecionada.
 *    - NUNCA retorna séries pertencentes a outras categorias.
 *    - Aplica a mesma estratégia de fallback do LC Player Android.
 */
class XtreamSeriesClient(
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
