package com.lcplayer.windows.player

import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.model.SeasonItem
import com.lcplayer.windows.model.SeriesDetails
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
    fun testSeriesEpisodeSessionIdentityAndStreamIdValidation() {
        val session = PlaybackSessionIdentity(
            listId = "list1",
            contentType = ProgressContentType.SERIES,
            contentId = "series801",
            episodeId = "ep101"
        )
        val targetStreamId = session.episodeId?.takeIf { it.isNotBlank() } ?: session.contentId
        assertEquals("ep101", targetStreamId)
        assertEquals("series801", session.contentId, "Series seriesId must be preserved as contentId in history")
    }

    @Test
    fun testVodMovieSessionIdentityAndStreamIdValidation() {
        val session = PlaybackSessionIdentity(
            listId = "list1",
            contentType = ProgressContentType.VOD,
            contentId = "movie501",
            episodeId = null
        )
        val targetStreamId = session.episodeId?.takeIf { it.isNotBlank() } ?: session.contentId
        assertEquals("movie501", targetStreamId)
        assertEquals("movie501", session.contentId)
    }

    @Test
    fun testSeriesNextEpisodeOrderingAcrossSeasons() {
        val season1Eps = listOf(
            EpisodeItem("ep1", 1, 1, "Ep 1"),
            EpisodeItem("ep2", 2, 1, "Ep 2")
        )
        val season2Eps = listOf(
            EpisodeItem("ep3", 1, 2, "Ep 3")
        )
        val seasons = listOf(
            SeasonItem(1, "Temporada 1", 2),
            SeasonItem(2, "Temporada 2", 1)
        )
        val details = SeriesDetails(
            seriesId = "series1",
            title = "Série Teste",
            seasons = seasons,
            episodesBySeason = mapOf(1 to season1Eps, 2 to season2Eps)
        )

        val allEpisodes = mutableListOf<EpisodeItem>()
        val sortedSeasons = details.seasons.sortedBy { it.seasonNumber }
        for (season in sortedSeasons) {
            val eps = details.episodesBySeason[season.seasonNumber]?.sortedBy { it.episodeNum } ?: emptyList()
            allEpisodes.addAll(eps)
        }

        assertEquals(3, allEpisodes.size)
        assertEquals("ep1", allEpisodes[0].id)
        assertEquals("ep2", allEpisodes[1].id)
        assertEquals("ep3", allEpisodes[2].id)

        val idx1 = allEpisodes.indexOfFirst { it.id == "ep1" }
        assertEquals("ep2", allEpisodes[idx1 + 1].id)

        val idx2 = allEpisodes.indexOfFirst { it.id == "ep2" }
        assertEquals("ep3", allEpisodes[idx2 + 1].id)

        val idx3 = allEpisodes.indexOfFirst { it.id == "ep3" }
        assertTrue(idx3 == allEpisodes.size - 1)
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
        controller.onTimeoutFallback()
        assertEquals(ResumeState.FAILED_FALLBACK, controller.resumeState)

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
        val targetSeekTime = fortyMinutesMs - 2000L
        val timeProcessed = controller.onTimeChanged(targetSeekTime)
        assertTrue(timeProcessed)
        assertEquals(ResumeState.CONFIRMED, controller.resumeState)

        assertTrue(controller.isSaveAuthorized(targetSeekTime))
    }

    @Test
    fun testContentWithoutHistoryAllowsNormalSaving() {
        val controller = VodResumeController(null)
        assertEquals(0L, controller.resumePositionMs)
        assertEquals(ResumeState.NO_RESUME, controller.resumeState)
        assertTrue(controller.progressLoadCompleted)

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

        progressHandler.onPause(4000L, 6000000L)
        progressHandler.onSeekFinished(4000L, 6000000L)
        progressHandler.onPlayerExit(4000L, 6000000L)

        assertTrue(savedRecords.isEmpty(), "All save attempts during pending seek must be blocked")

        controller.onTimeChanged(fortyMinutesMs - 1000L)

        progressHandler.onPause(fortyMinutesMs - 1000L, 6000000L)
        assertEquals(1, savedRecords.size)
        assertEquals(fortyMinutesMs - 1000L, savedRecords[0])
    }
}
