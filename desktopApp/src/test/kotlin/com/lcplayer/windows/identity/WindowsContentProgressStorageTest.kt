package com.lcplayer.windows.identity

import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.ProgressContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WindowsContentProgressStorageTest {

    private lateinit var tempDir: File
    private lateinit var storage: WindowsContentProgressStorage

    private fun createTempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "lcplayer_progress_test_${System.nanoTime()}")
        dir.mkdirs()
        dir.deleteOnExit()
        return dir
    }

    @BeforeTest
    fun setUp() {
        tempDir = createTempDir()
        storage = WindowsContentProgressStorage(tempDir)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testCollisionFreeCompositeKeyEncodingWithColons() {
        // Parametros contendo caracteres de dois-pontos (:) não devem colidir
        val key1 = ContentProgressItem.buildProgressKey(
            listId = "list:1",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep:1"
        )

        val key2 = ContentProgressItem.buildProgressKey(
            listId = "list",
            contentType = ProgressContentType.SERIES,
            contentId = "1:801",
            episodeId = "ep:1"
        )

        // As chaves geradas devem ser totalmente distintas
        assertTrue(key1 != key2, "Chaves geradas para parâmetros contendo ':' devem ser distintas")

        // Ambas as entradas devem ser gravadas e recuperadas independentemente no storage
        storage.saveProgress("list:1", ProgressContentType.SERIES, "801", "ep:1", 1000L, 2000L)
        storage.saveProgress("list", ProgressContentType.SERIES, "1:801", "ep:1", 1500L, 2000L)

        val item1 = storage.getProgress(key1)
        val item2 = storage.getProgress(key2)

        assertNotNull(item1)
        assertNotNull(item2)
        assertEquals("list:1", item1.listId)
        assertEquals("list", item2.listId)
        assertEquals(1000L, item1.positionMs)
        assertEquals(1500L, item2.positionMs)
    }

    @Test
    fun testMandatoryParameterValidation() {
        // listId vazio
        assertFailsWith<IllegalArgumentException> {
            storage.saveProgress("", ProgressContentType.VOD, "501", null, 100L, 200L)
        }

        // contentId vazio
        assertFailsWith<IllegalArgumentException> {
            storage.saveProgress("101", ProgressContentType.VOD, "  ", null, 100L, 200L)
        }

        // episodeId ausente para Séries
        assertFailsWith<IllegalArgumentException> {
            storage.saveProgress("101", ProgressContentType.SERIES, "801", null, 100L, 200L)
        }
    }

    @Test
    fun testSaveAndRetrieveProgressPersistenceAcrossRestarts() {
        val saved = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 1500000L,
            durationMs = 3000000L
        )

        assertFalse(saved.completed)
        assertEquals(1500000L, saved.positionMs)

        // Instancia novo storage no mesmo diretório simulando reinício do aplicativo
        val reloadedStorage = WindowsContentProgressStorage(tempDir)
        val loaded = reloadedStorage.getProgress(saved.progressKey)

        assertNotNull(loaded)
        assertEquals("101", loaded.listId)
        assertEquals("801", loaded.contentId)
        assertEquals("ep101", loaded.episodeId)
        assertEquals(1500000L, loaded.positionMs)
        assertEquals(3000000L, loaded.durationMs)
        assertFalse(loaded.completed)
    }

    @Test
    fun testListIsolation() {
        // Salva o mesmo episódio para Lista 101 e Lista 102
        storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 1000000L,
            durationMs = 3000000L
        )

        storage.saveProgress(
            listId = "102",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 2000000L,
            durationMs = 3000000L
        )

        val list101Items = storage.getProgressForList("101")
        assertEquals(1, list101Items.size)
        assertEquals("101", list101Items[0].listId)
        assertEquals(1000000L, list101Items[0].positionMs)

        val list102Items = storage.getProgressForList("102")
        assertEquals(1, list102Items.size)
        assertEquals("102", list102Items[0].listId)
        assertEquals(2000000L, list102Items[0].positionMs)
    }

    @Test
    fun testAutomatic92PercentCompletionRule() {
        // 2.760.000 ms de 3.000.000 ms equivale a exatos 92% da duração total
        val item92Percent = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.VOD,
            contentId = "501",
            positionMs = 2760000L,
            durationMs = 3000000L
        )

        assertTrue(item92Percent.completed, "Progresso em 92% deve ser marcado automaticamente como concluído")
        assertEquals(3000000L, item92Percent.positionMs, "A posição deve ser ajustada para a duração total ao concluir")

        // 2.000.000 ms de 3.000.000 ms é 66.6% -> NÃO deve concluir
        val item66Percent = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.VOD,
            contentId = "502",
            positionMs = 2000000L,
            durationMs = 3000000L
        )

        assertFalse(item66Percent.completed)
        assertEquals(2000000L, item66Percent.positionMs)
    }

    @Test
    fun testCompletedStatusPreservedOnPeriodicPositionUpdates() {
        // 1. Conclui um episódio ao atingir 92%
        val completedItem = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 2800000L,
            durationMs = 3000000L
        )

        assertTrue(completedItem.completed)

        // 2. Uma atualização periódica posterior com posição menor (ex: 500.000 ms ao reiniciar o vídeo) NÃO deve desmarcar a conclusão
        val updatedPeriodic = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 500000L,
            durationMs = 3000000L
        )

        assertTrue(updatedPeriodic.completed, "Atualizações periódicas não devem desmarcar um conteúdo já concluído")
        assertEquals(3000000L, updatedPeriodic.positionMs)
    }

    @Test
    fun testInvalidDurationNeverMarksCompleted() {
        // Duração 0L com posição > 0 -> NUNCA conclui automaticamente
        val itemZeroDuration = storage.saveProgress(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            positionMs = 500000L,
            durationMs = 0L
        )

        assertFalse(itemZeroDuration.completed, "Duração zerada/desconhecida NUNCA deve marcar como concluído")
        assertEquals(500000L, itemZeroDuration.positionMs)
    }

    @Test
    fun testManualMarkAndUnmarkCompleted() {
        // Marcar manualmente como concluído
        val marked = storage.markCompleted(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            completed = true
        )

        assertTrue(marked.completed)

        // Desmarcar manualmente a conclusão (reverter ✓)
        val unmarked = storage.markCompleted(
            listId = "101",
            contentType = ProgressContentType.SERIES,
            contentId = "801",
            episodeId = "ep101",
            completed = false
        )

        assertFalse(unmarked.completed)
    }

    @Test
    fun testExistingEmptyFileThrowsCorruptedExceptionAndPreservesFileOnDisk() {
        val progressFile = File(tempDir, "content_progress.json")
        progressFile.writeText("   \n  \t ", Charsets.UTF_8)

        // Tentar ler o arquivo existente e em branco deve lançar ProgressCorruptedException
        assertFailsWith<ProgressCorruptedException> {
            storage.getProgressForList("101")
        }

        // Tentar salvar progresso enquanto o arquivo está em branco no disco DEVE falhar e PRESERVAR o arquivo no disco sem sobrescrever
        assertFailsWith<ProgressCorruptedException> {
            storage.saveProgress("101", ProgressContentType.VOD, "501", null, 100L, 200L)
        }

        // O arquivo em branco original continua no disco
        assertTrue(progressFile.exists())
        assertEquals("   \n  \t ", progressFile.readText(Charsets.UTF_8))
    }

    @Test
    fun testCorruptedJsonPreservedOnDiskAndThrowsExceptionWithoutWiping() {
        val progressFile = File(tempDir, "content_progress.json")
        val corruptedContent = "{ texto_corrompido: [123 }"
        progressFile.writeText(corruptedContent, Charsets.UTF_8)

        // 1. Tentar ler o arquivo corrompido deve lançar ProgressCorruptedException
        assertFailsWith<ProgressCorruptedException> {
            storage.getProgressForList("101")
        }

        // 2. Tentar salvar progresso enquanto o arquivo está corrompido DEVE falhar e PRESERVAR o arquivo original sem sobrescrever/apagar
        assertFailsWith<ProgressCorruptedException> {
            storage.saveProgress("101", ProgressContentType.VOD, "501", null, 100L, 200L)
        }

        // Confirma que o conteúdo original corrompido no disco continua intocado
        assertEquals(corruptedContent, progressFile.readText(Charsets.UTF_8))
    }

    @Test
    fun testStrictFieldTypeAndDuplicateKeyValidation() {
        val progressFile = File(tempDir, "content_progress.json")

        // 1. Campo de tipo inválido (completed é string "true" em vez de boolean true)
        val invalidTypeJson = """
        {
          "progress_entries": [
            {
              "list_id": "101",
              "content_type": "VOD",
              "content_id": "501",
              "position_ms": 100,
              "duration_ms": 200,
              "completed": "true",
              "updated_at": 1700000000000
            }
          ]
        }
        """.trimIndent()
        progressFile.writeText(invalidTypeJson, Charsets.UTF_8)

        assertFailsWith<ProgressCorruptedException> {
            storage.getProgressForList("101")
        }

        // 2. Chaves duplicadas no array progress_entries
        val duplicateKeyJson = """
        {
          "progress_entries": [
            {
              "list_id": "101",
              "content_type": "VOD",
              "content_id": "501",
              "position_ms": 100,
              "duration_ms": 200,
              "completed": false,
              "updated_at": 1700000000000
            },
            {
              "list_id": "101",
              "content_type": "VOD",
              "content_id": "501",
              "position_ms": 150,
              "duration_ms": 200,
              "completed": false,
              "updated_at": 1700000001000
            }
          ]
        }
        """.trimIndent()
        progressFile.writeText(duplicateKeyJson, Charsets.UTF_8)

        assertFailsWith<ProgressCorruptedException> {
            storage.getProgressForList("101")
        }
    }

    @Test
    fun testIncompleteJsonRecordsMissingRequiredFieldsThrowCorruptedExceptionAndPreserveFileOnDisk() {
        val progressFile = File(tempDir, "content_progress.json")

        val missingFieldsJsons = listOf(
            // Ausente position_ms
            """
            {
              "progress_entries": [
                {
                  "list_id": "101",
                  "content_type": "VOD",
                  "content_id": "501",
                  "duration_ms": 200000,
                  "completed": false,
                  "updated_at": 1700000000000
                }
              ]
            }
            """.trimIndent(),
            // Ausente duration_ms
            """
            {
              "progress_entries": [
                {
                  "list_id": "101",
                  "content_type": "VOD",
                  "content_id": "501",
                  "position_ms": 100000,
                  "completed": false,
                  "updated_at": 1700000000000
                }
              ]
            }
            """.trimIndent(),
            // Ausente completed
            """
            {
              "progress_entries": [
                {
                  "list_id": "101",
                  "content_type": "VOD",
                  "content_id": "501",
                  "position_ms": 100000,
                  "duration_ms": 200000,
                  "updated_at": 1700000000000
                }
              ]
            }
            """.trimIndent(),
            // Ausente updated_at
            """
            {
              "progress_entries": [
                {
                  "list_id": "101",
                  "content_type": "VOD",
                  "content_id": "501",
                  "position_ms": 100000,
                  "duration_ms": 200000,
                  "completed": false
                }
              ]
            }
            """.trimIndent()
        )

        for (incompleteJson in missingFieldsJsons) {
            progressFile.writeText(incompleteJson, Charsets.UTF_8)

            // 1. A leitura deve lançar ProgressCorruptedException
            assertFailsWith<ProgressCorruptedException> {
                storage.getProgressForList("101")
            }

            // 2. A tentativa de salvar deve falhar com ProgressCorruptedException
            assertFailsWith<ProgressCorruptedException> {
                storage.saveProgress("101", ProgressContentType.VOD, "502", null, 100L, 200L)
            }

            // 3. O arquivo original incompleto no disco deve permanecer intocado
            assertEquals(incompleteJson, progressFile.readText(Charsets.UTF_8))
        }
    }

    @Test
    fun testConcurrentMultiThreadWriting() = runBlocking {
        val jobs = (1..20).map { i ->
            async(Dispatchers.IO) {
                storage.saveProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "movie_$i",
                    positionMs = (i * 1000).toLong(),
                    durationMs = 100000L
                )
            }
        }

        jobs.awaitAll()

        val listItems = storage.getProgressForList("101")
        assertEquals(20, listItems.size, "Todas as 20 gravações concorrentes devem ser salvas sem perda de dados")
    }
}
