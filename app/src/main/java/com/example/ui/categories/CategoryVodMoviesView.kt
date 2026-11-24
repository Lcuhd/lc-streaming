package com.example.ui.categories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import com.example.domain.model.VIRTUAL_FAVORITES_CATEGORY_ID
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.entity.SeriesProgressEntity
import com.example.domain.model.VodDetailsState
import com.example.domain.model.VodMovie
import com.example.domain.model.VodStreamsState
import com.example.domain.model.XtreamCategory
import com.example.ui.components.SearchFilterBar
import com.example.ui.components.tvFocusable
import com.example.util.SearchUtils
import com.example.ui.theme.AppCorners
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.StatusActiveText
import com.example.ui.theme.TvCardBackground
import com.example.ui.theme.TvFocusBorder
import com.example.ui.theme.TvPrimaryBlue
import com.example.ui.theme.TvSecondaryBlue
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceVariant
import com.example.ui.theme.TvTextMuted
import com.example.ui.theme.TvTextPrimary
import com.example.ui.theme.TvTextSecondary

/**
 * Visualização dos filmes VOD com tela de detalhes cinematográfica (Hero Backdrop + Assistir + Favoritar)
 * e suporte a layout integrado responsivo.
 */
@Composable
fun CategoryVodMoviesView(
    category: XtreamCategory,
    allCategories: List<XtreamCategory> = emptyList(),
    onSelectCategory: ((XtreamCategory) -> Unit)? = null,
    vodState: VodStreamsState?,
    vodDetailsState: VodDetailsState? = null,
    listTitle: String,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onOpenMovieDetails: ((VodMovie) -> Unit)? = null,
    onCloseMovieDetails: (() -> Unit)? = null,
    onRetryMovieDetails: (() -> Unit)? = null,
    onMovieClick: (VodMovie) -> Unit,
    onGetMovieProgress: (suspend (VodMovie) -> SeriesProgressEntity?)? = null,
    onIsFavorite: (suspend (String) -> Boolean)? = null,
    onToggleFavorite: (suspend (String) -> Boolean)? = null,
    completedMovieIds: Set<String> = emptySet(),
    isCategoryProtected: ((XtreamCategory) -> Boolean)? = null,
    isMovieProtectedInSearch: ((VodMovie) -> Boolean)? = null,
    searchCatalogMovies: List<VodMovie>? = null,
    isLoadingSearchCatalog: Boolean = false,
    onSearchCatalogNeeded: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {    val backButtonFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try {
            backButtonFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    val isLoading = vodState?.isLoading ?: true
    val movies = vodState?.movies ?: emptyList()
    val errorMessage = vodState?.errorMessage

    if (vodDetailsState != null) {
        val currentMovie = vodDetailsState.movie
        val recommendations = remember(movies, currentMovie.streamId) {
            if (movies.size <= 1) {
                emptyList()
            } else {
                val currentIndex = movies.indexOfFirst { it.streamId == currentMovie.streamId }
                val ordered = if (currentIndex >= 0) {
                    movies.drop(currentIndex + 1) + movies.take(currentIndex)
                } else {
                    movies
                }
                ordered.filter { it.streamId != currentMovie.streamId }.take(10)
            }
        }

        MovieDetailsView(
            movie = currentMovie,
            vodDetailsState = vodDetailsState,
            recommendations = recommendations,
            onRecommendationClick = { recMovie ->
                if (onOpenMovieDetails != null) {
                    onOpenMovieDetails(recMovie)
                } else {
                    onMovieClick(recMovie)
                }
            },
            onBackClick = { onCloseMovieDetails?.invoke() },
            onRetryClick = { onRetryMovieDetails?.invoke() },
            onPlayMovie = { movie ->
                onMovieClick(movie)
            },
            onGetMovieProgress = onGetMovieProgress,
            onIsFavorite = onIsFavorite,
            onToggleFavorite = onToggleFavorite
        )
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val isWideLayout = this.maxWidth >= 660.dp

            if (isWideLayout && allCategories.isNotEmpty()) {
                WideIntegratedVodMoviesView(
                    category = category,
                    allCategories = allCategories,
                    onSelectCategory = onSelectCategory,
                    movies = movies,
                    completedMovieIds = completedMovieIds,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    listTitle = listTitle,
                    onBackClick = onBackClick,
                    onRefreshClick = onRefreshClick,
                    onMovieClick = { movie ->
                        if (onOpenMovieDetails != null) {
                            onOpenMovieDetails(movie)
                        } else {
                            onMovieClick(movie)
                        }
                    },
                    isCategoryProtected = isCategoryProtected,
                    isMovieProtectedInSearch = isMovieProtectedInSearch,
                    searchCatalogMovies = searchCatalogMovies,
                    isLoadingSearchCatalog = isLoadingSearchCatalog,
                    onSearchCatalogNeeded = onSearchCatalogNeeded,
                    backFocusRequester = backButtonFocusRequester
                )
            } else {
                MobileVodMoviesView(
                    category = category,
                    allCategories = allCategories,
                    onSelectCategory = onSelectCategory,
                    movies = movies,
                    completedMovieIds = completedMovieIds,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    listTitle = listTitle,
                    onBackClick = onBackClick,
                    onRefreshClick = onRefreshClick,
                    onMovieClick = { movie ->
                        if (onOpenMovieDetails != null) {
                            onOpenMovieDetails(movie)
                        } else {
                            onMovieClick(movie)
                        }
                    },
                    isCategoryProtected = isCategoryProtected,
                    isMovieProtectedInSearch = isMovieProtectedInSearch,
                    searchCatalogMovies = searchCatalogMovies,
                    isLoadingSearchCatalog = isLoadingSearchCatalog,
                    onSearchCatalogNeeded = onSearchCatalogNeeded,
                    backFocusRequester = backButtonFocusRequester
                )
            }
        }
    }
}

/**
 * Tela de Detalhes Cinematográfica do Filme (Hero Backdrop + Assistir + Favoritar + Sinopse)
 */
@Composable
fun MovieDetailsView(
    movie: VodMovie,
    vodDetailsState: VodDetailsState? = null,
    recommendations: List<VodMovie> = emptyList(),
    onRecommendationClick: ((VodMovie) -> Unit)? = null,
    onBackClick: () -> Unit,
    onRetryClick: (() -> Unit)? = null,
    onPlayMovie: (VodMovie) -> Unit,
    onGetMovieProgress: (suspend (VodMovie) -> SeriesProgressEntity?)? = null,
    onIsFavorite: (suspend (String) -> Boolean)? = null,
    onToggleFavorite: (suspend (String) -> Boolean)? = null,
    modifier: Modifier = Modifier
) {
    var isFavorite by remember { mutableStateOf(false) }
    var movieProgress by remember { mutableStateOf<SeriesProgressEntity?>(null) }
    val backButtonFocusRequester = remember { FocusRequester() }
    val playButtonFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    val details = vodDetailsState?.details
    val isLoading = vodDetailsState?.isLoading ?: false
    val errorMessage = vodDetailsState?.errorMessage

    LaunchedEffect(movie.streamId) {
        if (onGetMovieProgress != null) {
            try {
                movieProgress = onGetMovieProgress(movie)
            } catch (_: Exception) {}
        }
        if (onIsFavorite != null) {
            try {
                isFavorite = onIsFavorite(movie.streamId)
            } catch (_: Exception) {}
        }
    }

    val isResumeAvailable = movieProgress != null &&
                            !movieProgress!!.completed &&
                            movieProgress!!.positionMs > 0 &&
                            movieProgress!!.positionMs < 0.92 * movieProgress!!.durationMs

    val watchButtonLabel = if (isResumeAvailable) {
        stringResource(R.string.btn_continue)
    } else {
        stringResource(R.string.btn_watch)
    }

    val heroImageModel = details?.backdrop
        ?: details?.movieImage
        ?: movie.streamIcon

    fun isValidMeta(value: String?): Boolean {
        if (value == null) return false
        val trimmed = value.trim()
        return trimmed.isNotBlank() && !trimmed.equals("null", ignoreCase = true)
    }

    val displayTitle = if (isValidMeta(details?.title)) details!!.title!!.trim() else movie.name
    val displayRating = if (isValidMeta(details?.rating)) details!!.rating!!.trim() else movie.rating
    val displayPlot = if (isValidMeta(details?.plot)) details!!.plot!!.trim() else "Sinopse não disponível."

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color(0xFF050810))) {
        val isWideLayout = this.maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isWideLayout) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(
                    start = if (isWideLayout) AppSpacing.xl else 16.dp,
                    top = AppSpacing.md,
                    end = if (isWideLayout) AppSpacing.xl else 16.dp,
                    bottom = if (isWideLayout) AppSpacing.md else 70.dp
                ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            // Hero Backdrop Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isWideLayout) 280.dp else 230.dp)
                    .clip(AppCorners.lg)
                    .background(Color(0xFF080D1A))
                    .border(1.dp, TvSurfaceVariant, AppCorners.lg)
            ) {
                if (!heroImageModel.isNullOrBlank()) {
                    AsyncImage(
                        model = heroImageModel,
                        contentDescription = "Backdrop de $displayTitle",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.placeholder_poster),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                // Overlay de Degradê Cinematográfico
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x33050810),
                                    Color(0x88050810),
                                    Color(0xFE050810)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xF0050810),
                                    Color(0x77050810),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Botão Voltar sobreposto no canto superior esquerdo
                Box(
                    modifier = Modifier
                        .padding(AppSpacing.md)
                        .size(38.dp)
                        .clip(AppCorners.md)
                        .background(Color(0x88000000))
                        .border(1.dp, Color(0x33FFFFFF), AppCorners.md)
                        .tvFocusable(
                            shape = AppCorners.md,
                            focusBorderColor = Color.White,
                            onClick = onBackClick
                        )
                        .focusRequester(backButtonFocusRequester),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Conteúdo Hero (WIDE / TV Apenas: Título, Nota, Ações e Metadados sobrepostos)
                if (isWideLayout) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(AppSpacing.lg),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // Metadados
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!displayRating.isNullOrBlank() && displayRating != "0") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFFFC107),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = displayRating,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(AppCorners.xs)
                                    .background(Color(0x330084FF))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = (movie.containerExtension ?: "MP4").uppercase(),
                                    color = TvSecondaryBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            val genreStr = details?.genre
                            if (!genreStr.isNullOrBlank()) {
                                Text(
                                    text = "• $genreStr",
                                    color = TvTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val relDateStr = details?.releaseDate
                            if (!relDateStr.isNullOrBlank()) {
                                Text(
                                    text = "• $relDateStr",
                                    color = TvTextMuted,
                                    fontSize = 12.sp
                                )
                            }

                            val durStr = details?.duration
                            if (!durStr.isNullOrBlank()) {
                                Text(
                                    text = "• $durStr",
                                    color = TvTextMuted,
                                    fontSize = 12.sp
                                )
                            }

                            val ageRatingStr = details?.ageRating
                            if (!ageRatingStr.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(AppCorners.xs)
                                        .background(Color(0x22FFFFFF))
                                        .border(1.dp, Color(0x44FFFFFF), AppCorners.xs)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = ageRatingStr,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Botões de Ação: [ Assistir ] + [ Favoritar ♥ ]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Botão Principal "Assistir"
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(AppCorners.md)
                                    .background(TvPrimaryBlue)
                                    .tvFocusable(
                                        shape = AppCorners.md,
                                        focusBorderColor = Color.White,
                                        focusedScale = 1.05f,
                                        onClick = { onPlayMovie(movie) }
                                    )
                                    .focusRequester(playButtonFocusRequester)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = watchButtonLabel,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Botão Secundário "Favoritar"
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(AppCorners.md)
                                    .background(if (isFavorite) Color(0x33FF3D71) else TvSurface)
                                    .border(1.dp, if (isFavorite) Color(0xFFFF3D71) else TvSurfaceVariant, AppCorners.md)
                                    .tvFocusable(
                                        shape = AppCorners.md,
                                        focusBorderColor = Color.White,
                                        onClick = {
                                            coroutineScope.launch {
                                                if (onToggleFavorite != null) {
                                                    try {
                                                        isFavorite = onToggleFavorite(movie.streamId)
                                                    } catch (_: Exception) {}
                                                } else {
                                                    isFavorite = !isFavorite
                                                }
                                            }
                                        }
                                    )
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = stringResource(R.string.btn_favorite),
                                        tint = if (isFavorite) Color(0xFFFF3D71) else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isFavorite) stringResource(R.string.btn_favorited) else stringResource(R.string.btn_favorite),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // NOVO BLOCO MOBILE EXCLUSIVO ABAIXO DO HERO
            if (!isWideLayout) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Linha 1: Título do Filme (Esquerda) + Estrela Favorito (Direita)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(if (isFavorite) Color(0x33FFC107) else Color(0x11FFFFFF))
                                .border(1.dp, if (isFavorite) Color(0xFFFFC107) else Color(0x33FFFFFF), CircleShape)
                                .clickable {
                                    coroutineScope.launch {
                                        if (onToggleFavorite != null) {
                                            try {
                                                isFavorite = onToggleFavorite(movie.streamId)
                                            } catch (_: Exception) {}
                                        } else {
                                            isFavorite = !isFavorite
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = "Favoritar filme",
                                tint = if (isFavorite) Color(0xFFFFC107) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Linhas de Metadados Organizadas (Sem formato MP4/MKV no Mobile e Sem "null")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Primeira linha de metadados: Nota e Classificação Etária
                        val ageRatingStr = if (isValidMeta(details?.ageRating)) details!!.ageRating!!.trim() else null
                        val hasRating = isValidMeta(displayRating) && displayRating != "0"

                        if (hasRating || ageRatingStr != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (hasRating) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = Color(0xFFFFC107),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = displayRating!!,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (ageRatingStr != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(AppCorners.xs)
                                            .background(Color(0x22FFFFFF))
                                            .border(1.dp, Color(0x44FFFFFF), AppCorners.xs)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = ageRatingStr,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        // Segunda linha: Ano/Data e Duração (se disponíveis e válidos)
                        val relDateStr = if (isValidMeta(details?.releaseDate)) details!!.releaseDate!!.trim() else null
                        val durStr = if (isValidMeta(details?.duration)) details!!.duration!!.trim() else null
                        if (relDateStr != null || durStr != null) {
                            val dateAndDurText = listOfNotNull(relDateStr, durStr).joinToString("  •  ")
                            Text(
                                text = dateAndDurText,
                                color = TvTextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Terceira linha: Gênero (se disponível e válido)
                        val genreStr = if (isValidMeta(details?.genre)) details!!.genre!!.trim() else null
                        if (genreStr != null) {
                            Text(
                                text = genreStr,
                                color = TvTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Botão Principal "Assistir / Continuar" em Linha Própria no Mobile
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(AppCorners.md)
                            .background(TvPrimaryBlue)
                            .clickable { onPlayMovie(movie) },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = watchButtonLabel,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Indicador Discreto de Carregamento de Metadados
            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppCorners.md)
                        .background(Color(0x220084FF))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = TvSecondaryBlue,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "Carregando informações adicionais do filme...",
                        color = TvSecondaryBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Indicador Discreto de Erro no Carregamento dos Detalhes
            if (errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppCorners.md)
                        .background(Color(0x22FF5252))
                        .border(1.dp, Color(0x44FF5252), AppCorners.md)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage,
                            color = Color(0xFFFF5252),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (onRetryClick != null) {
                        Box(
                            modifier = Modifier
                                .clip(AppCorners.xs)
                                .background(TvPrimaryBlue)
                                .clickable { onRetryClick() }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tentar novamente",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Bloco de Sinopse
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppCorners.lg)
                    .background(TvCardBackground)
                    .border(1.dp, TvSurfaceVariant, AppCorners.lg)
                    .padding(AppSpacing.lg)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.lbl_synopsis),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = displayPlot,
                        color = TvTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            // Bloco de Elenco (Se disponível)
            val castStr = details?.cast
            if (!castStr.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppCorners.lg)
                        .background(TvCardBackground)
                        .border(1.dp, TvSurfaceVariant, AppCorners.lg)
                        .padding(AppSpacing.lg)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Elenco",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = castStr,
                            color = TvTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Bloco de Direção (Se disponível)
            val dirStr = details?.director
            if (!dirStr.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppCorners.lg)
                        .background(TvCardBackground)
                        .border(1.dp, TvSurfaceVariant, AppCorners.lg)
                        .padding(AppSpacing.lg)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Direção",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = dirStr,
                            color = TvTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Seção de Recomendações: "Você também pode gostar" (Mobile)
            if (!isWideLayout && recommendations.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Você também pode gostar",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(recommendations, key = { it.streamId }) { recMovie ->
                            RecommendedMovieCardItem(
                                movie = recMovie,
                                onClick = { onRecommendationClick?.invoke(recMovie) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendedMovieCardItem(
    movie: VodMovie,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(110.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(TvCardBackground)
            .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusBorderColor = TvFocusBorder,
                focusedScale = 1.05f,
                onClick = onClick
            )
            .padding(6.dp)
            .testTag("recommended_movie_card_${movie.streamId}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF142033)),
            contentAlignment = Alignment.Center
        ) {
            if (!movie.streamIcon.isNullOrBlank()) {
                AsyncImage(
                    model = movie.streamIcon,
                    contentDescription = "Capa do filme recomendado ${movie.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.placeholder_poster),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = movie.name,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp
        )
    }
}

/**
 * Tela Integrada de Filmes para Telas Largas / TV 16:9 / Landscape:
 * Coluna 1: Categorias de Filmes | Coluna 2: Catálogo de Filmes com Capas.
 */
@Composable
private fun WideIntegratedVodMoviesView(
    category: XtreamCategory,
    allCategories: List<XtreamCategory>,
    onSelectCategory: ((XtreamCategory) -> Unit)?,
    movies: List<VodMovie>,
    completedMovieIds: Set<String> = emptySet(),
    isLoading: Boolean,
    errorMessage: String?,
    listTitle: String,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onMovieClick: (VodMovie) -> Unit,
    isCategoryProtected: ((XtreamCategory) -> Boolean)? = null,
    isMovieProtectedInSearch: ((VodMovie) -> Boolean)? = null,
    searchCatalogMovies: List<VodMovie>? = null,
    isLoadingSearchCatalog: Boolean = false,
    onSearchCatalogNeeded: (String) -> Unit = {},
    backFocusRequester: FocusRequester
) {
    var categorySearchQuery by remember { mutableStateOf("") }
    var movieSearchQuery by remember(category.categoryId) { mutableStateOf("") }
    val isCatProtected = isCategoryProtected?.invoke(category) == true

    val filteredCategories = remember(allCategories, categorySearchQuery) {
        if (categorySearchQuery.isBlank()) allCategories
        else allCategories.filter { SearchUtils.matchesSearchQuery(it.categoryName, categorySearchQuery) }
    }

    LaunchedEffect(movieSearchQuery, searchCatalogMovies == null) {
        if (movieSearchQuery.trim().length >= 2) {
            onSearchCatalogNeeded(movieSearchQuery)
        }
    }

    val filteredMovies = remember(
        movies,
        movieSearchQuery,
        searchCatalogMovies,
        category.categoryId,
        isCatProtected,
        isMovieProtectedInSearch
    ) {
        when {
            isCatProtected -> emptyList()

            movieSearchQuery.isNotBlank() -> {
                val baseMovies = searchCatalogMovies ?: movies

                baseMovies.filter { movie ->
                    isMovieProtectedInSearch?.invoke(movie) != true &&
                            SearchUtils.matchesSearchQuery(movie.name, movieSearchQuery)
                }
            }

            category.categoryId == VIRTUAL_FAVORITES_CATEGORY_ID -> {
                movies.filter { movie ->
                    isMovieProtectedInSearch?.invoke(movie) != true
                }
            }

            else -> movies
        }
    }
        if (isCatProtected) {
            emptyList()
        } else if (category.categoryId == VIRTUAL_FAVORITES_CATEGORY_ID) {
            movies.filter { movie ->
                val isProtected = isMovieProtectedInSearch?.invoke(movie) == true
                if (isProtected) {
                    false
                } else {
                    if (movieSearchQuery.isBlank()) true
                    else SearchUtils.matchesSearchQuery(movie.name, movieSearchQuery)
                }
            }
        } else if (movieSearchQuery.isNotBlank()) {
            movies.filter { movie ->
                val isProtected = isMovieProtectedInSearch?.invoke(movie) == true
                if (isProtected) {
                    false
                } else {
                    SearchUtils.matchesSearchQuery(movie.name, movieSearchQuery)
                }
            }
        } else {
            movies
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = AppSpacing.xl, top = AppSpacing.md, end = AppSpacing.xl, bottom = AppSpacing.md)
    ) {
        VodIntegratedTopBar(
            categoryName = category.categoryName,
            movieCount = movies.size,
            isLoading = isLoading,
            listTitle = listTitle,
            onBackClick = onBackClick,
            onRefreshClick = onRefreshClick,
            backFocusRequester = backFocusRequester
        )

        Spacer(modifier = Modifier.height(AppSpacing.md))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)
        ) {
            Box(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .clip(AppCorners.lg)
                    .background(TvCardBackground)
                    .border(1.dp, TvSurfaceVariant, AppCorners.lg)
                    .padding(AppSpacing.md)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    Text(
                        text = "CATEGORIAS",
                        color = TvTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )

                    SearchFilterBar(
                        query = categorySearchQuery,
                        onQueryChange = { categorySearchQuery = it },
                        placeholderText = "Filtrar...",
                            tvMode = true
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredCategories, key = { it.categoryId }) { catItem ->
                            val isSelected = catItem.categoryId == category.categoryId
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(AppCorners.md)
                                    .background(if (isSelected) TvPrimaryBlue else TvSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color.White else TvSurfaceVariant,
                                        shape = AppCorners.md
                                    )
                                    .tvFocusable(
                                        shape = AppCorners.md,
                                        focusBorderColor = Color.White,
                                        onClick = { onSelectCategory?.invoke(catItem) }
                                    )
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = catItem.categoryName,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchFilterBar(
                        query = movieSearchQuery,
                        onQueryChange = { movieSearchQuery = it },
                        placeholderText = "Filtrar filmes...",
                            tvMode = true
                    )

                    when {
                        !isCatProtected && movieSearchQuery.trim().length >= 2 && isLoadingSearchCatalog -> {
                            VodLoadingView(categoryName = "Pesquisa geral de Filmes")
                        }

                        isLoading && movies.isEmpty() -> {
                            VodLoadingView(categoryName = category.categoryName)
                        }
                        isCatProtected -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(AppCorners.md)
                                    .tvFocusable(
                                        shape = AppCorners.md,
                                        focusBorderColor = TvFocusBorder,
                                        focusedScale = 1.02f,
                                        onClick = { onSelectCategory?.invoke(category) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = TvSecondaryBlue,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "🔒 Conteúdo protegido!",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Pressione OK para liberar com PIN",
                                        color = TvTextMuted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        errorMessage != null && movies.isEmpty() -> {
                            VodErrorView(
                                errorMessage = errorMessage,
                                onRetry = onRefreshClick,
                                onBack = onBackClick
                            )
                        }
                        filteredMovies.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (movieSearchQuery.isNotBlank()) stringResource(R.string.msg_no_results_found) else "Nenhum filme encontrado",
                                    color = TvTextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        else -> {
                            VodMoviesGridView(
                                movies = filteredMovies,
                                completedMovieIds = completedMovieIds,
                                onMovieClick = onMovieClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VodIntegratedTopBar(
    categoryName: String,
    movieCount: Int,
    isLoading: Boolean,
    listTitle: String,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    backFocusRequester: FocusRequester
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(AppCorners.md)
                    .background(TvSurface)
                    .border(1.dp, TvSurfaceVariant, AppCorners.md)
                    .tvFocusable(
                        shape = AppCorners.md,
                        focusBorderColor = TvFocusBorder,
                        focusedScale = 1.08f,
                        onClick = onBackClick
                    )
                    .focusRequester(backFocusRequester)
                    .testTag("btn_back_to_home"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Voltar para Home",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = "FILMES",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )

            Text(
                text = "•",
                color = TvTextMuted,
                fontSize = 14.sp
            )

            Text(
                text = categoryName,
                color = TvSecondaryBlue,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = if (isLoading) "(Carregando...)" else "($movieCount títulos)",
                color = TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(AppCorners.pill)
                    .background(Color(0x1A00C853))
                    .border(1.dp, Color(0x3300C853), AppCorners.pill)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = listTitle.ifBlank { "Servidor" },
                    color = TvTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(StatusActiveText)
                )
            }

            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(AppCorners.md)
                    .background(TvSurface)
                    .border(1.dp, TvSurfaceVariant, AppCorners.md)
                    .tvFocusable(
                        shape = AppCorners.md,
                        focusBorderColor = TvFocusBorder,
                        focusedScale = 1.05f,
                        onClick = onRefreshClick
                    )
                    .padding(horizontal = 12.dp)
                    .testTag("btn_refresh_vod_movies"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar filmes",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "Atualizar",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileVodMoviesView(
    category: XtreamCategory,
    allCategories: List<XtreamCategory>,
    onSelectCategory: ((XtreamCategory) -> Unit)?,
    movies: List<VodMovie>,
    completedMovieIds: Set<String> = emptySet(),
    isLoading: Boolean,
    errorMessage: String?,
    listTitle: String,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onMovieClick: (VodMovie) -> Unit,
    isCategoryProtected: ((XtreamCategory) -> Boolean)? = null,
    isMovieProtectedInSearch: ((VodMovie) -> Boolean)? = null,
    searchCatalogMovies: List<VodMovie>? = null,
    isLoadingSearchCatalog: Boolean = false,
    onSearchCatalogNeeded: (String) -> Unit = {},
    backFocusRequester: FocusRequester
) {
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember(category.categoryId) { mutableStateOf("") }
    val isCatProtected = isCategoryProtected?.invoke(category) == true

    LaunchedEffect(searchQuery, searchCatalogMovies == null) {
        if (searchQuery.trim().length >= 2) {
            onSearchCatalogNeeded(searchQuery)
        }
    }

    val filteredMovies = remember(
        movies,
        searchQuery,
        searchCatalogMovies,
        category.categoryId,
        isCatProtected,
        isMovieProtectedInSearch
    ) {
        when {
            isCatProtected -> emptyList()

            searchQuery.isNotBlank() -> {
                val baseMovies = searchCatalogMovies ?: movies

                baseMovies.filter { movie ->
                    isMovieProtectedInSearch?.invoke(movie) != true &&
                            SearchUtils.matchesSearchQuery(movie.name, searchQuery)
                }
            }

            category.categoryId == VIRTUAL_FAVORITES_CATEGORY_ID -> {
                movies.filter { movie ->
                    isMovieProtectedInSearch?.invoke(movie) != true
                }
            }

            else -> movies
        }
    }
        if (isCatProtected) {
            emptyList()
        } else if (category.categoryId == VIRTUAL_FAVORITES_CATEGORY_ID) {
            movies.filter { movie ->
                val isProtected = isMovieProtectedInSearch?.invoke(movie) == true
                if (isProtected) {
                    false
                } else {
                    if (searchQuery.isBlank()) true
                    else SearchUtils.matchesSearchQuery(movie.name, searchQuery)
                }
            }
        } else if (searchQuery.isNotBlank()) {
            movies.filter { movie ->
                val isProtected = isMovieProtectedInSearch?.invoke(movie) == true
                if (isProtected) {
                    false
                } else {
                    SearchUtils.matchesSearchQuery(movie.name, searchQuery)
                }
            }
        } else {
            movies
        }


    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp)
    ) {
        // Top Bar com Título "FILMES", Lupa, Atualizar e Voltar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvSurface)
                        .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                        .clickable { onBackClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.btn_back),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.nav_movies),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSearchActive) TvPrimaryBlue else TvSurface)
                        .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                        .clickable { isSearchActive = !isSearchActive },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Pesquisar",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvSurface)
                        .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                        .clickable { onRefreshClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Atualizar",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isSearchActive) {
            SearchFilterBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholderText = "Pesquisar filmes de ${category.categoryName}..."
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Faixa Horizontal de Categorias (Chips Scrolláveis)
        if (allCategories.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(allCategories, key = { it.categoryId }) { catItem ->
                    val isSelected = catItem.categoryId == category.categoryId
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(AppCorners.pill)
                            .background(if (isSelected) TvPrimaryBlue else TvSurface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color.White else TvSurfaceVariant,
                                shape = AppCorners.pill
                            )
                            .clickable {
                                searchQuery = ""
                                onSelectCategory?.invoke(catItem)
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = catItem.categoryName,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Grade de Capas dos Filmes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                !isCatProtected && searchQuery.trim().length >= 2 && isLoadingSearchCatalog -> {
                    VodLoadingView(categoryName = "Pesquisa geral de Filmes")
                }

                isLoading && movies.isEmpty() -> {
                    VodLoadingView(categoryName = category.categoryName)
                }
                isCatProtected -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectCategory?.invoke(category) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "🔒 Conteúdo protegido!",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Toque para liberar com PIN",
                                color = TvTextMuted,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                errorMessage != null && movies.isEmpty() -> {
                    VodErrorView(
                        errorMessage = errorMessage,
                        onRetry = onRefreshClick,
                        onBack = onBackClick
                    )
                }
                filteredMovies.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (searchQuery.isNotBlank()) stringResource(R.string.msg_no_results_found) else stringResource(R.string.msg_no_movies_found),
                            color = TvTextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                else -> {
                    VodMoviesGridView(
                        movies = filteredMovies,
                        completedMovieIds = completedMovieIds,
                        onMovieClick = onMovieClick
                    )
                }
            }
        }
    }
}

@Composable
private fun VodTopBar(
    categoryName: String,
    movieCount: Int,
    isLoading: Boolean,
    listTitle: String,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    backFocusRequester: FocusRequester
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvSurface)
                    .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        focusBorderColor = TvFocusBorder,
                        focusedScale = 1.08f,
                        onClick = onBackClick
                    )
                    .focusRequester(backFocusRequester)
                    .testTag("btn_back_to_movie_categories"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Voltar",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF142033)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column {
                Text(
                    text = categoryName,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isLoading) "Carregando filmes..." else "$movieCount filmes disponíveis",
                    color = TvTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x1A00C853))
                    .border(1.dp, Color(0x3300C853), RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = listTitle.ifBlank { "Servidor" },
                    color = TvTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(StatusActiveText)
                )
            }

            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvSurface)
                    .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        focusBorderColor = TvFocusBorder,
                        focusedScale = 1.05f,
                        onClick = onRefreshClick
                    )
                    .padding(horizontal = 12.dp)
                    .testTag("btn_refresh_vod_movies"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar filmes",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "Atualizar",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun VodMoviesGridView(
    movies: List<VodMovie>,
    completedMovieIds: Set<String> = emptySet(),
    onMovieClick: (VodMovie) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 130.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 70.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(
            items = movies,
            key = { index, movie -> "${movie.streamId}_$index" }
        ) { _, movie ->
            VodMovieCardItem(
                movie = movie,
                isCompleted = movie.streamId in completedMovieIds,
                onClick = { onMovieClick(movie) }
            )
        }
    }
}

@Composable
private fun VodMovieCardItem(
    movie: VodMovie,
    isCompleted: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TvCardBackground)
            .border(1.dp, TvSurfaceVariant, RoundedCornerShape(12.dp))
            .tvFocusable(
                shape = RoundedCornerShape(12.dp),
                focusBorderColor = TvFocusBorder,
                focusedScale = 1.05f,
                onClick = onClick
            )
            .padding(8.dp)
            .testTag("vod_movie_card_${movie.streamId}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF142033)),
            contentAlignment = Alignment.Center
        ) {
            if (!movie.streamIcon.isNullOrBlank()) {
                AsyncImage(
                    model = movie.streamIcon,
                    contentDescription = "Capa do filme ${movie.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = TvTextSecondary,
                    modifier = Modifier.size(36.dp)
                )
            }

            // Indicador discreto de Conteúdo Concluído (✓ Verde) no canto superior esquerdo
            if (isCompleted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xDD00C853))
                        .border(1.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Assistido",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            if (movie.rating != null && movie.rating != "0" && movie.rating.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xDD0F1826))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC107),
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = movie.rating,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = movie.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VodLoadingView(categoryName: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                color = TvPrimaryBlue,
                strokeWidth = 3.dp,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "Buscando filmes de $categoryName...",
                color = TvTextSecondary,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun VodErrorView(
    errorMessage: String,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = Color(0xFFFF5252),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = errorMessage,
                color = TvTextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvPrimaryBlue)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            onClick = onRetry
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Tentar Novamente", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvSurface)
                        .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            onClick = onBack
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Voltar", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun VodEmptyView(
    categoryName: String,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Movie,
                contentDescription = null,
                tint = TvTextMuted,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "Nenhum filme encontrado nesta categoria",
                color = TvTextMuted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvSurface)
                    .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        onClick = onBack
                    )
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "Voltar para Categorias", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
