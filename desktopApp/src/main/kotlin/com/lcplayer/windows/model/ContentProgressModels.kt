package com.lcplayer.windows.model

import java.net.URLDecoder
import java.net.URLEncoder

enum class ProgressContentType {
    VOD,
    SERIES
}

/**
 * Identidade imutável da sessão de reprodução em execução no player.
 */
data class PlaybackSessionIdentity(
    val listId: String,
    val contentType: ProgressContentType,
    val contentId: String,
    val episodeId: String? = null
) {
    val progressKey: String get() = ContentProgressItem.buildProgressKey(listId, contentType, contentId, episodeId)
}

/**
 * Modelo de progresso de reprodução local para Filmes VOD e episódios de Séries.
 *
 * NOTA DE SEGURANÇA E PRIVACIDADE:
 * NUNCA armazena URLs de reprodução, DNS, usuário, senha ou tokens.
 * Armazena estritamente referências de identificação e métricas de tempo.
 */
data class ContentProgressItem(
    val listId: String,
    val contentType: ProgressContentType,
    val contentId: String,
    val episodeId: String? = null,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAt: Long = System.currentTimeMillis(),
    val progressKey: String = buildProgressKey(listId, contentType, contentId, episodeId)
) {
    companion object {
        private fun encodeSegment(segment: String): String {
            return try {
                URLEncoder.encode(segment.trim(), "UTF-8")
            } catch (_: Exception) {
                segment.trim().replace(":", "%3A")
            }
        }

        fun decodeSegment(encoded: String): String {
            return try {
                URLDecoder.decode(encoded.trim(), "UTF-8")
            } catch (_: Exception) {
                encoded.trim().replace("%3A", ":")
            }
        }

        /**
         * Gera a chave composta determinística e inequívoca codificando cada segmento.
         * Garante que identificadores contendo dois-pontos (:) ou caracteres especiais
         * não gerem colisões entre parâmetros ou entre listas diferentes.
         */
        fun buildProgressKey(
            listId: String,
            contentType: ProgressContentType,
            contentId: String,
            episodeId: String? = null
        ): String {
            val encList = encodeSegment(listId)
            val encContent = encodeSegment(contentId)
            val encEpisode = encodeSegment(episodeId.orEmpty())
            return "$encList:${contentType.name}:$encContent:$encEpisode"
        }

        /**
         * Calcula o status de conclusão com base na regra de 92% da duração total válida.
         * Se a duração for zerada ou inválida (<= 0), NUNCA marca como concluído automaticamente.
         */
        fun isCompleted(positionMs: Long, durationMs: Long, forceCompleted: Boolean = false): Boolean {
            if (forceCompleted) return true
            if (durationMs <= 0L || positionMs < 0L) return false
            return positionMs >= (0.92 * durationMs)
        }
    }
}
