package com.lcplayer.windows.identity

import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import org.json.JSONArray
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

class FavoritesStorageException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class FavoritesCorruptedException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Gerenciador de persistência local para Favoritos de TV ao vivo, Filmes VOD e Séries no Windows.
 *
 * Diretrizes e mecanismos de segurança:
 * 1. PERSISTÊNCIA NATIVA WINDOWS:
 *    - Armazena em %APPDATA%\LCPlayer\favorites.json por padrão.
 * 2. CHAVE COMPOSTA DETERMINÍSTICA E SEM COLISÕES:
 *    - Codifica cada segmento de forma inequívoca com URLEncoder, impedindo colisões entre listas e tipos.
 * 3. ISOLAMENTO E PRIVACIDADE ESTRITA:
 *    - NUNCA armazena capas, títulos, URLs de reprodução, DNS, usuário, senha, tokens ou cópias de catálogos.
 * 4. PROTEÇÃO RIGOROSA CONTRA PERDA OU CORRUPÇÃO SILENCIOSA:
 *    - Validação estrita de presença e tipos exatos de todos os campos.
 *    - Arquivo existente porém em branco lança FavoritesCorruptedException sem sobrescrever dados originais.
 * 5. CONTROLE DE CONCORRÊNCIA MULTI-PROCESSO E MULTI-THREAD:
 *    - Sincronização intra-processo (JVM Lock) combinada com FileChannel.lock() no arquivo "favorites.json.lock".
 * 6. GRAVAÇÃO ATÔMICA:
 *    - Escreve em arquivo temporário .tmp e aplica substituição atômica (StandardCopyOption.ATOMIC_MOVE).
 */
