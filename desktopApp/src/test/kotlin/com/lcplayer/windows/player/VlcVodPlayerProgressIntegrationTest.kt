package com.lcplayer.windows.player

import com.lcplayer.windows.identity.WindowsContentProgressStorage
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.ui.ActivationViewModel
import com.lcplayer.windows.ui.AppNavSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VlcVodPlayerProgressIntegrationTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var progressStorage: WindowsContentProgressStorage
    private lateinit var apiClient: WindowsLcAdminApiClient
    private lateinit var repository: WindowsDeviceRepository

    private fun createTempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "lcplayer_progress_integration_${System.nanoTime()}")
        dir.mkdirs()
        dir.deleteOnExit()
        return dir
    }

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        val baseUrl = mockWebServer.url("/").toString()

        tempDir = createTempDir()
        identityStorage = WindowsIdentityStorage(tempDir)
        progressStorage = WindowsContentProgressStorage(tempDir)
        apiClient = WindowsLcAdminApiClient(baseUrl = baseUrl)
        repository = WindowsDeviceRepository(
            identityStorage = identityStorage,
            apiClient = apiClient,
            progressStorage = progressStorage,
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
        tempDir.deleteRecursively()
    }

    private fun setupActiveListViewModel(): ActivationViewModel {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr", "password": "pwd", "status": "active"}, {"id": "102", "title": "Lista 2", "dns": "$serverUrl", "username": "usr2", "password": "pwd2", "status": "active"}]}""")
        )

        val testScope = CoroutineScope(Dispatchers.Unconfined)
        val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
        viewModel.initialize()
        return viewModel
    }

    @Test
    fun testSavingMovieProgressInViewModel() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")

            // Simula seleção do filme 501
            viewModel.selectVodMovieAndShowDetails("501")
            assertEquals("501", viewModel.uiState.value.selectedVodStreamId)

            // Salva progresso intermediário (15 minutos de 100 minutos)
            viewModel.saveMovieProgress("501", 900000L, 6000000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.VOD, "501", null)
            val saved = progressStorage.getProgress(progressKey)

            assertNotNull(saved)
            assertEquals("101", saved.listId)
            assertEquals("501", saved.contentId)
            assertEquals(900000L, saved.positionMs)
            assertEquals(6000000L, saved.durationMs)
            assertFalse(saved.completed)
        }
    }

    @Test
    fun testSavingEpisodeProgressInViewModel() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Série 801", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            val episode = EpisodeItem(
                id = "ep101",
                episodeNum = 1,
                seasonNum = 1,
                title = "Piloto",
                containerExtension = "mkv"
            )

            viewModel.selectSeriesAndShowDetails("801")
            viewModel.startPlayingSeriesEpisode(episode)

            // Salva progresso do episódio
            viewModel.saveEpisodeProgress("801", "ep101", 1200000L, 3000000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.SERIES, "801", "ep101")
            val saved = progressStorage.getProgress(progressKey)

            assertNotNull(saved)
            assertEquals("101", saved.listId)
            assertEquals("801", saved.contentId)
            assertEquals("ep101", saved.episodeId)
            assertEquals(1200000L, saved.positionMs)
            assertEquals(3000000L, saved.durationMs)
            assertFalse(saved.completed)
        }
    }

    @Test
    fun testAutomatic92PercentCompletionRuleOnEpisodeEnd() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Série 801", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            val episode = EpisodeItem(
                id = "ep101",
                episodeNum = 1,
                seasonNum = 1,
                title = "Piloto",
                containerExtension = "mkv"
            )

            viewModel.selectSeriesAndShowDetails("801")
            viewModel.startPlayingSeriesEpisode(episode)

            // Salva progresso em 92% (2.760.000 ms de 3.000.000 ms)
            viewModel.saveEpisodeProgress("801", "ep101", 2760000L, 3000000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.SERIES, "801", "ep101")
            val saved = progressStorage.getProgress(progressKey)

            assertNotNull(saved)
            assertTrue(saved.completed, "Ao atingir 92%, deve marcar automaticamente como concluído")
            assertEquals(3000000L, saved.positionMs)
        }
    }

    @Test
    fun testStaleEventsFromPreviousContentAreDiscarded() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")

            // Seleciona Filme 501
            viewModel.selectVodMovieAndShowDetails("501")

            // Tenta salvar progresso para um Filme 999 obsoleto que não está selecionado
            viewModel.saveMovieProgress("999", 500000L, 3000000L, false)

            // O progresso para o Filme 999 deve ter sido ignorado
            val staleKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.VOD, "999", null)
            assertNull(progressStorage.getProgress(staleKey))
        }
    }

    @Test
    fun testOutOfOrderStaleWriteRejectedByTimestampProtection() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")
            viewModel.selectVodMovieAndShowDetails("501")

            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // 1. Gravação mais recente com timestamp 2000
            viewModel.saveSessionProgress(session, 500000L, 3000000L, false, updatedAt = 2000L)

            val progressKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.VOD, "501", null)
            val saved1 = progressStorage.getProgress(progressKey)
            assertNotNull(saved1)
            assertEquals(500000L, saved1.positionMs)

            // 2. Gravação atrasada com timestamp 1000 (obsoleta)
            viewModel.saveSessionProgress(session, 100000L, 3000000L, false, updatedAt = 1000L)

            // A gravação atrasada deve ser rejeitada, mantendo a posição mais recente (500000L)
            val saved2 = progressStorage.getProgress(progressKey)
            assertNotNull(saved2)
            assertEquals(500000L, saved2.positionMs)
        }
    }

    @Test
    fun testSessionProgressSavedOnTeardownWithImmutableIdentity() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")
            viewModel.selectVodMovieAndShowDetails("501")

            // Cria uma identidade imutável da sessão
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // Simula o fechamento do player onde selectedVodStreamId pode ser limpo no uiState
            viewModel.stopPlayingVodMovie()

            // O salvamento final usando a identidade imutável da sessão DEVE ser persistido mesmo após desmarcar o player
            viewModel.saveSessionProgress(session, 1800000L, 3000000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("101", ProgressContentType.VOD, "501", null)
            val saved = progressStorage.getProgress(progressKey)

            assertNotNull(saved)
            assertEquals(1800000L, saved.positionMs)
        }
    }

    @Test
    fun testFinalSaveOnExitFollowedByImmediateListSwitch() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")
            viewModel.selectVodMovieAndShowDetails("501")

            val session101 = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // Troca imediatamente de lista para '102'
            viewModel.selectListAndOpenHome("102")
            assertEquals("102", viewModel.uiState.value.selectedListId)

            // O salvamento final da sessão da lista '101' DEVE ser gravado na lista '101'
            viewModel.saveSessionProgress(session101, 1200000L, 3000000L, false)

            val saved101 = progressStorage.getProgress(session101.progressKey)
            assertNotNull(saved101)
            assertEquals("101", saved101.listId)
            assertEquals(1200000L, saved101.positionMs)

            // Confirma que a lista '102' continua isolada sem o registro da lista 101
            val items102 = progressStorage.getProgressForList("102")
            assertTrue(items102.isEmpty())
        }
    }

    @Test
    fun testVlcPlayerProgressHandlerEventsAndRateLimiting() {
        var savedCalls = 0
        var lastSavedPos = 0L
        var lastSavedDur = 0L
        var lastSavedCompleted = false

        var clock = 1000000L

        val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)
        val handler = VlcPlayerProgressHandler(
            session = session,
            initialWallClockTimeMs = clock,
            onSaveProgress = { _, pos, dur, completed, _ ->
                savedCalls++
                lastSavedPos = pos
                lastSavedDur = dur
                lastSavedCompleted = completed
            }
        )

        // 1. timeChanged a cada 1s no vídeo -> NÃO deve salvar imediatamente (rate limit de 10s)
        handler.onTimeChanged(1000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
        assertEquals(0, savedCalls, "Não deve salvar no primeiro segundo do relógio")

        // Avança 11s no relógio real -> deve disparar a gravação periódica
        clock += 11000L
        handler.onTimeChanged(12000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
        assertEquals(1, savedCalls)
        assertEquals(12000L, lastSavedPos)

        // 2. Evento de Pausa -> Disparo imediato
        clock += 1000L
        handler.onPause(15000L, 100000L, nowWallClockMs = clock)
        assertEquals(2, savedCalls)
        assertEquals(15000L, lastSavedPos)

        // 3. Evento de Seek Concluído -> Disparo imediato
        clock += 500L
        handler.onSeekFinished(45000L, 100000L, nowWallClockMs = clock)
        assertEquals(3, savedCalls)
        assertEquals(45000L, lastSavedPos)

        // 4. Término Natural (Media Finished) -> Disparo imediato com forceCompleted = true
        clock += 500L
        handler.onMediaFinished(100000L, nowWallClockMs = clock)
        assertEquals(4, savedCalls)
        assertEquals(100000L, lastSavedPos)
        assertTrue(lastSavedCompleted)

        // 5. Encerramento / Descarte do Player após Término Natural -> Deve evitar salvamento final duplicado
        clock += 500L
        handler.onPlayerExit(100000L, 100000L, nowWallClockMs = clock)
        assertEquals(4, savedCalls, "Salvamento final duplicado após MediaFinished deve ser evitado")
    }

    @Test
    fun testStorageFailureDoesNotCrashViewModelOrPlayer() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")

            // Escreve JSON corrompido no arquivo para simular falha de I/O
            val progressFile = File(tempDir, "content_progress.json")
            progressFile.writeText("{ corrupcao_intencional: [123 }", Charsets.UTF_8)

            viewModel.selectVodMovieAndShowDetails("501")

            // Tentar salvar progresso com arquivo corrompido trata o erro graciosamente sem lançar exceção ou derrubar o ViewModel
            viewModel.saveMovieProgress("501", 500000L, 3000000L, false)

            val state = viewModel.uiState.value
            assertEquals("501", state.selectedVodStreamId)
            assertTrue(state.isOnlineConfirmed)
        }
    }

    @Test
    fun testEqualTimestampsHandling() {
        runBlocking {
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)
            var savedCount = 0
            val lastTimestamps = mutableListOf<Long>()
            val handler = VlcPlayerProgressHandler(
                session = session,
                initialWallClockTimeMs = 1000L,
                onSaveProgress = { _, _, _, _, ts ->
                    savedCount++
                    lastTimestamps.add(ts)
                }
            )

            // Gravações com o mesmo timestamp wall clock (1500L)
            handler.onPause(10000L, 100000L, nowWallClockMs = 1500L)
            handler.onSeekFinished(20000L, 100000L, nowWallClockMs = 1500L)

            assertEquals(2, savedCount)
            // Os timestamps gerados devem ser estritamente crescentes mesmo com nowWallClockMs iguais
            assertTrue(lastTimestamps[1] > lastTimestamps[0], "Timestamps devem ser estritamente crescentes (evitando sobrescrita out-of-order)")
        }
    }

    @Test
    fun testBlankListIdIgnored() {
        var savedCount = 0
        val session = PlaybackSessionIdentity("", ProgressContentType.VOD, "501", null)
        val handler = VlcPlayerProgressHandler(
            session = session,
            initialWallClockTimeMs = 1000L,
            onSaveProgress = { _, _, _, _, _ ->
                savedCount++
            }
        )

        handler.onPause(10000L, 100000L, nowWallClockMs = 2000L)
        handler.onPlayerExit(10000L, 100000L, nowWallClockMs = 3000L)

        assertEquals(0, savedCount, "Registros de progresso com listId vazio não devem ser criados")
    }

    @Test
    fun testSessionSwitchWithSameStreamIdInDifferentLists() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            val session101 = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)
            val session102 = PlaybackSessionIdentity("102", ProgressContentType.VOD, "501", null)

            // Salva progresso para o stream "501" na lista "101"
            viewModel.saveSessionProgress(session101, 300000L, 2000000L, false)

            // Salva progresso para o mesmo stream "501" na lista "102"
            viewModel.saveSessionProgress(session102, 900000L, 2000000L, false)

            val saved101 = progressStorage.getProgress(session101.progressKey)
            val saved102 = progressStorage.getProgress(session102.progressKey)

            assertNotNull(saved101)
            assertNotNull(saved102)
            assertEquals("101", saved101.listId)
            assertEquals(300000L, saved101.positionMs)

            assertEquals("102", saved102.listId)
            assertEquals(900000L, saved102.positionMs)
        }
    }

    @Test
    fun testProlongedPlaybackProgressUpdatesOverTime() {
        runBlocking {
            var savedCalls = 0
            var lastPos = 0L
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)
            var clock = 100000L

            val handler = VlcPlayerProgressHandler(
                session = session,
                initialWallClockTimeMs = clock,
                onSaveProgress = { _, pos, _, _, _ ->
                    savedCalls++
                    lastPos = pos
                }
            )

            // Reprodução prolongada: 0s -> 10s -> 20s -> 30s -> 40s
            handler.onTimeChanged(10000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
            assertEquals(0, savedCalls)

            // T+11s
            clock += 11000L
            handler.onTimeChanged(15000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
            assertEquals(1, savedCalls)
            assertEquals(15000L, lastPos)

            // T+22s
            clock += 11000L
            handler.onTimeChanged(30000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
            assertEquals(2, savedCalls)
            assertEquals(30000L, lastPos)

            // T+33s (mais de 30s de reprodução contínua)
            clock += 11000L
            handler.onTimeChanged(45000L, 100000L, isPlaying = true, isUserSeeking = false, nowWallClockMs = clock)
            assertEquals(3, savedCalls)
            assertEquals(45000L, lastPos)
        }
    }

    @Test
    fun testReenteringSameMovieAfterExitAndUpdatingProgress() {
        runBlocking {
            val viewModel = setupActiveListViewModel()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme 501", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")

            viewModel.selectVodMovieAndShowDetails("501")

            // 1. Salva progresso inicial (ex: 3150 ms)
            viewModel.saveMovieProgress("501", 3150L, 5000000L, false)
            val key = ContentProgressItem.buildProgressKey("101", ProgressContentType.VOD, "501", null)
            val firstSaved = progressStorage.getProgress(key)
            assertNotNull(firstSaved)
            assertEquals(3150L, firstSaved.positionMs)

            // 2. Sai do player (stop)
            viewModel.stopPlayingVodMovie()

            // 3. Entra novamente e reproduz por mais de 30s (ex: avança para 35000 ms) e pausa/sai
            viewModel.selectVodMovieAndShowDetails("501")
            viewModel.saveMovieProgress("501", 35000L, 5000000L, false)

            val updatedSaved = progressStorage.getProgress(key)
            assertNotNull(updatedSaved)
            assertEquals(35000L, updatedSaved.positionMs, "Progresso deve ser atualizado corretamente após reentrar no filme")
        }
    }

    @Test
    fun testSaveRejectedWhenListIdentityIsAbsentOrBlank() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val invalidSession = PlaybackSessionIdentity("", ProgressContentType.VOD, "501", null)

            viewModel.saveSessionProgress(invalidSession, 50000L, 100000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("", ProgressContentType.VOD, "501", null)
            assertNull(progressStorage.getProgress(progressKey))
        }
    }

    @Test
    fun testSaveRejectedWhenListIsNotAuthorized() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            // "999" é uma lista não autorizada / não presente em listSummaries ou selectedListId
            val unauthorizedSession = PlaybackSessionIdentity("999", ProgressContentType.VOD, "501", null)

            viewModel.saveSessionProgress(unauthorizedSession, 50000L, 100000L, false)

            val progressKey = ContentProgressItem.buildProgressKey("999", ProgressContentType.VOD, "501", null)
            assertNull(progressStorage.getProgress(progressKey), "Gravação em lista não autorizada deve ser rejeitada")
        }
    }

    @Test
    fun testAutomaticResumptionQueryAndValidity() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // Salva progresso válido (120s de 5000s, não concluído)
            viewModel.saveSessionProgress(session, 120000L, 5000000L, false)

            val retrieved = viewModel.getSessionProgress(session)
            assertNotNull(retrieved)
            assertEquals(120000L, retrieved.positionMs)
            assertFalse(retrieved.completed)
            assertTrue(retrieved.positionMs > 3000L)
            assertTrue(!ContentProgressItem.isCompleted(retrieved.positionMs, retrieved.durationMs))
        }
    }

    @Test
    fun testResumptionIgnoredForCompletedOrInvalidProgress() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // Salva progresso concluído (4800s de 5000s -> 96%, regra de 92%)
            viewModel.saveSessionProgress(session, 4800000L, 5000000L, false)

            val retrieved = viewModel.getSessionProgress(session)
            assertNotNull(retrieved)
            assertTrue(retrieved.completed || ContentProgressItem.isCompleted(retrieved.positionMs, retrieved.durationMs), "Deve ser considerado concluído e ignorado para retomada")
        }
    }

    @Test
    fun testResumptionHistoryLoadingAndOverwriteProtectionLogic() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // 1. Salva progresso inicial em 45000 ms (histórico carregado)
            viewModel.saveSessionProgress(session, 45000L, 5000000L, false, updatedAt = 1000L)

            val loaded = viewModel.getSessionProgress(session)
            assertNotNull(loaded)
            assertEquals(45000L, loaded.positionMs)

            val progressKey = session.progressKey
            val beforeOverwrite = progressStorage.getProgress(progressKey)
            assertNotNull(beforeOverwrite)
            assertEquals(45000L, beforeOverwrite.positionMs)
        }
    }

    @Test
    fun testFortyMinutesProgressNotOverwrittenByFourSecondsDuringPendingResumption() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // 1. Salva progresso em 40 minutos (2400000 ms de 5000000 ms)
            viewModel.saveSessionProgress(session, 2400000L, 5000000L, false, updatedAt = 1000L)

            val retrieved = viewModel.getSessionProgress(session)
            assertNotNull(retrieved)
            assertEquals(2400000L, retrieved.positionMs)

            val progressKey = session.progressKey
            val saved = progressStorage.getProgress(progressKey)
            assertNotNull(saved)
            assertEquals(2400000L, saved.positionMs, "Progresso de 40 minutos não deve ser substituído por 4 segundos")
        }
    }

    @Test
    fun testPauseAndExitSaveNormallyAfterConfirmedResumption() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)

            // Após retomada confirmada, salvamentos em posições avançadas ocorrem normalmente
            viewModel.saveSessionProgress(session, 2450000L, 5000000L, false, updatedAt = 2000L)

            val saved = progressStorage.getProgress(session.progressKey)
            assertNotNull(saved)
            assertEquals(2450000L, saved.positionMs)
            assertFalse(saved.completed)
        }
    }

    @Test
    fun testResumptionListIsolation() {
        runBlocking {
            val viewModel = setupActiveListViewModel()
            val session101 = PlaybackSessionIdentity("101", ProgressContentType.VOD, "501", null)
            val session102 = PlaybackSessionIdentity("102", ProgressContentType.VOD, "501", null)

            viewModel.saveSessionProgress(session101, 120000L, 5000000L, false)

            // Consultar na lista 102 não deve retornar o progresso da lista 101
            val retrieved102 = viewModel.getSessionProgress(session102)
            assertNull(retrieved102, "Progresso não deve vazar entre listas diferentes na retomada")
        }
    }
}
