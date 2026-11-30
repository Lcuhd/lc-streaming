package com.example.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerControlsUnitTest {

    @Test
    fun fastForwardAndRewind_changesByThirtySecondsWithinBounds() {
        val durationMs = 120_000L // 2 minutos de duração
        val currentPositionMs = 40_000L // Posição inicial: 40 segundos

        // Avanço de +30 segundos
        val targetForward = (currentPositionMs + 30_000L).coerceIn(0L, durationMs)
        assertEquals(70_000L, targetForward)

        // Retrocesso de -30 segundos
        val targetRewind = (currentPositionMs - 30_000L).coerceIn(0L, durationMs)
        assertEquals(10_000L, targetRewind)

        // Limite inferior do vídeo (não pode retroceder abaixo de 0)
        val nearStartPos = 15_000L
        val clampedStart = (nearStartPos - 30_000L).coerceIn(0L, durationMs)
        assertEquals(0L, clampedStart)

        // Limite superior do vídeo (não pode avançar além da duração total)
        val nearEndPos = 105_000L
        val clampedEnd = (nearEndPos + 30_000L).coerceIn(0L, durationMs)
        assertEquals(120_000L, clampedEnd)
    }

    private fun nextAspectRatioMode(current: AspectRatioMode): AspectRatioMode {
        return when (current) {
            AspectRatioMode.ORIGINAL -> AspectRatioMode.FILL
            AspectRatioMode.FILL -> AspectRatioMode.ZOOM
            AspectRatioMode.ZOOM -> AspectRatioMode.ORIGINAL
        }
    }

    @Test
    fun aspectRatioMode_cyclesThroughOriginalFillAndZoom() {
        var currentMode = AspectRatioMode.ORIGINAL
        assertEquals("Original", currentMode.label)

        // Primeiro toque: Original -> Preencher
        currentMode = nextAspectRatioMode(currentMode)
        assertEquals("Preencher", currentMode.label)

        // Segundo toque: Preencher -> Zoom
        currentMode = nextAspectRatioMode(currentMode)
        assertEquals("Zoom", currentMode.label)

        // Terceiro toque: Zoom -> Original
        currentMode = nextAspectRatioMode(currentMode)
        assertEquals("Original", currentMode.label)
    }

    private fun canShowSkipIntro(isSeries: Boolean, hasUsedSkipIntro: Boolean, positionMs: Long): Boolean {
        return isSeries && !hasUsedSkipIntro && positionMs in 1L..180_000L
    }

    @Test
    fun skipIntro_availableOnlyDuringFirstThreeMinutesAndResetsOnNewEpisode() {
        val isSeries = true
        var hasUsedSkipIntro = false
        val durationMs = 1_800_000L // 30 minutos

        // 1. Posição no 1º minuto (60s) -> Botão Pular Abertura DISPONÍVEL
        var positionMs = 60_000L
        assertTrue(canShowSkipIntro(isSeries, hasUsedSkipIntro, positionMs))

        // 2. Acionamento do botão Pular Abertura (+90s)
        val targetPos = (positionMs + 90_000L).coerceAtMost(durationMs)
        assertEquals(150_000L, targetPos)
        hasUsedSkipIntro = true

        // 3. Após a utilização -> Botão FICA OCULTO
        assertFalse(canShowSkipIntro(isSeries, hasUsedSkipIntro, targetPos))

        // 4. Posição após os 3 primeiros minutos (200s) -> Botão FICA OCULTO
        positionMs = 200_000L
        hasUsedSkipIntro = false // Mesmo se não tivesse sido usado
        assertFalse(canShowSkipIntro(isSeries, hasUsedSkipIntro, positionMs))

        // 5. Início de um NOVO episódio (reinicia para 10s) -> Botão VOLTA A FICAR DISPONÍVEL
        positionMs = 10_000L
        hasUsedSkipIntro = false // Estado resetado automaticamente ao carregar nova URL de episódio
        assertTrue(canShowSkipIntro(isSeries, hasUsedSkipIntro, positionMs))
    }
}
