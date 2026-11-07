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
 * Modelo de temporada de uma série.
 */
data class SeasonItem(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int = 0,
    val airDate: String? = null,
    val cover: String? = null
)

/**
 * Modelo de episódio de uma série (action=get_series_info).
 */
data class EpisodeItem(
    val id: String,
    val episodeNum: Int,
    val seasonNum: Int,
    val title: String,
    val containerExtension: String? = "mkv",
    val plot: String? = null,
    val image: String? = null,
    val duration: String? = null,
    val rating: String? = null,
    val releaseDate: String? = null
)

/**
 * Detalhes completos de uma série com temporadas e episódios (action=get_series_info).
 */
data class SeriesDetails(
    val seriesId: String,
    val title: String,
    val cover: String? = null,
    val backdrop: String? = null,
    val plot: String? = null,
    val rating: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val seasons: List<SeasonItem> = emptyList(),
    val episodesBySeason: Map<Int, List<EpisodeItem>> = emptyMap()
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

/**
 * Resultado do carregamento de detalhes de uma série com temporadas e episódios (action=get_series_info).
 */
sealed class SeriesDetailsResult {
    data class Success(
        val details: SeriesDetails
    ) : SeriesDetailsResult()

    data class Error(
        val displayMessage: String
    ) : SeriesDetailsResult()
}
