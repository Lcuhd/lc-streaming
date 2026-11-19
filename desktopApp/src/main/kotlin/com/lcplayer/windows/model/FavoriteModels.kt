package com.lcplayer.windows.model

import java.net.URLEncoder

enum class FavoriteContentType {
    LIVE_TV,
    VOD,
    SERIES
}

/**
 * Representa um item favorito persistido localmente no Windows.
 * Armazena estritamente referências de identificação e tipo (sem capas, títulos, URLs ou credenciais).
 */
data class FavoriteItem(
    val listId: String,
    val contentType: FavoriteContentType,
    val contentId: String,
    val favoriteKey: String = buildFavoriteKey(listId, contentType, contentId)
) {
    companion object {
        fun buildFavoriteKey(listId: String, contentType: FavoriteContentType, contentId: String): String {
            val encList = try {
                URLEncoder.encode(listId.trim(), "UTF-8")
            } catch (_: Exception) {
                listId.trim()
            }
            val encContent = try {
                URLEncoder.encode(contentId.trim(), "UTF-8")
            } catch (_: Exception) {
                contentId.trim()
            }
            return "$encList:${contentType.name}:$encContent"
        }
    }
}
