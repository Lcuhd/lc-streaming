package com.lcplayer.windows.model

/**
 * Modelo de série retornado pela API Xtream Codes (action=get_series).
 */
data class SeriesItem(
    val seriesId: String,
    val name: String,
    val cover: String? = null,
    val plot: String? = null,
    val rating: String? = null,
    val rating5based: Double? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val categoryId: String,
    val lastModified: String? = null
)

/**
 * Resultado do carregamento de categorias de Séries.
 */
sealed class SeriesCategoriesResult {
    data class Success(
        val categories: List<XtreamCategorySummary>
    ) : SeriesCategoriesResult()

    data class NetworkError(
        val displayMessage: String
    ) : SeriesCategoriesResult()

    data class AuthError(
        val displayMessage: String
    ) : SeriesCategoriesResult()
}

/**
 * Resultado do carregamento de séries para uma categoria.
 */
sealed class SeriesStreamsResult {
    data class Success(
        val seriesList: List<SeriesItem>,
        val categoryId: String
    ) : SeriesStreamsResult()

    data class NetworkError(
        val displayMessage: String,
        val categoryId: String
    ) : SeriesStreamsResult()

    data class AuthError(
        val displayMessage: String,
        val categoryId: String
    ) : SeriesStreamsResult()
}
