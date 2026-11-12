package com.lcplayer.windows.model

/**
 * Modelo de apresentação leve para itens da seção "Continuar assistindo" na Home.
 *
 * NOTA DE ARQUITETURA E SEGURANÇA:
 * Encapsula o `ContentProgressItem` persistido localmente associando-o aos metadados do catálogo
 * em memória (`title`, `coverUrl`, `rating`, `containerExtension`).
 * NUNCA armazena URLs de reprodução, senhas, DNS ou credenciais.
 */
data class ContinueWatchingItem(
    val progressItem: ContentProgressItem,
    val title: String,
    val coverUrl: String? = null,
    val rating: String? = null,
    val containerExtension: String? = "mp4"
) {
    /**
     * Calcula o progresso relativo de 0.0f a 1.0f (0% a 100%).
     */
    val progressPercent: Float
        get() = if (progressItem.durationMs > 0L) {
            (progressItem.positionMs.toFloat() / progressItem.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    /**
     * Calcula o tempo restante de reprodução em milissegundos.
     */
    val remainingTimeMs: Long
        get() = (progressItem.durationMs - progressItem.positionMs).coerceAtLeast(0L)
}
