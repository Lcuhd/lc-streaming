package com.lcplayer.windows.model

/**
 * Modelo de filme (VOD stream) retornado pela API Xtream Codes (action=get_vod_streams).
 */
data class VodMovie(
    val streamId: String,
    val name: String,
    val streamIcon: String? = null,
    val rating: String? = null,
    val rating5based: Double? = null,
    val containerExtension: String? = "mp4",
    val categoryId: String,
    val added: String? = null
)

/**
 * Detalhes completos de um filme VOD retornados por action=get_vod_info.
 */
data class VodDetails(
    val streamId: String,
    val title: String,
    val movieImage: String? = null,
    val backdrop: String? = null,
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val duration: String? = null,
    val rating: String? = null,
    val ageRating: String? = null,
    val containerExtension: String? = null
)

/**
 * Resultado do carregamento das categorias de Filmes (VOD).
 */
sealed class VodCategoriesResult {
    data class Success(
        val categories: List<XtreamCategorySummary>
    ) : VodCategoriesResult()

    data class NetworkError(
        val displayMessage: String
    ) : VodCategoriesResult()

    data class AuthError(
        val displayMessage: String
    ) : VodCategoriesResult()
}

/**
 * Resultado do carregamento de filmes (VOD streams) para uma categoria.
 */
sealed class VodStreamsResult {
    data class Success(
        val movies: List<VodMovie>,
        val categoryId: String
    ) : VodStreamsResult()

    data class NetworkError(
        val displayMessage: String,
        val categoryId: String
    ) : VodStreamsResult()

    data class AuthError(
        val displayMessage: String,
        val categoryId: String
    ) : VodStreamsResult()
}

/**
 * Resultado do carregamento de detalhes completos de um filme (action=get_vod_info).
 */
sealed class VodDetailsResult {
    data class Success(
        val details: VodDetails
    ) : VodDetailsResult()

    data class Error(
        val displayMessage: String
    ) : VodDetailsResult()
}
