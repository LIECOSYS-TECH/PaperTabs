// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.TextLimits
import java.time.LocalDateTime
import xyz.liecosys.papertabs.reminder.RepeatRule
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
    val isListView: Boolean? = null,
    val boardSort: String? = null,
    val hapticsEnabled: Boolean? = null,
    val tellsAfterDestruct: Boolean? = null
)

data class BackupPayload(
    val folders: List<BackupFolderDto> = emptyList(),
    val notes: List<BackupNoteDto> = emptyList(),
    val settings: BackupSettingsDto? = null,
    val exportedAt: Long? = null
)

data class BackupNoteDto(
    val title: String,
    val colorHex: String,
    val isPinned: Boolean,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val reminderLocalTime: String? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lines: List<BackupLineDto>,
    val placedAt: Long? = null
)

class TooLongForBackup(
    val noteId: Long? = null,
    val folderId: Long? = null,
    val name: String,
    val isLocked: Boolean = false
) : Exception()

class WrongPassphraseException(cause: Throwable) : IllegalArgumentException("The backup did not open", cause)

class NewerBackupException(version: Int) : IllegalArgumentException("Backup version $version")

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
    const val MAX_FOLDERS = 10_000
    val HEADER_BYTES = MAGIC.size

    fun startsLikeBackup(start: ByteArray): Boolean = start.contentEquals(MAGIC)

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
        folders.firstOrNull { it.name.length > TextLimits.FOLDER }?.let { throw TooLongForBackup(folderId = it.id, name = it.name) }
        notes.firstOrNull { item ->
            item.note.title.length > TextLimits.TITLE ||
                item.lines.size > TextLimits.LINES ||
                item.lines.any { it.text.length > TextLimits.LINE }
        }?.let { throw TooLongForBackup(noteId = it.note.id, name = it.note.title, isLocked = it.note.isLocked) }
    }

    private val VALID_LINE_TYPES = setOf(
        NoteLineEntity.TYPE_TEXT,
        NoteLineEntity.TYPE_CHECKBOX,
        NoteLineEntity.TYPE_BULLET,
        NoteLineEntity.TYPE_NUMBER
    )

    fun normalizePassphrase(passphrase: String): String =
        Normalizer.normalize(passphrase, Normalizer.Form.NFKC)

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
                    item.note.reminderLocalTime?.let { put("reminderLocalTime", it) }
                    item.note.destructAt?.let { put("destructAt", it) }
                    item.note.destructNotifyMinutes?.let { put("destructNotifyMinutes", it) }
                    put("createdAt", item.note.createdAt)
                    put("updatedAt", item.note.updatedAt)
                    item.note.placedAt?.let { put("placedAt", it) }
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
                        settings.boardSort?.let { put("boardSort", it) }
                        settings.hapticsEnabled?.let { put("hapticsEnabled", it) }
                        settings.tellsAfterDestruct?.let { put("tellsAfterDestruct", it) }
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
            val blob = out.toByteArray()
            check(blob.size <= MAX_BACKUP_BYTES) {
                "This backup would be too large (max ${MAX_BACKUP_BYTES / (1024 * 1024)} MB)."
            }
            val stored = blob.copyOfRange(blob.size - layer2.size, blob.size)
            val opened = aesGcmDecrypt(aesKey, nonce2, stored, MAGIC + salt + nonce1)
            val readBack = xchacha20Poly1305Decrypt(xchachaKey, nonce1, opened, MAGIC)
            val isSame = readBack.contentEquals(plaintext)
            opened.fill(0)
            readBack.fill(0)
            check(isSame) { "The backup could not be verified." }
            blob
        } finally {
            plaintext.fill(0)
            layer1?.fill(0)
            xchachaKey.fill(0)
            aesKey.fill(0)
        }
    }

    fun decryptBackup(blob: ByteArray, passphrase: String): List<BackupNoteDto> =
        decryptBackupWithFolders(blob, passphrase).notes

    fun decryptTypedPassphrase(blob: ByteArray, passphrase: String): BackupPayload =
        runCatching { decryptBackupWithFolders(blob, passphrase) }.getOrElse { problem ->
            val trimmed = passphrase.trim()
            if (trimmed == passphrase) throw problem
            runCatching { decryptBackupWithFolders(blob, trimmed) }.getOrElse { throw problem }
        }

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
                throw NewerBackupException(version)
            }

            val arr = json.getJSONArray("notes")
            if (arr.length() > MAX_BACKUP_NOTES) {
                throw IllegalArgumentException("Backup exceeds maximum supported note count ($MAX_BACKUP_NOTES).")
            }

            val validColors = PaperPalette.PastelSwatches.map { it.storedKey.uppercase() }.toSet()
            val result = ArrayList<BackupNoteDto>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawColor = obj.optString("colorHex", PaperPalette.DefaultColorHex)
                val safeColor = if (rawColor.uppercase() in validColors) rawColor else PaperPalette.DefaultColorHex

                val linesArr = obj.optJSONArray("lines") ?: JSONArray()
                val lineCount = linesArr.length().coerceAtMost(TextLimits.LINES)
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
                            text = lObj.optString("text", "").let(::cleanText).cutTo(TextLimits.LINE),
                            isChecklist = isChk || safeType == NoteLineEntity.TYPE_CHECKBOX,
                            isChecked = lObj.optBoolean("isChecked", false),
                            lineType = safeType
                        )
                    )
                }
                result.add(
                    BackupNoteDto(
                        title = cleanLine(obj.optString("title", ""), TextLimits.TITLE),
                        colorHex = safeColor,
                        isPinned = obj.optBoolean("isPinned", false),
                        isLocked = obj.optBoolean("isLocked", false),
                        reminderAt = if (obj.has("reminderAt") && !obj.isNull("reminderAt")) obj.optLong("reminderAt") else null,
                        reminderRepeat = obj.optString("reminderRepeat", "").let(RepeatRule::known),
                        reminderLocalTime = obj.optString("reminderLocalTime", "")
                            .takeIf { runCatching { LocalDateTime.parse(it) }.isSuccess },
                        destructAt = if (obj.has("destructAt") && !obj.isNull("destructAt")) obj.optLong("destructAt") else null,
                        destructNotifyMinutes = if (obj.has("destructNotifyMinutes") && !obj.isNull("destructNotifyMinutes")) obj.optInt("destructNotifyMinutes") else null,
                        folderId = if (obj.has("folderId") && !obj.isNull("folderId")) obj.optLong("folderId") else null,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        lines = lines,
                        placedAt = if (obj.has("placedAt") && !obj.isNull("placedAt")) obj.optLong("placedAt") else null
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
                        name = cleanLine(fObj.optString("name", ""), TextLimits.FOLDER),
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
                    isListView = if (s.has("isListView")) s.optBoolean("isListView") else null,
                    boardSort = if (s.has("boardSort")) s.optString("boardSort") else null,
                    hapticsEnabled = if (s.has("hapticsEnabled")) s.optBoolean("hapticsEnabled") else null,
                    tellsAfterDestruct = if (s.has("tellsAfterDestruct")) s.optBoolean("tellsAfterDestruct") else null
                )
            }
            BackupPayload(
                folders = normalizeFolders(folders),
                notes = result,
                settings = parsedSettings,
                exportedAt = json.optLong("exportedAt", 0L).takeIf { it > 0L }
            )
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw WrongPassphraseException(e)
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
