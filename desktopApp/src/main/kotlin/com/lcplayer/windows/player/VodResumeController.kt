package com.lcplayer.windows.player

import com.lcplayer.windows.model.ContentProgressItem

enum class ResumeState {
    LOADING,
    NO_RESUME,
    PENDING_SEEK,
    CONFIRMED,
    FAILED_FALLBACK
}

class VodResumeController(
    private val savedItem: ContentProgressItem?
) {
    var resumeState: ResumeState = ResumeState.LOADING
        private set

    var progressLoadCompleted: Boolean = false
        private set

    val resumePositionMs: Long = run {
        val item = savedItem
        if (item != null && !item.completed && !ContentProgressItem.isCompleted(item.positionMs, item.durationMs) && item.positionMs > 3000L) {
            item.positionMs
        } else {
            0L
        }
    }

    init {
        progressLoadCompleted = true
        resumeState = if (resumePositionMs > 0L) ResumeState.PENDING_SEEK else ResumeState.NO_RESUME
    }

    fun onPlaying() {
        if (resumeState == ResumeState.LOADING) {
            resumeState = if (resumePositionMs > 0L) ResumeState.PENDING_SEEK else ResumeState.NO_RESUME
        }
    }

    fun onTimeChanged(newTime: Long): Boolean {
        if (!progressLoadCompleted) return false

        if (resumeState == ResumeState.PENDING_SEEK && resumePositionMs > 0L) {
            if (newTime >= resumePositionMs - 5000L) {
                resumeState = ResumeState.CONFIRMED
            } else {
                return false
            }
        } else if (resumeState == ResumeState.LOADING) {
            resumeState = if (resumePositionMs > 0L) ResumeState.PENDING_SEEK else ResumeState.NO_RESUME
        }
        return true
    }

    fun onTimeoutFallback() {
        if (resumeState == ResumeState.PENDING_SEEK) {
            resumeState = ResumeState.FAILED_FALLBACK
        }
    }

    fun isSaveAuthorized(currentPos: Long): Boolean {
        if (!progressLoadCompleted) return false
        return when (resumeState) {
            ResumeState.CONFIRMED, ResumeState.NO_RESUME -> true
            ResumeState.FAILED_FALLBACK -> {
                // If seek failed / timed out, do not allow saving unless currentPos has reached or exceeded targetPos (with tolerance)
                if (resumePositionMs > 0L) {
                    currentPos >= resumePositionMs - 5000L
                } else {
                    true
                }
            }
            ResumeState.PENDING_SEEK, ResumeState.LOADING -> false
        }
    }
}
