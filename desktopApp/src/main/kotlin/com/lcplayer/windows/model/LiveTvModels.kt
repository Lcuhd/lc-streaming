package com.lcplayer.windows.model

/**
 * Resumo sanitizado de uma categoria de TV ao vivo (sem dados de autenticação ou credenciais).
 */
data class XtreamCategorySummary(
    val id: String,
    val name: String
)

/**
 * Resumo sanitizado de um canal de TV ao vivo (sem dados de autenticação ou credenciais).
 */
data class LiveStreamChannelSummary(
    val streamId: String,
    val name: String,
    val streamIcon: String?,
    val categoryId: String,
    val num: Int?
)

/**
 * Resultado da consulta de categorias de TV ao vivo.
 */
sealed class LiveCategoriesResult {
    data class Success(
        val categories: List<XtreamCategorySummary>
    ) : LiveCategoriesResult()

    data class AuthError(
        val displayMessage: String
    ) : LiveCategoriesResult()

    data class NetworkError(
        val displayMessage: String,
        val isTimeout: Boolean = false
    ) : LiveCategoriesResult()
}

/**
 * Resultado da consulta de canais de TV ao vivo por categoria.
 */
sealed class LiveStreamsResult {
    data class Success(
        val categoryId: String,
        val categoryName: String,
        val channels: List<LiveStreamChannelSummary>
    ) : LiveStreamsResult()

    data class AuthError(
        val displayMessage: String,
        val categoryId: String
    ) : LiveStreamsResult()

    data class NetworkError(
        val displayMessage: String,
        val categoryId: String,
        val isTimeout: Boolean = false
    ) : LiveStreamsResult()
}
