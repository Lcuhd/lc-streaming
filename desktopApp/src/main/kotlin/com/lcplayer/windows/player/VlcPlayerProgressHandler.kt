package com.lcplayer.windows.player

import com.lcplayer.windows.model.PlaybackSessionIdentity

/**
 * Controlador de eventos de sessão de reprodução para captura e taxa de salvamento do progresso.
 *
 * Funcionalidades:
 * 1. Limitação de taxa periódica baseada em relógio de tempo real (~10s).
 * 2. Disparo imediato em eventos críticos (Pausa, Seek concluído, Término natural e Fechamento/Exit).
 * 3. Geração de timestamps estritamente crescentes para evitar sobrescritas fora de ordem.
 */
class VlcPlayerProgressHandler(
    val session: PlaybackSessionIdentity,
    private val onSaveProgress: (session: PlaybackSessionIdentity, positionMs: Long, durationMs: Long, forceCompleted: Boolean, updatedAt: Long) -> Unit,
    initialWallClockTimeMs: Long = System.currentTimeMillis()
) {
    private var lastSavedWallClockTimeMs: Long = initialWallClockTimeMs
    private var lastSavedTimestamp: Long = initialWallClockTimeMs
    private var hasExited: Boolean = false

    fun onTimeChanged(
        newTimeMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        isUserSeeking: Boolean,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (session.listId.isBlank() || session.contentId.isBlank()) return
        if (!isPlaying || isUserSeeking || newTimeMs <= 0L || durationMs <= 0L) return
        if (nowWallClockMs - lastSavedWallClockTimeMs >= 10000L) {
            lastSavedWallClockTimeMs = nowWallClockMs
            saveNow(newTimeMs, durationMs, false, nowWallClockMs)
        }
    }

    fun onPause(
        positionMs: Long,
        durationMs: Long,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (session.listId.isBlank() || session.contentId.isBlank()) return
        if (positionMs <= 0L || durationMs <= 0L) return
        lastSavedWallClockTimeMs = nowWallClockMs
        saveNow(positionMs, durationMs, false, nowWallClockMs)
    }

    fun onSeekFinished(
        positionMs: Long,
        durationMs: Long,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (session.listId.isBlank() || session.contentId.isBlank()) return
        if (positionMs <= 0L || durationMs <= 0L) return
        lastSavedWallClockTimeMs = nowWallClockMs
        saveNow(positionMs, durationMs, false, nowWallClockMs)
    }

    fun onMediaFinished(
        durationMs: Long,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (session.listId.isBlank() || session.contentId.isBlank()) return
        if (durationMs <= 0L) return
        if (hasExited) return
        hasExited = true
        lastSavedWallClockTimeMs = nowWallClockMs
        saveNow(durationMs, durationMs, true, nowWallClockMs)
    }

    fun onPlayerExit(
        positionMs: Long,
        durationMs: Long,
        nowWallClockMs: Long = System.currentTimeMillis()
    ) {
        if (hasExited || session.listId.isBlank() || session.contentId.isBlank() || positionMs <= 0L || durationMs <= 0L) return
        hasExited = true
        saveNow(positionMs, durationMs, false, nowWallClockMs)
    }

    private fun saveNow(
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean,
        nowWallClockMs: Long
    ) {
        val eventTimestamp = Math.max(nowWallClockMs, lastSavedTimestamp + 1L)
        lastSavedTimestamp = eventTimestamp
        println("[LCPlayer ProgressHandler] saving session=${session.contentId}, pos=$positionMs, dur=$durationMs, completed=$forceCompleted, ts=$eventTimestamp")
        onSaveProgress(session, positionMs, durationMs, forceCompleted, eventTimestamp)
    }
}
