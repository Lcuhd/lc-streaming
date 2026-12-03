package com.lcplayer.windows.identity

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.security.*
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

class IdentityCorruptedException(message: String, cause: Throwable? = null) : Exception(message, cause)
class IdentityStorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Gerenciador de persistência e validação da identidade do dispositivo e preferências no Windows.
 *
 * Diretrizes e mecanismos de segurança:
 * 1. PERSISTÊNCIA NATIVA WINDOWS:
 *    - Armazena em %APPDATA%\LCPlayer\identity.json por padrão.
 * 2. PARSING RIGOROSO E TIPAGEM ESTRITA COM ORG.JSON:
 *    - Validação estrita dos tipos exatos de cada campo ("device_id": String, "activation_key": String, "status": String, "created_at": Long/Int).
 *    - Suporta o campo opcional "primary_list_id": String? armazenando estritamente o ID estável da lista (sem credenciais Xtream).
 * 3. CONTROLE DE CONCORRÊNCIA MULTI-PROCESSO E MULTI-THREAD:
 *    - Sincronização intra-processo (JVM Lock) combinada com FileChannel.lock() no arquivo "identity.json.lock".
 * 4. GRAVAÇÃO ATÔMICA E PRESERVAÇÃO DE DADOS:
 *    - Escreve em arquivo temporário .tmp e aplica substituição atômica (StandardCopyOption.ATOMIC_MOVE).
 * 5. PROTEÇÃO DE ACESSO AO ARQUIVO (ACL / PERMISSÕES):
 *    - Configura ACLs de acesso exclusivo no Windows NTFS (AclFileAttributeView) ou POSIX (0600) quando suportado.
 * 6. PRIVACIDADE E SEGURANÇA:
 *    - Não imprime Device ID, KEY ou conteúdo do arquivo em mensagens de exceção ou logs.
 */
