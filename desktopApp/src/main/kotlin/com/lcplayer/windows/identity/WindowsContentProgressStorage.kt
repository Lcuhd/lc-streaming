package com.lcplayer.windows.identity

import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.ProgressContentType
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermission

class ProgressStorageException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class ProgressCorruptedException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Gerenciador de persistência local para progresso de reprodução de Filmes VOD e Séries no Windows.
 *
 * Diretrizes e mecanismos de segurança:
 * 1. PERSISTÊNCIA NATIVA WINDOWS:
 *    - Armazena em %APPDATA%\LCPlayer\content_progress.json por padrão.
 * 2. CHAVE COMPOSTA DETERMINÍSTICA E SEM COLISÕES:
 *    - Codifica cada segmento de forma inequívoca com URLEncoder, impedindo colisões mesmo com caracteres ':'.
 * 3. ISOLAMENTO E PRIVACIDADE ESTRITA:
 *    - NUNCA armazena URLs de reprodução, DNS, usuário, senha, tokens ou catálogos.
 * 4. PROTEÇÃO RIGOROSA CONTRA PERDA OU CORRUPÇÃO SILENCIOSA:
 *    - Validação estrita de presença e tipos exatos de todos os campos.
 *    - Arquivo existente porém em branco lança ProgressCorruptedException.
 *    - Registros duplicados ou tipos inválidos lançam exceção controlada sem sobrescrever o arquivo original.
 * 5. CONTROLE DE CONCORRÊNCIA MULTI-PROCESSO E MULTI-THREAD:
 *    - Sincronização intra-processo (JVM Lock) combinada com FileChannel.lock() no arquivo "content_progress.json.lock".
 * 6. GRAVAÇÃO ATÔMICA:
 *    - Escreve em arquivo temporário .tmp e aplica substituição atômica (StandardCopyOption.ATOMIC_MOVE).
 */
