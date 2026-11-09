package com.lcplayer.windows.player

import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VodResumeControllerTest {

    @Test
    fun test40MinuteHistoryLoadedAsPendingSeek() {
        val fortyMinutesMs = 40L * 60L * 1000L // 2,400,000 ms
        val item = ContentProgressItem(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie1",
            positionMs = fortyMinutesMs,
            durationMs = 6000000L,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )

        val controller = VodResumeController(item)
        assertEquals(fortyMinutesMs, controller.resumePositionMs)
        assertEquals(ResumeState.PENDING_SEEK, controller.resumeState)
        assertTrue(controller.progressLoadCompleted)
    }

    @Test
    fun test4SecondEventBlockedDuringPendingSeek() {
        val fortyMinutesMs = 2400000L
        val item = ContentProgressItem(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie1",
            positionMs = fortyMinutesMs,
            durationMs = 6000000L,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )

        val controller = VodResumeController(item)
        // 4 seconds event during pending seek
        val authorizedBeforeSeek = controller.isSaveAuthorized(4000L)
        assertFalse(authorizedBeforeSeek, "Saving 4 seconds during pending seek must be blocked")

        val timeProcessed = controller.onTimeChanged(4000L)
        assertFalse(timeProcessed, "TimeChanged below target tolerance must be ignored/blocked")
        assertEquals(ResumeState.PENDING_SEEK, controller.resumeState)
        assertFalse(controller.isSaveAuthorized(4000L))
    }

    @Test
    fun testTimeoutFallbackPreservesCheckpoint() {
        val fortyMinutesMs = 2400000L
        val item = ContentProgressItem(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie1",
            positionMs = fortyMinutesMs,
            durationMs = 6000000L,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )

        val controller = VodResumeController(item)
        // Simulate seek timeout/failure
        controller.onTimeoutFallback()
        assertEquals(ResumeState.FAILED_FALLBACK, controller.resumeState)

        // Event at 10 seconds (playback restarted from 0 due to failed seek)
        val authorizedAt10s = controller.isSaveAuthorized(10000L)
        assertFalse(authorizedAt10s, "Failed fallback must NOT authorize saving at 10 seconds, preserving 40-minute checkpoint")
    }

    @Test
    fun testSeekConfirmedNear40MinutesAllowsSaving() {
        val fortyMinutesMs = 2400000L
        val item = ContentProgressItem(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie1",
            positionMs = fortyMinutesMs,
            durationMs = 6000000L,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )

        val controller = VodResumeController(item)
        // Seek confirmed at target - 2s (within 5s tolerance)
        val targetSeekTime = fortyMinutesMs - 2000L
        val timeProcessed = controller.onTimeChanged(targetSeekTime)
        assertTrue(timeProcessed)
        assertEquals(ResumeState.CONFIRMED, controller.resumeState)

        // Saving allowed after confirmation
        assertTrue(controller.isSaveAuthorized(targetSeekTime))
    }

    @Test
    fun testContentWithoutHistoryAllowsNormalSaving() {
        val controller = VodResumeController(null)
        assertEquals(0L, controller.resumePositionMs)
        assertEquals(ResumeState.NO_RESUME, controller.resumeState)
        assertTrue(controller.progressLoadCompleted)

        // Normal saving allowed immediately
        assertTrue(controller.isSaveAuthorized(5000L))
    }

    @Test
    fun testProgressHandlerIntegrationWithAuthorizationGuard() {
        val fortyMinutesMs = 2400000L
        val item = ContentProgressItem(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie1",
            positionMs = fortyMinutesMs,
            durationMs = 6000000L,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )

        val controller = VodResumeController(item)
        val savedRecords = mutableListOf<Long>()

        val session = PlaybackSessionIdentity("list1", ProgressContentType.VOD, "movie1")
        val progressHandler = VlcPlayerProgressHandler(
            session = session,
            onSaveProgress = { _, pos, _, _, _ ->
                if (controller.isSaveAuthorized(pos)) {
                    savedRecords.add(pos)
                }
            }
        )

        // Try pausing or seeking at 4 seconds while pending seek
        progressHandler.onPause(4000L, 6000000L)
        progressHandler.onSeekFinished(4000L, 6000000L)
        progressHandler.onPlayerExit(4000L, 6000000L)

        assertTrue(savedRecords.isEmpty(), "All save attempts during pending seek must be blocked")

        // Confirm seek near 40 minutes
        controller.onTimeChanged(fortyMinutesMs - 1000L)

        // Now pause / save should be authorized
        progressHandler.onPause(fortyMinutesMs - 1000L, 6000000L)
        assertEquals(1, savedRecords.size)
        assertEquals(fortyMinutesMs - 1000L, savedRecords[0])
    }
}