class WindowsIdentityStorage(
    private val storageDirectory: File = getDefaultStorageDirectory()
) {

    // Modo de avaliacao criado somente pela factory interna. Nunca usa arquivos.
    private var memoryOnly = false
    private var memoryClosed = false
    private var memoryCredentials: DeviceCredentials? = null

    internal fun closeMemorySession() {
        synchronized(jvmProcessLock) {
            check(memoryOnly) { "Armazenamento nao pertence a uma avaliacao" }
            memoryClosed = true
            memoryCredentials = null
        }
    }

    companion object {
        internal fun inMemory(initial: DeviceCredentials, storageDirectory: File = getDefaultStorageDirectory()): WindowsIdentityStorage =
            WindowsIdentityStorage(storageDirectory).apply {
                memoryOnly = true
                memoryCredentials = initial.copy(protectedContentKeys = initial.protectedContentKeys.toList())
            }

        private const val IDENTITY_FILE_NAME = "identity.json"
        private const val TEMP_FILE_NAME = "identity.json.tmp"
        private const val LOCK_FILE_NAME = "identity.json.lock"

        private val jvmProcessLock = Any()

        fun getDefaultStorageDirectory(): File {
            val appData = System.getenv("APPDATA")
            val baseDir = if (!appData.isNullOrBlank()) {
                File(appData, "LCPlayer")
            } else {
                File(System.getProperty("user.home"), ".lcplayer")
            }
            return baseDir
        }
    }

    private val identityFile: File get() = File(storageDirectory, IDENTITY_FILE_NAME)
    private val tempFile: File get() = File(storageDirectory, TEMP_FILE_NAME)
    private val lockFile: File get() = File(storageDirectory, LOCK_FILE_NAME)

    /**
     * Obtém as credenciais salvas ou gera uma nova identidade se for a primeiríssima execução.
     */
    fun getOrInitializeCredentials(): DeviceCredentials {
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            getOrInitializeCredentialsInternal()
        }
    }

    /**
     * Atualiza o status de ativação da identidade existente.
     */
    fun updateStatus(status: ActivationStatus, lastCheckedAt: Long = System.currentTimeMillis()): DeviceCredentials {
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(
                status = status,
                lastCheckedAt = lastCheckedAt
            )
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    /**
     * Salva ou remove o ID estável da lista principal preferida.
     * Salva estritamente o identificador numérico/string da lista, NUNCA armazenando credenciais Xtream.
     */
    fun savePrimaryListId(primaryListId: String?): DeviceCredentials {
        ensureStorageDirectoryExists()

        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(primaryListId = primaryListId)
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    /**
     * Retorna o ID estável da lista principal configurada como preferência, se houver.
     */
    fun getPrimaryListId(): String? {
        return getOrInitializeCredentials().primaryListId
    }

    /**
     * Salva a preferência de formato de hora (True para 24h, False para 12h AM/PM).
     */
    fun saveTimeFormat(is24h: Boolean): DeviceCredentials {
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(is24HourFormat = is24h)
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    /**
     * Retorna a preferência de formato de hora (True para 24h, False para 12h AM/PM).
     */
    fun is24HourFormat(): Boolean {
        return getOrInitializeCredentials().is24HourFormat
    }

    /**
     * Salva a preferência de próximo episódio automático.
     */
    fun saveAutoPlayNextEpisode(enabled: Boolean): DeviceCredentials {
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(autoPlayNextEpisode = enabled)
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    /**
     * Retorna a preferência de próximo episódio automático.
     */
    fun isAutoPlayNextEpisode(): Boolean {
        return getOrInitializeCredentials().autoPlayNextEpisode
    }

    /**
     * Salva a preferência de controle parental ativado.
     */
    fun saveParentalControlEnabled(enabled: Boolean): DeviceCredentials {
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(parentalControlEnabled = enabled)
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    /**
     * Salva as chaves de conteúdo protegido.
     */
    fun saveProtectedContentKeys(keys: List<String>): DeviceCredentials {
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val updated = current.copy(protectedContentKeys = keys.distinct())
            saveCredentialsAtomicInternal(updated)
            updated
        }
    }

    private fun isParentalDataCorrupted(current: DeviceCredentials): Boolean {
        val hasHash = !current.parentalPinHash.isNullOrBlank()
        val hasSalt = !current.parentalPinSalt.isNullOrBlank()
        return hasHash != hasSalt
    }

    fun setParentalPin(pin: String): ParentalVerificationResult {
        if (!ParentalPinSecurity.isValidPin(pin)) {
            return ParentalVerificationResult.InvalidFormat("O PIN deve conter exatamente 4 dígitos numéricos.")
        }
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            if (isParentalDataCorrupted(current)) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Dados parentais corrompidos. Impossível configurar novo PIN.")
            }
            if (!current.parentalPinHash.isNullOrBlank() || !current.parentalPinSalt.isNullOrBlank()) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Já existe um PIN parental configurado. Utilize a opção de alterar.")
            }

            val salt = ParentalPinSecurity.generateSalt()
            val hash = ParentalPinSecurity.hashPin(pin, salt)
            val updated = current.copy(
                parentalPinHash = hash,
                parentalPinSalt = salt,
                parentalPinFailCount = 0,
                parentalPinLockedUntil = 0L
            )
            saveCredentialsAtomicInternal(updated)
            ParentalVerificationResult.Success(updated)
        }
    }

    fun getOrGenerateInstallId(): String {
        if (memoryOnly) {
            return "windows-memory-install-id"
        }
        ensureStorageDirectoryExists()
        val file = File(storageDirectory, "install_id.txt")
        return try {
            if (file.exists()) {
                val content = file.readText(Charsets.UTF_8).trim()
                if (content.isNotBlank()) {
                    content
                } else {
                    generateAndSave(file)
                }
            } else {
                generateAndSave(file)
            }
        } catch (e: Exception) {
            throw IdentityStorageException("Falha ao persistir ou ler install_id no armazenamento local", e)
        }
    }

    private fun generateAndSave(file: File): String {
        val id = java.util.UUID.randomUUID().toString()
        ensureStorageDirectoryExists()
        file.writeText(id, Charsets.UTF_8)
        setRestrictedPermissions(file)
        return id
    }

    fun verifyParentalPin(pin: String): ParentalVerificationResult {
        if (!ParentalPinSecurity.isValidPin(pin)) {
            return ParentalVerificationResult.InvalidFormat("O PIN deve conter exatamente 4 dígitos numéricos.")
        }
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val now = System.currentTimeMillis()

            if (isParentalDataCorrupted(current)) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Dados parentais corrompidos ou incompletos.")
            }

            if (current.parentalPinHash.isNullOrBlank() || current.parentalPinSalt.isNullOrBlank()) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Nenhum PIN parental configurado.")
            }

            if (current.parentalPinFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS && now < current.parentalPinLockedUntil) {
                val remainingSecs = (current.parentalPinLockedUntil - now) / 1000L
                return@executeWithFileLock ParentalVerificationResult.LockedOut(remainingSecs.coerceAtLeast(1L))
            }

            val isValid = ParentalPinSecurity.verifyPin(pin, current.parentalPinSalt, current.parentalPinHash)
            if (isValid) {
                if (current.parentalPinFailCount > 0) {
                    val updated = current.copy(parentalPinFailCount = 0, parentalPinLockedUntil = 0L)
                    saveCredentialsAtomicInternal(updated)
                    ParentalVerificationResult.Success(updated)
                } else {
                    ParentalVerificationResult.Success(current)
                }
            } else {
                val newFailCount = if (now >= current.parentalPinLockedUntil) current.parentalPinFailCount + 1 else 1
                val lockedUntil = if (newFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS) now + ParentalPinSecurity.LOCKOUT_DURATION_MS else 0L
                val updated = current.copy(parentalPinFailCount = newFailCount, parentalPinLockedUntil = lockedUntil)
                saveCredentialsAtomicInternal(updated)

                val remainingAttempts = (ParentalPinSecurity.MAX_FAILED_ATTEMPTS - newFailCount).coerceAtLeast(0)
                if (newFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS) {
                    ParentalVerificationResult.LockedOut(ParentalPinSecurity.LOCKOUT_DURATION_MS / 1000L)
                } else {
                    ParentalVerificationResult.Incorrect(remainingAttempts)
                }
            }
        }
    }

    fun changeParentalPin(oldPin: String, newPin: String): ParentalVerificationResult {
        if (!ParentalPinSecurity.isValidPin(oldPin) || !ParentalPinSecurity.isValidPin(newPin)) {
            return ParentalVerificationResult.InvalidFormat("Os PINs devem conter exatamente 4 dígitos numéricos.")
        }
        ensureStorageDirectoryExists()
        return executeWithFileLock {
            val current = getOrInitializeCredentialsInternal()
            val now = System.currentTimeMillis()

            if (isParentalDataCorrupted(current)) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Dados parentais corrompidos ou incompletos.")
            }

            if (current.parentalPinHash.isNullOrBlank() || current.parentalPinSalt.isNullOrBlank()) {
                return@executeWithFileLock ParentalVerificationResult.InvalidFormat("Nenhum PIN parental configurado.")
            }

            if (current.parentalPinFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS && now < current.parentalPinLockedUntil) {
                val remainingSecs = (current.parentalPinLockedUntil - now) / 1000L
                return@executeWithFileLock ParentalVerificationResult.LockedOut(remainingSecs.coerceAtLeast(1L))
            }

            val isValid = ParentalPinSecurity.verifyPin(oldPin, current.parentalPinSalt, current.parentalPinHash)
            if (!isValid) {
                val newFailCount = if (now >= current.parentalPinLockedUntil) current.parentalPinFailCount + 1 else 1
                val lockedUntil = if (newFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS) now + ParentalPinSecurity.LOCKOUT_DURATION_MS else 0L
                val updated = current.copy(parentalPinFailCount = newFailCount, parentalPinLockedUntil = lockedUntil)
                saveCredentialsAtomicInternal(updated)

                val remainingAttempts = (ParentalPinSecurity.MAX_FAILED_ATTEMPTS - newFailCount).coerceAtLeast(0)
                return@executeWithFileLock if (newFailCount >= ParentalPinSecurity.MAX_FAILED_ATTEMPTS) {
                    ParentalVerificationResult.LockedOut(ParentalPinSecurity.LOCKOUT_DURATION_MS / 1000L)
                } else {
                    ParentalVerificationResult.Incorrect(remainingAttempts)
                }
            }

            val salt = ParentalPinSecurity.generateSalt()
            val hash = ParentalPinSecurity.hashPin(newPin, salt)
            val updated = current.copy(
                parentalPinHash = hash,
                parentalPinSalt = salt,
                parentalPinFailCount = 0,
                parentalPinLockedUntil = 0L
            )
            saveCredentialsAtomicInternal(updated)
            ParentalVerificationResult.Success(updated)
        }
    }

    private fun getOrInitializeCredentialsInternal(): DeviceCredentials {
        if (memoryOnly) return checkNotNull(memoryCredentials)
        return if (identityFile.exists()) {
            loadExistingCredentialsInternal()
        } else {
            val newDeviceId = WindowsDeviceIdentifierGenerator.generateDeviceId()
            val newKey = WindowsDeviceIdentifierGenerator.generateKey()
            val now = System.currentTimeMillis()

            val credentials = DeviceCredentials(
                deviceId = newDeviceId,
                key = newKey,
                status = ActivationStatus.WAITING_ACTIVATION,
                createdAt = now,
                lastCheckedAt = now,
                primaryListId = null
            )

            saveCredentialsAtomicInternal(credentials)
            credentials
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
            } catch (e: IdentityCorruptedException) {
                throw e
            } catch (e: IdentityStorageException) {
                throw e
            } catch (e: Exception) {
                throw IdentityStorageException("Falha ao adquirir trava de arquivo para inicialização da identidade", e)
            }
        }
    }

    private fun loadExistingCredentialsInternal(): DeviceCredentials {
        val content = try {
            identityFile.readText(Charsets.UTF_8).trim()
        } catch (e: Exception) {
            throw IdentityStorageException("Falha na leitura do arquivo de identidade", e)
        }

        if (content.isBlank()) {
            throw IdentityCorruptedException("Arquivo de identidade existente está vazio")
        }

        return parseAndValidateJsonContent(content)
    }

    private fun parseAndValidateJsonContent(jsonStr: String): DeviceCredentials {
        val jsonObject = try {
            JSONObject(jsonStr)
        } catch (e: JSONException) {
            throw IdentityCorruptedException("Formato JSON inválido no arquivo de identidade", e)
        }

        val deviceId = extractStrictString(jsonObject, "device_id")
        val key = extractStrictString(jsonObject, "activation_key")
        val statusStr = extractStrictString(jsonObject, "status")
        val createdAt = extractStrictLong(jsonObject, "created_at")
        val lastCheckedAt = extractOptionalStrictLong(jsonObject, "last_checked_at")
        val primaryListId = extractOptionalStrictString(jsonObject, "primary_list_id")

        if (!WindowsDeviceIdentifierGenerator.isValidDeviceId(deviceId)) {
            throw IdentityCorruptedException("Formato do identificador de dispositivo inválido")
        }

        if (!WindowsDeviceIdentifierGenerator.isValidKey(key)) {
            throw IdentityCorruptedException("Formato da chave de ativação inválido")
        }

        val status = ActivationStatus.entries.firstOrNull { it.name.equals(statusStr, ignoreCase = true) }
            ?: throw IdentityCorruptedException("Valor do campo 'status' não reconhecido: $statusStr")

        val is24HourFormat = if (jsonObject.has("is_24h_format") && !jsonObject.isNull("is_24h_format")) {
            jsonObject.optBoolean("is_24h_format", true)
        } else {
            true
        }

        val autoPlayNextEpisode = if (jsonObject.has("auto_play_next_episode") && !jsonObject.isNull("auto_play_next_episode")) {
            jsonObject.optBoolean("auto_play_next_episode", true)
        } else {
            true
        }

        val parentalPinHash = extractOptionalStrictString(jsonObject, "parental_pin_hash")
        val parentalPinSalt = extractOptionalStrictString(jsonObject, "parental_pin_salt")
        val parentalPinFailCount = if (jsonObject.has("parental_pin_fail_count") && !jsonObject.isNull("parental_pin_fail_count")) {
            jsonObject.optInt("parental_pin_fail_count", 0)
        } else {
            0
        }
        val parentalPinLockedUntil = if (jsonObject.has("parental_pin_locked_until") && !jsonObject.isNull("parental_pin_locked_until")) {
            jsonObject.optLong("parental_pin_locked_until", 0L)
        } else {
            0L
        }
        val parentalControlEnabled = if (jsonObject.has("parental_control_enabled") && !jsonObject.isNull("parental_control_enabled")) {
            jsonObject.optBoolean("parental_control_enabled", false)
        } else {
            false
        }
        val protectedContentKeys = mutableListOf<String>()
        if (jsonObject.has("protected_content_keys") && !jsonObject.isNull("protected_content_keys")) {
            val jsonArray = jsonObject.optJSONArray("protected_content_keys")
            if (jsonArray != null) {
                for (i in 0 until jsonArray.length()) {
                    val key = jsonArray.optString(i)
                    if (!key.isNullOrBlank()) {
                        protectedContentKeys.add(key)
                    }
                }
            }
        }

        return DeviceCredentials(
            deviceId = deviceId,
            key = key,
            status = status,
            createdAt = createdAt,
            lastCheckedAt = lastCheckedAt,
            primaryListId = primaryListId,
            is24HourFormat = is24HourFormat,
            autoPlayNextEpisode = autoPlayNextEpisode,
            parentalPinHash = parentalPinHash,
            parentalPinSalt = parentalPinSalt,
            parentalPinFailCount = parentalPinFailCount,
            parentalPinLockedUntil = parentalPinLockedUntil,
            parentalControlEnabled = parentalControlEnabled,
            protectedContentKeys = protectedContentKeys
        )
    }

    private fun extractStrictString(jsonObject: JSONObject, fieldName: String): String {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw IdentityCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo")
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is String) {
            throw IdentityCorruptedException("Tipo do campo '$fieldName' inválido (esperado String, recebido ${raw.javaClass.simpleName})")
        }
        return raw
    }

    private fun extractOptionalStrictString(jsonObject: JSONObject, fieldName: String): String? {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            return null
        }
        val raw = jsonObject.get(fieldName)
        if (raw !is String) {
            throw IdentityCorruptedException("Tipo do campo '$fieldName' inválido (esperado String, recebido ${raw.javaClass.simpleName})")
        }
        return raw.ifBlank { null }
    }

    private fun extractStrictLong(jsonObject: JSONObject, fieldName: String): Long {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            throw IdentityCorruptedException("Campo obrigatório '$fieldName' ausente ou nulo")
        }
        val raw = jsonObject.get(fieldName)
        return when (raw) {
            is Long -> raw
            is Int -> raw.toLong()
            else -> throw IdentityCorruptedException("Tipo do campo '$fieldName' inválido (esperado inteiro Long/Int, recebido ${raw.javaClass.simpleName})")
        }
    }

    private fun extractOptionalStrictLong(jsonObject: JSONObject, fieldName: String): Long? {
        if (!jsonObject.has(fieldName) || jsonObject.isNull(fieldName)) {
            return null
        }
        val raw = jsonObject.get(fieldName)
        return when (raw) {
            is Long -> raw
            is Int -> raw.toLong()
            else -> throw IdentityCorruptedException("Tipo do campo '$fieldName' inválido (esperado inteiro Long/Int, recebido ${raw.javaClass.simpleName})")
        }
    }

    private fun saveCredentialsAtomicInternal(credentials: DeviceCredentials) {
        if (memoryOnly) {
            memoryCredentials = credentials.copy(protectedContentKeys = credentials.protectedContentKeys.toList())
            return
        }
        val jsonObject = JSONObject().apply {
            put("device_id", credentials.deviceId)
            put("activation_key", credentials.key)
            put("status", credentials.status.name)
            put("created_at", credentials.createdAt)
            put("last_checked_at", credentials.lastCheckedAt ?: JSONObject.NULL)
            put("primary_list_id", credentials.primaryListId ?: JSONObject.NULL)
            put("is_24h_format", credentials.is24HourFormat)
            put("auto_play_next_episode", credentials.autoPlayNextEpisode)
            put("parental_pin_hash", credentials.parentalPinHash ?: JSONObject.NULL)
            put("parental_pin_salt", credentials.parentalPinSalt ?: JSONObject.NULL)
            put("parental_pin_fail_count", credentials.parentalPinFailCount)
            put("parental_pin_locked_until", credentials.parentalPinLockedUntil)
            put("parental_control_enabled", credentials.parentalControlEnabled)
            val protectedArray = org.json.JSONArray()
            credentials.protectedContentKeys.forEach { protectedArray.put(it) }
            put("protected_content_keys", protectedArray)
        }

        val jsonString = jsonObject.toString(2)

        try {
            tempFile.writeText(jsonString, Charsets.UTF_8)
            setRestrictedPermissions(tempFile)

            Files.move(
                tempFile.toPath(),
                identityFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            setRestrictedPermissions(identityFile)
        } catch (e: IdentityStorageException) {
            throw e
        } catch (e: Exception) {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
            throw IdentityStorageException("Falha de gravação atômica da identidade", e)
        }
    }

    private fun ensureStorageDirectoryExists() {
        if (memoryOnly) return
        if (!storageDirectory.exists()) {
            val created = storageDirectory.mkdirs()
            if (!created && !storageDirectory.exists()) {
                throw IdentityStorageException("Não foi possível criar o diretório de armazenamento de identidade")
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
            } else {
                file.setReadable(true, true)
                file.setWritable(true, true)
            }
        } catch (e: Exception) {
            throw IdentityStorageException("Falha ao aplicar permissões restritas de segurança no arquivo", e)
        }
    }
}