class WindowsContentProgressStorage(
    private val storageDirectory: File = getDefaultStorageDirectory()
) {

    // Modo de avaliacao criado somente pela factory interna. Nunca usa arquivos.
    private var memoryOnly = false
    private var memoryClosed = false
    private var memoryItems: Map<String, ContentProgressItem> = emptyMap()

    internal fun closeMemorySession() {
        synchronized(jvmProcessLock) {
            check(memoryOnly) { "Armazenamento nao pertence a uma avaliacao" }
            memoryClosed = true
            memoryItems = emptyMap()
        }
    }

    companion object {
        internal fun inMemory(storageDirectory: File = getDefaultStorageDirectory()): WindowsContentProgressStorage =
            WindowsContentProgressStorage(storageDirectory).apply { memoryOnly = true }

        private const val PROGRESS_FILE_NAME = "content_progress.json"
        private const val TEMP_FILE_NAME = "content_progress.json.tmp"
        private const val LOCK_FILE_NAME = "content_progress.json.lock"

        private val jvmProcessLock = Any()

        fun getDefaultStorageDirectory(): File {
            return WindowsIdentityStorage.getDefaultStorageDirectory()
        }
    }

    private val progressFile: File get() = File(storageDirectory, PROGRESS_FILE_NAME)
    private val tempFile: File get() = File(storageDirectory, TEMP_FILE_NAME)
    private val lockFile: File get() = File(storageDirectory, LOCK_FILE_NAME)

    /**
     * Salva ou atualiza o progresso de reprodução de um Filme VOD ou Episódio de Série.
     * Valida os identificadores obrigatórios e preserva o status 'completed == true' se já concluído.
     */
    fun saveProgress(
        listId: String,
        contentType: ProgressContentType,
        contentId: String,
        episodeId: String? = null,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    ): ContentProgressItem {
        val cleanListId = listId.trim()
        val cleanContentId = contentId.trim()
        val cleanEpisodeId = episodeId?.trim()?.ifBlank { null }

        require(cleanListId.isNotEmpty()) { "Identificador 'listId' não pode ser vazio" }
        require(cleanContentId.isNotEmpty()) { "Identificador 'contentId' não pode ser vazio" }
        if (contentType == ProgressContentType.SERIES) {
            require(!cleanEpisodeId.isNullOrEmpty()) { "Identificador 'episodeId' é obrigatório para Séries" }
        }

        ensureStorageDirectoryExists()

        val targetKey = ContentProgressItem.buildProgressKey(cleanListId, contentType, cleanContentId, cleanEpisodeId)

        return executeWithFileLock {
            val currentMap = loadExistingProgressInternal().toMutableMap()
            val existingItem = currentMap[targetKey]

            // 1. Proteção contra gravações obsoletas com timestamp estritamente anterior
            if (existingItem != null && existingItem.updatedAt > updatedAt) {
                return@executeWithFileLock existingItem
            }

            val isAlreadyCompleted = existingItem?.completed == true
            val isAutoCompleted = isAlreadyCompleted || ContentProgressItem.isCompleted(positionMs, durationMs, forceCompleted)

            val safeDuration = durationMs.coerceAtLeast(0L)
            val finalPositionMs = if (isAutoCompleted && safeDuration > 0L) {
                safeDuration
            } else {
                positionMs.coerceAtLeast(0L)
            }

            // 2. Proteção para timestamps iguais: se o item existente já estiver concluído ou tiver uma posição mais recente, rejeita sobrescrita desatualizada
            if (existingItem != null && existingItem.updatedAt == updatedAt) {
                if (existingItem.completed && !isAutoCompleted) {
                    return@executeWithFileLock existingItem
                }
                if (existingItem.positionMs > finalPositionMs && !forceCompleted && !isAutoCompleted) {
                    return@executeWithFileLock existingItem
                }
            }

            val updatedItem = ContentProgressItem(
                listId = cleanListId,
                contentType = contentType,
                contentId = cleanContentId,
                episodeId = cleanEpisodeId,
                positionMs = finalPositionMs,
                durationMs = safeDuration,
                completed = isAutoCompleted,
                updatedAt = updatedAt
            )

            currentMap[updatedItem.progressKey] = updatedItem
            saveProgressAtomicInternal(currentMap.values.toList())
            updatedItem
        }
    }

    /**
     * Obtém o registro de progresso para a chave composta informada.
     */
    fun getProgress(progressKey: String): ContentProgressItem? {
        if (progressKey.isBlank()) return null
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            loadExistingProgressInternal()[progressKey]
        }
    }

    /**
     * Retorna a lista de todos os registros de progresso salvos para a lista especificada,
     * ordenados pelo timestamp de atualização mais recente.
     * Garante o isolamento estrito entre contas/listas diferentes.
     */
    fun getProgressForList(listId: String): List<ContentProgressItem> {
        val cleanListId = listId.trim()
        if (cleanListId.isBlank()) return emptyList()
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            loadExistingProgressInternal().values
                .filter { it.listId == cleanListId }
                .sortedByDescending { it.updatedAt }
        }
    }

    /**
     * Retorna a lista de todos os episódios salvos para uma Série e Lista específicas.
     */
    fun getSeriesProgress(listId: String, seriesId: String): List<ContentProgressItem> {
        val cleanListId = listId.trim()
        val cleanSeriesId = seriesId.trim()
        if (cleanListId.isBlank() || cleanSeriesId.isBlank()) return emptyList()
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            loadExistingProgressInternal().values
                .filter { it.listId == cleanListId && it.contentType == ProgressContentType.SERIES && it.contentId == cleanSeriesId }
                .sortedByDescending { it.updatedAt }
        }
    }

    /**
     * Marca ou desmarca manualmente um registro de progresso como concluído (✓).
     */
    fun markCompleted(
        listId: String,
        contentType: ProgressContentType,
        contentId: String,
        episodeId: String? = null,
        completed: Boolean
    ): ContentProgressItem {
        val cleanListId = listId.trim()
        val cleanContentId = contentId.trim()
        val cleanEpisodeId = episodeId?.trim()?.ifBlank { null }

        require(cleanListId.isNotEmpty()) { "Identificador 'listId' não pode ser vazio" }
        require(cleanContentId.isNotEmpty()) { "Identificador 'contentId' não pode ser vazio" }
        if (contentType == ProgressContentType.SERIES) {
            require(!cleanEpisodeId.isNullOrEmpty()) { "Identificador 'episodeId' é obrigatório para Séries" }
        }

        val key = ContentProgressItem.buildProgressKey(cleanListId, contentType, cleanContentId, cleanEpisodeId)
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            val currentMap = loadExistingProgressInternal().toMutableMap()
            val existing = currentMap[key]

            val updatedItem = if (existing != null) {
                val newPos = if (completed && existing.durationMs > 0L) existing.durationMs else if (!completed) 0L else existing.positionMs
                existing.copy(
                    completed = completed,
                    positionMs = newPos,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                ContentProgressItem(
                    listId = cleanListId,
                    contentType = contentType,
                    contentId = cleanContentId,
                    episodeId = cleanEpisodeId,
                    positionMs = 0L,
                    durationMs = 0L,
                    completed = completed,
                    updatedAt = System.currentTimeMillis()
                )
            }

            currentMap[key] = updatedItem
            saveProgressAtomicInternal(currentMap.values.toList())
            updatedItem
        }
    }

    /**
     * Remove todos os registros de progresso pertencentes à lista especificada.
     */
    fun clearProgressForList(listId: String) {
        val cleanListId = listId.trim()
        if (cleanListId.isBlank()) return
        ensureStorageDirectoryExists()

        executeWithFileLock {
            val currentMap = loadExistingProgressInternal().toMutableMap()
            val keysToRemove = currentMap.values.filter { it.listId == cleanListId }.map { it.progressKey }
            if (keysToRemove.isNotEmpty()) {
                keysToRemove.forEach { currentMap.remove(it) }
                saveProgressAtomicInternal(currentMap.values.toList())
            }
        }
    }

    private fun loadExistingProgressInternal(): Map<String, ContentProgressItem> {
        if (memoryOnly) return memoryItems
        if (!progressFile.exists()) {
            return emptyMap()
        }

        val content = try {
            progressFile.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            throw ProgressStorageException("Falha ao ler o arquivo de progresso no disco", e)
        }

        if (content.isBlank()) {
            throw ProgressCorruptedException("O arquivo de progresso existe no disco mas está vazio ou em branco")
        }

        return parseAndValidateProgressJson(content)
    }

    private fun parseAndValidateProgressJson(jsonStr: String): Map<String, ContentProgressItem> {
        val rootObj = try {
            JSONObject(jsonStr)
        } catch (e: JSONException) {
            throw ProgressCorruptedException("Formato JSON inválido no arquivo de progresso", e)
        }

        if (!rootObj.has("progress_entries") || rootObj.isNull("progress_entries")) {
            throw ProgressCorruptedException("Estrutura do arquivo de progresso ausente do campo 'progress_entries'")
        }

        val entriesArray = try {
            rootObj.getJSONArray("progress_entries")
        } catch (e: JSONException) {
            throw ProgressCorruptedException("Campo 'progress_entries' não é um JSONArray válido", e)
        }

        val result = mutableMapOf<String, ContentProgressItem>()

        for (i in 0 until entriesArray.length()) {
            if (entriesArray.isNull(i)) {
                throw ProgressCorruptedException("Elemento $i do histórico de progresso está nulo")
            }

            val itemObj = try {
                entriesArray.getJSONObject(i)
            } catch (e: JSONException) {
                throw ProgressCorruptedException("Elemento $i do histórico de progresso não é um JSONObject válido", e)
            }

            val listId = extractStrictString(itemObj, "list_id")
            val typeStr = extractStrictString(itemObj, "content_type").uppercase()
            val contentId = extractStrictString(itemObj, "content_id")
            val episodeId = extractOptionalStrictString(itemObj, "episode_id")

            val positionMs = extractStrictLong(itemObj, "position_ms")
            val durationMs = extractStrictLong(itemObj, "duration_ms")
            val completed = extractStrictBoolean(itemObj, "completed")
            val updatedAt = extractStrictLong(itemObj, "updated_at")

            val contentType = try {
                ProgressContentType.valueOf(typeStr)
            } catch (_: Exception) {
                throw ProgressCorruptedException("Tipo de conteúdo '$typeStr' inválido no elemento $i do progresso")
            }

            if (contentType == ProgressContentType.SERIES && episodeId.isNullOrBlank()) {
                throw ProgressCorruptedException("Campo 'episode_id' ausente no elemento $i de Série")
            }

            val item = ContentProgressItem(
                listId = listId,
                contentType = contentType,
                contentId = contentId,
                episodeId = episodeId,
                positionMs = positionMs,
                durationMs = durationMs,
                completed = completed,
                updatedAt = updatedAt
            )

            if (result.containsKey(item.progressKey)) {
                throw ProgressCorruptedException("Entrada duplicada encontrada no histórico para a chave '${item.progressKey}'")
            }

            result[item.progressKey] = item
        }

        return result
    }

    private fun extractStrictString(jsonObject: JSONObject, fieldName: String): String {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw ProgressCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo")
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is String) {
            throw ProgressCorruptedException("Tipo do campo '$fieldName' inválido (esperado String, recebido ${raw.javaClass.simpleName})")
        }
        val clean = raw.trim()
        if (clean.isBlank()) {
            throw ProgressCorruptedException("Campo obrigatório '$fieldName' não pode ser em branco")
        }
        return clean
    }

    private fun extractOptionalStrictString(jsonObject: JSONObject, fieldName: String): String? {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            return null
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is String) {
            throw ProgressCorruptedException("Tipo do campo '$fieldName' inválido (esperado String, recebido ${raw.javaClass.simpleName})")
        }
        return raw.trim().ifBlank { null }
    }

    private fun extractStrictBoolean(jsonObject: JSONObject, fieldName: String): Boolean {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw ProgressCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo")
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is Boolean) {
            throw ProgressCorruptedException("Tipo do campo '$fieldName' inválido (esperado Boolean, recebido ${raw.javaClass.simpleName})")
        }
        return raw
    }

    private fun extractStrictLong(jsonObject: JSONObject, fieldName: String): Long {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw ProgressCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo")
        }
        val raw = jsonObject.get(fieldName)
        val value = when (raw) {
            is Long -> raw
            is Int -> raw.toLong()
            else -> throw ProgressCorruptedException("Tipo do campo '$fieldName' inválido (esperado Long/Int, recebido ${raw.javaClass.simpleName})")
        }
        if (value < 0L) {
            throw ProgressCorruptedException("Valor do campo '$fieldName' não pode ser negativo (recebido $value)")
        }
        return value
    }

    private fun saveProgressAtomicInternal(items: List<ContentProgressItem>) {
        if (memoryOnly) {
            memoryItems = items.associateBy { it.progressKey }
            return
        }
        val jsonArray = org.json.JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("list_id", item.listId)
                put("content_type", item.contentType.name)
                put("content_id", item.contentId)
                put("episode_id", item.episodeId ?: JSONObject.NULL)
                put("position_ms", item.positionMs)
                put("duration_ms", item.durationMs)
                put("completed", item.completed)
                put("updated_at", item.updatedAt)
            }
            jsonArray.put(obj)
        }

        val rootObj = JSONObject().apply {
            put("progress_entries", jsonArray)
        }

        val jsonString = rootObj.toString(2)

        try {
            tempFile.writeText(jsonString, Charsets.UTF_8)
            setRestrictedPermissions(tempFile)

            Files.move(
                tempFile.toPath(),
                progressFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            setRestrictedPermissions(progressFile)
        } catch (e: ProgressStorageException) {
            throw e
        } catch (e: Exception) {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
            throw ProgressStorageException("Falha de gravação atômica do arquivo de progresso", e)
        }
    }

    private fun ensureStorageDirectoryExists() {
        if (memoryOnly) return
        if (!storageDirectory.exists()) {
            val created = storageDirectory.mkdirs()
            if (!created && !storageDirectory.exists()) {
                throw ProgressStorageException("Não foi possível criar o diretório de armazenamento de progresso")
            }
            setRestrictedPermissions(storageDirectory)
        }
    }

    private fun setRestrictedPermissions(file: File) {
        val path = file.toPath()
        try {
            val fileStore = Files.getFileStore(path)
            val aclView = Files.getFileAttributeView(path, AclFileAttributeView::class.java)
            if (aclView != null && fileStore.supportsFileAttributeView("acl")) {
                val owner = Files.getOwner(path)
                val userEntry = AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(owner)
                    .setPermissions(
                        AclEntryPermission.READ_DATA,
                        AclEntryPermission.WRITE_DATA,
                        AclEntryPermission.APPEND_DATA,
                        AclEntryPermission.READ_NAMED_ATTRS,
                        AclEntryPermission.WRITE_NAMED_ATTRS,
                        AclEntryPermission.EXECUTE,
                        AclEntryPermission.DELETE,
                        AclEntryPermission.READ_ATTRIBUTES,
                        AclEntryPermission.WRITE_ATTRIBUTES,
                        AclEntryPermission.READ_ACL,
                        AclEntryPermission.WRITE_ACL,
                        AclEntryPermission.SYNCHRONIZE
                    )
                    .build()
                aclView.acl = listOf(userEntry)
            } else if (fileStore.supportsFileAttributeView("posix")) {
                val perms = setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE
                )
                Files.setPosixFilePermissions(path, perms)
            }
        } catch (_: Exception) {
            // Ignora falhas não fatais ao definir permissões do SO
        }
    }

    private fun <T> executeWithFileLock(block: () -> T): T {
        if (memoryOnly) return synchronized(jvmProcessLock) {
            check(!memoryClosed) { "Sessao de avaliacao encerrada" }
            block()
        }
        synchronized(jvmProcessLock) {
            return RandomAccessFile(lockFile, "rw").use { raf ->
                raf.channel.lock().use {
                    block()
                }
            }
        }
    }
}
