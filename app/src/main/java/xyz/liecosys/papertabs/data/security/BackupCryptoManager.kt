// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.modes.XChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class BackupLineDto(
    val text: String,
    val isChecklist: Boolean,
    val isChecked: Boolean,
    val lineType: String = "TEXT"
)

data class BackupFolderDto(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

data class BackupSettingsDto(
    val fontStyle: String? = null,
    val themeMode: String? = null,
    val appLockEnabled: Boolean? = null,
    val autoSortChecked: Boolean? = null,
    val appIconColor: String? = null,
    val flagSecureEnabled: Boolean? = null,
    val hideLockedTitles: Boolean? = null,
    val defaultNoteColor: String? = null,
    val trashRetentionDays: Int? = null,
    val isListView: Boolean? = null
)

data class BackupPayload(
    val folders: List<BackupFolderDto> = emptyList(),
    val notes: List<BackupNoteDto> = emptyList(),
    val settings: BackupSettingsDto? = null
)

data class BackupNoteDto(
    val title: String,
    val colorHex: String,
    val isPinned: Boolean,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lines: List<BackupLineDto>
)

enum class PassphraseTier {
    EMPTY,
    WEAK,
    FAIR,
    GOOD,
    STRONG
}

data class PassphraseStrength(
    val tier: PassphraseTier,
    val score: Float,
    val label: String,
    val warning: String?
)

object BackupCryptoManager {

    private val MAGIC = "SNBK1".toByteArray(StandardCharsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val XCHACHA_NONCE_LEN = 24
    private const val AES_GCM_NONCE_LEN = 12
    private const val TAG_BITS = 128

    private const val EXPECTED_FORMAT = "papertabs-offline-backup"
    private const val CURRENT_VERSION = 3
    private const val ARGON2_MEMORY_KB = 65536
    private const val ARGON2_ITERATIONS = 3
    private const val ARGON2_PARALLELISM = 1

    const val MIN_PASSPHRASE_LENGTH = 12
    const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    const val MAX_BACKUP_NOTES = 20_000
    const val MAX_LINES_PER_NOTE = 50_000
    const val MAX_TITLE_CHARS = 2_000
    const val MAX_LINE_CHARS = 100_000
    const val MAX_FOLDER_NAME_CHARS = 200
    const val MAX_FOLDERS = 10_000

    private val VALID_REPEATS = setOf("DAILY", "WEEKDAYS", "WEEKLY")

    internal fun normalizeFolders(folders: List<BackupFolderDto>): List<BackupFolderDto> {
        val unique = LinkedHashMap<Long, BackupFolderDto>()
        for (f in folders) unique.putIfAbsent(f.id, f)

        fun topLevelParentOf(folder: BackupFolderDto): Long? {
            if (folder.parentId == null) return null
            val visited = HashSet<Long>()
            visited.add(folder.id)
            var current = folder
            while (true) {
                val parentId = current.parentId ?: break
                val next = unique[parentId] ?: break
                if (!visited.add(next.id)) return null
                current = next
            }
            return if (current.id == folder.id) null else current.id
        }

        val resolved = unique.values.map { it.copy(parentId = topLevelParentOf(it)) }
        return resolved.filter { it.parentId == null } + resolved.filter { it.parentId != null }
    }

    private fun validateForExport(
        notes: List<NoteWithLines>,
        folders: List<xyz.liecosys.papertabs.data.local.FolderEntity>
    ) {
        require(notes.size <= MAX_BACKUP_NOTES) {
            "Too many notes to back up in one file (max $MAX_BACKUP_NOTES)."
        }
        require(folders.size <= MAX_FOLDERS) {
            "Too many folders to back up in one file (max $MAX_FOLDERS)."
        }
        folders.forEach {
            require(it.name.length <= MAX_FOLDER_NAME_CHARS) {
                "A folder name is too long to back up (max $MAX_FOLDER_NAME_CHARS characters)."
            }
        }
        notes.forEach { item ->
            require(item.note.title.length <= MAX_TITLE_CHARS) {
                "A note title is too long to back up (max $MAX_TITLE_CHARS characters)."
            }
            require(item.lines.size <= MAX_LINES_PER_NOTE) {
                "A note has too many lines to back up (max $MAX_LINES_PER_NOTE)."
            }
            item.lines.forEach {
                require(it.text.length <= MAX_LINE_CHARS) {
                    "A note line is too long to back up (max $MAX_LINE_CHARS characters)."
                }
            }
        }
    }

    private val VALID_LINE_TYPES = setOf(
        NoteLineEntity.TYPE_TEXT,
        NoteLineEntity.TYPE_CHECKBOX,
        NoteLineEntity.TYPE_BULLET,
        NoteLineEntity.TYPE_NUMBER
    )

    fun normalizePassphrase(passphrase: String): String =
        Normalizer.normalize(passphrase, Normalizer.Form.NFKC)

    fun evaluatePassphraseStrength(passphrase: String): PassphraseStrength {
        val normalized = normalizePassphrase(passphrase)
        if (normalized.isEmpty()) {
            return PassphraseStrength(
                tier = PassphraseTier.EMPTY,
                score = 0f,
                label = "",
                warning = null
            )
        }
        val len = normalized.length
        val hasLower = normalized.any { it.isLowerCase() }
        val hasUpper = normalized.any { it.isUpperCase() }
        val hasDigit = normalized.any { it.isDigit() }
        val hasSymbol = normalized.any { !it.isLetterOrDigit() && !it.isWhitespace() }
        val hasSpace = normalized.any { it.isWhitespace() }
        val uniqueChars = normalized.toSet().size

        var points = 0
        points += when {
            len >= 16 -> 4
            len >= 12 -> 3
            len >= 8 -> 2
            len >= 4 -> 1
            else -> 0
        }
        val varietyCount = listOf(hasLower, hasUpper, hasDigit, hasSymbol || hasSpace).count { it }
        points += (varietyCount - 1).coerceAtLeast(0)
        if (uniqueChars <= 3 && len >= 4) points = (points - 2).coerceAtLeast(0)

        return when {
            len < MIN_PASSPHRASE_LENGTH -> PassphraseStrength(
                tier = PassphraseTier.WEAK,
                score = 0.12f,
                label = "Too short",
                warning = "Use at least $MIN_PASSPHRASE_LENGTH characters."
            )
            points <= 2 || len < 8 -> PassphraseStrength(
                tier = PassphraseTier.WEAK,
                score = 0.28f,
                label = "Weak",
                warning = "Short passphrases are easier to guess. 12+ chars or 3+ words recommended."
            )
            points <= 4 -> PassphraseStrength(
                tier = PassphraseTier.FAIR,
                score = 0.55f,
                label = "Fair",
                warning = if (len < 10) "Adding a few more characters will make this stronger." else null
            )
            points == 5 -> PassphraseStrength(
                tier = PassphraseTier.GOOD,
                score = 0.78f,
                label = "Good",
                warning = null
            )
            else -> PassphraseStrength(
                tier = PassphraseTier.STRONG,
                score = 1.0f,
                label = "Strong",
                warning = null
            )
        }
    }

    fun encryptBackup(
        notes: List<NoteWithLines>,
        passphrase: String,
        folders: List<xyz.liecosys.papertabs.data.local.FolderEntity> = emptyList(),
        settings: BackupSettingsDto? = null
    ): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }

        validateForExport(notes, folders)
        val exportFolders = normalizeFolders(
            folders.map { BackupFolderDto(it.id, it.name, it.parentId, it.sortOrder, it.createdAt) }
        )

        val jsonRoot = JSONObject().apply {
            put("format", EXPECTED_FORMAT)
            put("version", CURRENT_VERSION)
            put("kdf", "argon2id")
            put("kdfMemKiB", ARGON2_MEMORY_KB)
            put("kdfIter", ARGON2_ITERATIONS)
            put("kdfParallelism", ARGON2_PARALLELISM)
            put("exportedAt", System.currentTimeMillis())
            val arr = JSONArray()
            notes.forEach { item ->
                val noteObj = JSONObject().apply {
                    put("title", item.note.title)
                    put("colorHex", item.note.colorHex)
                    put("isPinned", item.note.isPinned)
                    put("isLocked", item.note.isLocked)
                    item.note.folderId?.let { put("folderId", it) }
                    item.note.reminderAt?.let { put("reminderAt", it) }
                    item.note.reminderRepeat?.let { put("reminderRepeat", it) }
                    item.note.destructAt?.let { put("destructAt", it) }
                    item.note.destructNotifyMinutes?.let { put("destructNotifyMinutes", it) }
                    put("createdAt", item.note.createdAt)
                    put("updatedAt", item.note.updatedAt)
                    val linesArr = JSONArray()
                    item.sortedLines().forEach { line ->
                        linesArr.put(
                            JSONObject().apply {
                                put("text", line.text)
                                put("isChecklist", line.isChecklist)
                                put("isChecked", line.isChecked)
                                put("lineType", line.lineType)
                            }
                        )
                    }
                    put("lines", linesArr)
                }
                arr.put(noteObj)
            }
            val folderArr = JSONArray()
            exportFolders.forEach { folder ->
                folderArr.put(
                    JSONObject().apply {
                        put("id", folder.id)
                        put("name", folder.name)
                        folder.parentId?.let { put("parentId", it) }
                        put("sortOrder", folder.sortOrder)
                        put("createdAt", folder.createdAt)
                    }
                )
            }
            put("folders", folderArr)
            put("notes", arr)
            if (settings != null) {
                put(
                    "settings",
                    JSONObject().apply {
                        settings.fontStyle?.let { put("fontStyle", it) }
                        settings.themeMode?.let { put("themeMode", it) }
                        settings.appLockEnabled?.let { put("appLockEnabled", it) }
                        settings.autoSortChecked?.let { put("autoSortChecked", it) }
                        settings.appIconColor?.let { put("appIconColor", it) }
                        settings.flagSecureEnabled?.let { put("flagSecureEnabled", it) }
                        settings.hideLockedTitles?.let { put("hideLockedTitles", it) }
                        settings.defaultNoteColor?.let { put("defaultNoteColor", it) }
                        settings.trashRetentionDays?.let { put("trashRetentionDays", it) }
                        settings.isListView?.let { put("isListView", it) }
                    }
                )
            }
        }
        val plaintext = jsonRoot.toString().toByteArray(StandardCharsets.UTF_8)

        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val nonce1 = ByteArray(XCHACHA_NONCE_LEN).also { rng.nextBytes(it) }
        val nonce2 = ByteArray(AES_GCM_NONCE_LEN).also { rng.nextBytes(it) }

        val derived = deriveKeys(normalized, salt)
        val xchachaKey = derived.copyOfRange(0, 32)
        val aesKey = derived.copyOfRange(32, 64)
        derived.fill(0)

        var layer1: ByteArray? = null
        return try {
            layer1 = xchacha20Poly1305Encrypt(xchachaKey, nonce1, plaintext, MAGIC)
            val layer2 = aesGcmEncrypt(aesKey, nonce2, layer1, MAGIC + salt + nonce1)

            val out = ByteArrayOutputStream(MAGIC.size + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN + layer2.size)
            out.write(MAGIC)
            out.write(salt)
            out.write(nonce1)
            out.write(nonce2)
            out.write(layer2)
            out.toByteArray()
        } finally {
            plaintext.fill(0)
            layer1?.fill(0)
            xchachaKey.fill(0)
            aesKey.fill(0)
        }
    }

    fun decryptBackup(blob: ByteArray, passphrase: String): List<BackupNoteDto> =
        decryptBackupWithFolders(blob, passphrase).notes

    fun decryptBackupWithFolders(blob: ByteArray, passphrase: String): BackupPayload {
        require(blob.size <= MAX_BACKUP_BYTES) {
            "Backup file is too large (max ${MAX_BACKUP_BYTES / (1024 * 1024)} MB)."
        }
        val headerLen = MAGIC.size + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN
        require(blob.size > headerLen + 32) { "Invalid or corrupted backup file." }

        val magic = blob.copyOfRange(0, MAGIC.size)
        require(magic.contentEquals(MAGIC)) { "Unrecognized backup format." }

        val normalized = normalizePassphrase(passphrase)
        var pos = MAGIC.size
        val salt = blob.copyOfRange(pos, pos + SALT_LEN); pos += SALT_LEN
        val nonce1 = blob.copyOfRange(pos, pos + XCHACHA_NONCE_LEN); pos += XCHACHA_NONCE_LEN
        val nonce2 = blob.copyOfRange(pos, pos + AES_GCM_NONCE_LEN); pos += AES_GCM_NONCE_LEN
        val layer2 = blob.copyOfRange(pos, blob.size)

        val derived = deriveKeys(normalized, salt)
        val xchachaKey = derived.copyOfRange(0, 32)
        val aesKey = derived.copyOfRange(32, 64)
        derived.fill(0)

        var layer1: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            layer1 = aesGcmDecrypt(aesKey, nonce2, layer2, MAGIC + salt + nonce1)
            plaintext = xchacha20Poly1305Decrypt(xchachaKey, nonce1, layer1, MAGIC)
            val json = JSONObject(String(plaintext, StandardCharsets.UTF_8))

            val format = json.optString("format", "")
            if (format.isNotEmpty() && format != EXPECTED_FORMAT) {
                throw IllegalArgumentException("Unrecognized backup payload format.")
            }
            val version = json.optInt("version", 1)
            if (version < 1 || version > CURRENT_VERSION) {
                throw IllegalArgumentException("Unsupported backup version ($version). Please update PaperTabs.")
            }

            val arr = json.getJSONArray("notes")
            if (arr.length() > MAX_BACKUP_NOTES) {
                throw IllegalArgumentException("Backup exceeds maximum supported note count ($MAX_BACKUP_NOTES).")
            }

            val validColors = PaperPalette.PastelSwatches.map { it.hex.uppercase() }.toSet()
            val result = ArrayList<BackupNoteDto>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawColor = obj.optString("colorHex", PaperPalette.DefaultColorHex)
                val safeColor = if (rawColor.uppercase() in validColors) rawColor else PaperPalette.DefaultColorHex

                val linesArr = obj.optJSONArray("lines") ?: JSONArray()
                val lineCount = linesArr.length().coerceAtMost(MAX_LINES_PER_NOTE)
                val lines = ArrayList<BackupLineDto>(lineCount)
                for (j in 0 until lineCount) {
                    val lObj = linesArr.getJSONObject(j)
                    val isChk = lObj.optBoolean("isChecklist", false)
                    val rawType = lObj.optString("lineType", "").ifBlank {
                        if (isChk) NoteLineEntity.TYPE_CHECKBOX else NoteLineEntity.TYPE_TEXT
                    }
                    val safeType = if (rawType in VALID_LINE_TYPES) rawType else NoteLineEntity.TYPE_TEXT
                    lines.add(
                        BackupLineDto(
                            text = lObj.optString("text", "").take(MAX_LINE_CHARS),
                            isChecklist = isChk || safeType == NoteLineEntity.TYPE_CHECKBOX,
                            isChecked = lObj.optBoolean("isChecked", false),
                            lineType = safeType
                        )
                    )
                }
                result.add(
                    BackupNoteDto(
                        title = obj.optString("title", "").take(MAX_TITLE_CHARS),
                        colorHex = safeColor,
                        isPinned = obj.optBoolean("isPinned", false),
                        isLocked = obj.optBoolean("isLocked", false),
                        reminderAt = if (obj.has("reminderAt") && !obj.isNull("reminderAt")) obj.optLong("reminderAt") else null,
                        reminderRepeat = obj.optString("reminderRepeat", "").takeIf { it in VALID_REPEATS },
                        destructAt = if (obj.has("destructAt") && !obj.isNull("destructAt")) obj.optLong("destructAt") else null,
                        destructNotifyMinutes = if (obj.has("destructNotifyMinutes") && !obj.isNull("destructNotifyMinutes")) obj.optInt("destructNotifyMinutes") else null,
                        folderId = if (obj.has("folderId") && !obj.isNull("folderId")) obj.optLong("folderId") else null,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        lines = lines
                    )
                )
            }
            val foldersArr = json.optJSONArray("folders") ?: JSONArray()
            val folders = ArrayList<BackupFolderDto>(foldersArr.length())
            for (i in 0 until foldersArr.length().coerceAtMost(MAX_FOLDERS)) {
                val fObj = foldersArr.getJSONObject(i)
                folders.add(
                    BackupFolderDto(
                        id = fObj.optLong("id", 0L),
                        name = fObj.optString("name", "Folder").take(MAX_FOLDER_NAME_CHARS),
                        parentId = if (fObj.has("parentId") && !fObj.isNull("parentId")) fObj.optLong("parentId") else null,
                        sortOrder = fObj.optInt("sortOrder", i),
                        createdAt = fObj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            val settingsObj = json.optJSONObject("settings")
            val parsedSettings = settingsObj?.let { s ->
                BackupSettingsDto(
                    fontStyle = if (s.has("fontStyle")) s.optString("fontStyle") else null,
                    themeMode = if (s.has("themeMode")) s.optString("themeMode") else null,
                    appLockEnabled = if (s.has("appLockEnabled")) s.optBoolean("appLockEnabled") else null,
                    autoSortChecked = if (s.has("autoSortChecked")) s.optBoolean("autoSortChecked") else null,
                    appIconColor = if (s.has("appIconColor")) s.optString("appIconColor") else null,
                    flagSecureEnabled = if (s.has("flagSecureEnabled")) s.optBoolean("flagSecureEnabled") else null,
                    hideLockedTitles = if (s.has("hideLockedTitles")) s.optBoolean("hideLockedTitles") else null,
                    defaultNoteColor = if (s.has("defaultNoteColor")) s.optString("defaultNoteColor") else null,
                    trashRetentionDays = if (s.has("trashRetentionDays")) s.optInt("trashRetentionDays") else null,
                    isListView = if (s.has("isListView")) s.optBoolean("isListView") else null
                )
            }
            BackupPayload(folders = normalizeFolders(folders), notes = result, settings = parsedSettings)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Wrong passphrase or corrupted backup file.", e)
        } finally {
            layer1?.fill(0)
            plaintext?.fill(0)
            xchachaKey.fill(0)
            aesKey.fill(0)
        }
    }

    private fun deriveKeys(normalizedPassphrase: String, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(ARGON2_MEMORY_KB)
            .withIterations(ARGON2_ITERATIONS)
            .withParallelism(ARGON2_PARALLELISM)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(64)
        val passBytes = normalizedPassphrase.toByteArray(StandardCharsets.UTF_8)
        try {
            gen.generateBytes(passBytes, out)
        } finally {
            passBytes.fill(0)
        }
        return out
    }

    private fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    private fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    private fun xchacha20Poly1305Encrypt(
        key: ByteArray,
        nonce24: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        val cipher = XChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), TAG_BITS, nonce24, aad))
        val out = ByteArray(cipher.getOutputSize(plaintext.size))
        val len = cipher.processBytes(plaintext, 0, plaintext.size, out, 0)
        val finalLen = len + cipher.doFinal(out, len)
        return if (finalLen == out.size) out else out.copyOfRange(0, finalLen).also { out.fill(0) }
    }

    private fun xchacha20Poly1305Decrypt(
        key: ByteArray,
        nonce24: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray
    ): ByteArray {
        require(ciphertextAndTag.size >= 16)
        val cipher = XChaCha20Poly1305()
        cipher.init(false, AEADParameters(KeyParameter(key), TAG_BITS, nonce24, aad))
        val out = ByteArray(cipher.getOutputSize(ciphertextAndTag.size))
        val len = cipher.processBytes(ciphertextAndTag, 0, ciphertextAndTag.size, out, 0)
        val finalLen = len + cipher.doFinal(out, len)
        return if (finalLen == out.size) out else out.copyOfRange(0, finalLen).also { out.fill(0) }
    }
}