class WindowsFavoritesStorage(
    private val storageDirectory: File = getDefaultStorageDirectory()
) {

    // Modo de avaliacao criado somente pela factory interna. Nunca usa arquivos.
    private var memoryOnly = false
    private var memoryClosed = false
    private var memoryItems: Map<String, FavoriteItem> = emptyMap()

    internal fun closeMemorySession() {
        synchronized(jvmProcessLock) {
            check(memoryOnly) { "Armazenamento nao pertence a uma avaliacao" }
            memoryClosed = true
            memoryItems = emptyMap()
        }
    }

    companion object {
        internal fun inMemory(storageDirectory: File = getDefaultStorageDirectory()): WindowsFavoritesStorage =
            WindowsFavoritesStorage(storageDirectory).apply { memoryOnly = true }

        private const val FAVORITES_FILE_NAME = "favorites.json"
        private const val TEMP_FILE_NAME = "favorites.json.tmp"
        private const val LOCK_FILE_NAME = "favorites.json.lock"

        private val jvmProcessLock = Any()

        fun getDefaultStorageDirectory(): File {
            return WindowsIdentityStorage.getDefaultStorageDirectory()
        }
    }

    private val favoritesFile: File get() = File(storageDirectory, FAVORITES_FILE_NAME)
    private val tempFile: File get() = File(storageDirectory, TEMP_FILE_NAME)
    private val lockFile: File get() = File(storageDirectory, LOCK_FILE_NAME)

    fun addFavorite(
        listId: String,
        contentType: FavoriteContentType,
        contentId: String
    ): FavoriteItem {
        val cleanListId = listId.trim()
        val cleanContentId = contentId.trim()

        require(cleanListId.isNotEmpty()) { "Identificador 'listId' não pode ser vazio" }
        require(cleanContentId.isNotEmpty()) { "Identificador 'contentId' não pode ser vazio" }

        ensureStorageDirectoryExists()

        val targetKey = FavoriteItem.buildFavoriteKey(cleanListId, contentType, cleanContentId)

        return executeWithFileLock {
            val currentMap = loadExistingFavoritesInternal().toMutableMap()
            val newItem = FavoriteItem(
                listId = cleanListId,
                contentType = contentType,
                contentId = cleanContentId,
                favoriteKey = targetKey
            )
            currentMap[targetKey] = newItem
            saveFavoritesAtomicInternal(currentMap.values)
            newItem
        }
    }

    fun removeFavorite(
        listId: String,
        contentType: FavoriteContentType,
        contentId: String
    ): Boolean {
        val cleanListId = listId.trim()
        val cleanContentId = contentId.trim()
        if (cleanListId.isEmpty() || cleanContentId.isEmpty()) return false

        ensureStorageDirectoryExists()

        val targetKey = FavoriteItem.buildFavoriteKey(cleanListId, contentType, cleanContentId)

        return executeWithFileLock {
            val currentMap = loadExistingFavoritesInternal().toMutableMap()
            val removed = currentMap.remove(targetKey) != null
            if (removed) {
                saveFavoritesAtomicInternal(currentMap.values)
            }
            removed
        }
    }

    fun isFavorite(
        listId: String,
        contentType: FavoriteContentType,
        contentId: String
    ): Boolean {
        val cleanListId = listId.trim()
        val cleanContentId = contentId.trim()
        if (cleanListId.isEmpty() || cleanContentId.isEmpty()) return false

        ensureStorageDirectoryExists()

        return executeWithFileLock {
            val currentMap = loadExistingFavoritesInternal()
            currentMap.containsKey(targetKey(cleanListId, contentType, cleanContentId))
        }
    }

    private fun targetKey(listId: String, contentType: FavoriteContentType, contentId: String): String {
        return FavoriteItem.buildFavoriteKey(listId, contentType, contentId)
    }

    fun getFavoritesForList(listId: String): List<FavoriteItem> {
        val cleanListId = listId.trim()
        if (cleanListId.isEmpty()) return emptyList()

        ensureStorageDirectoryExists()

        return executeWithFileLock {
            loadExistingFavoritesInternal().values.filter { it.listId == cleanListId }
        }
    }

    fun getFavoritesForListAndType(listId: String, contentType: FavoriteContentType): List<FavoriteItem> {
        val cleanListId = listId.trim()
        if (cleanListId.isEmpty()) return emptyList()

        ensureStorageDirectoryExists()

        return executeWithFileLock {
            loadExistingFavoritesInternal().values.filter { it.listId == cleanListId && it.contentType == contentType }
        }
    }

    fun getAllFavorites(): List<FavoriteItem> {
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            loadExistingFavoritesInternal().values.toList()
        }
    }

    private fun loadExistingFavoritesInternal(): Map<String, FavoriteItem> {
        if (memoryOnly) return memoryItems
        if (!favoritesFile.exists()) {
            return emptyMap()
        }

        val content = try {
            favoritesFile.readText(Charsets.UTF_8).trim()
        } catch (e: Exception) {
            throw FavoritesStorageException("Falha na leitura do arquivo de favoritos", e)
        }

        if (content.isBlank()) {
            throw FavoritesCorruptedException("Arquivo de favoritos existente está vazio")
        }

        return parseAndValidateJsonContent(content)
    }

    private fun parseAndValidateJsonContent(jsonStr: String): Map<String, FavoriteItem> {
        val jsonArray = try {
            JSONArray(jsonStr)
        } catch (e: JSONException) {
            throw FavoritesCorruptedException("Formato JSON inválido no arquivo de favoritos", e)
        }

        val map = mutableMapOf<String, FavoriteItem>()
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i)
                ?: throw FavoritesCorruptedException("Elemento inválido no array de favoritos (esperado objeto JSON)")

            val listId = extractStrictString(obj, "list_id")
            val contentTypeStr = extractStrictString(obj, "content_type")
            val contentId = extractStrictString(obj, "content_id")

            val contentType = FavoriteContentType.entries.firstOrNull { it.name.equals(contentTypeStr, ignoreCase = true) }
                ?: throw FavoritesCorruptedException("Tipo de conteúdo de favorito desconhecido: $contentTypeStr")

            val item = FavoriteItem(
                listId = listId,
                contentType = contentType,
                contentId = contentId
            )

            if (map.containsKey(item.favoriteKey)) {
                throw FavoritesCorruptedException("Registro duplicado detectado para a chave de favorito: ${item.favoriteKey}")
            }

            map[item.favoriteKey] = item
        }

        return map
    }

    private fun saveFavoritesAtomicInternal(items: Collection<FavoriteItem>) {
        if (memoryOnly) {
            memoryItems = items.associateBy { it.favoriteKey }
            return
        }
        val jsonArray = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("list_id", item.listId)
                put("content_type", item.contentType.name)
                put("content_id", item.contentId)
            }
            jsonArray.put(obj)
        }

        val jsonString = jsonArray.toString(2)

        try {
            tempFile.writeText(jsonString, Charsets.UTF_8)
            setRestrictedPermissions(tempFile)

            Files.move(
                tempFile.toPath(),
                favoritesFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            setRestrictedPermissions(favoritesFile)
        } catch (e: FavoritesStorageException) {
            throw e
        } catch (e: Exception) {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
            throw FavoritesStorageException("Falha de gravação atômica dos favoritos", e)
        }
    }

    private fun <T> executeWithFileLock(action: () -> T): T {
        if (memoryOnly) return synchronized(jvmProcessLock) {
            check(!memoryClosed) { "Sessao de avaliacao encerrada" }
            action()
        }
        ensureStorageDirectoryExists()
        synchronized(jvmProcessLock) {
            return try {
                RandomAccessFile(lockFile, "rw").use { raf ->
                    raf.channel.use { channel ->
                        val lock = channel.lock()
                        try {
                            action()
                        } finally {
                            lock.release()
                        }
                    }
                }
            } catch (e: FavoritesCorruptedException) {
                throw e
            } catch (e: FavoritesStorageException) {
                throw e
            } catch (e: Exception) {
                throw FavoritesStorageException("Falha ao adquirir trava de arquivo para armazenamento de favoritos", e)
            }
        }
    }

    private fun ensureStorageDirectoryExists() {
        if (memoryOnly) return
        if (!storageDirectory.exists()) {
            val created = storageDirectory.mkdirs()
            if (!created && !storageDirectory.exists()) {
                throw FavoritesStorageException("Não foi possível criar o diretório de armazenamento de favoritos")
            }
            setRestrictedPermissions(storageDirectory)
        }
    }

    private fun extractStrictString(jsonObject: JSONObject, fieldName: String): String {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw FavoritesCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo no registro de favorito")
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is String) {
            throw FavoritesCorruptedException("Tipo do campo '$fieldName' inválido (esperado String, recebido ${raw.javaClass.simpleName})")
        }
        return raw.trim().ifBlank {
            throw FavoritesCorruptedException("Campo obrigatório '$fieldName' está em branco")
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
}
