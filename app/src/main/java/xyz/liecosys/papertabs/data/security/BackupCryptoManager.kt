// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import java.io.InputStream
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.local.knownUuid
import java.nio.ByteBuffer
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
    val lineType: String = "TEXT",
    val uuid: String? = null,
    val picture: String? = null
)

data class BackupBlob(val blob: String, val size: Long, val sha256: String, val isNewSketch: Boolean = false)

data class BackupFolderDto(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val uuid: String? = null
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
    val tellsAfterDestruct: Boolean? = null,
    val fullPictures: Boolean? = null,
    val boardPictures: Boolean? = null,
    val widgetPictures: Boolean? = null,
    val highQualityVoice: Boolean? = null,
    val voiceJumpSeconds: Int? = null,
    val voiceOnCards: Boolean? = null,
    val boardOptions: List<String>? = null
)

data class BackupPayload(
    val folders: List<BackupFolderDto> = emptyList(),
    val notes: List<BackupNoteDto> = emptyList(),
    val settings: BackupSettingsDto? = null,
    val exportedAt: Long? = null,
    val pictures: List<BackupBlob> = emptyList(),
    val version: Int = 0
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
    val placedAt: Long? = null,
    val uuid: String? = null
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

    const val LARGEST_PICTURES = 2L * 1024 * 1024 * 1024

    private val MAGIC_1 = "SNBK1".toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_2 = "SNBK2".toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_3 = "SNBK3".toByteArray(StandardCharsets.US_ASCII)
    private const val FORMAT_2: Byte = 2
    private const val SALT_LEN = 16
    private const val XCHACHA_NONCE_LEN = 24
    private const val AES_GCM_NONCE_LEN = 12
    private const val TAG_BITS = 128

    private const val EXPECTED_FORMAT = "papertabs-offline-backup"
    internal const val CURRENT_VERSION = 8
    private const val VERSION_WITHOUT_NEW_DRAWINGS = 7
    private const val VERSION_WITHOUT_VOICE = 6
    private const val VERSION_WITHOUT_DRAWINGS = 5
    private const val VERSION_WITHOUT_PICTURES = 4
    private const val LENGTH_LEN = 4
    private const val MOST_PICTURES = 100_000
    private const val HEADER_LEN_3 = 5 + 7 + 16 + 24 + 12
    private val FirstKeySettings = KeySettings(memoryKib = 65_536, rounds = 3, lanes = 1)
    private val OwnKeySettings = KeySettings(memoryKib = 65_536, rounds = 3, lanes = 1)
    private const val MOST_MEMORY_KIB = 256 * 1024
    private const val MOST_WARNING_MINUTES = 7 * 24 * 60
    private const val CLOCK_SLACK_MS = 24 * 60 * 60 * 1000L
    private const val MOST_ROUNDS = 10
    private const val MOST_LANES = 4
    private const val SETTINGS_LEN = 1 + 4 + 1 + 1

    const val MIN_PASSPHRASE_LENGTH = 12
    const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    const val MAX_BACKUP_NOTES = 20_000
    const val MAX_FOLDERS = 10_000
    val HEADER_BYTES = MAGIC_1.size

    private class KeySettings(val memoryKib: Int, val rounds: Int, val lanes: Int)

    private class Header(val keys: KeySettings, val salt: ByteArray, val nonce1: ByteArray, val nonce2: ByteArray, val outerAad: ByteArray, val innerAad: ByteArray, val size: Int)

    fun startsLikeBackup(start: ByteArray): Boolean =
        start.contentEquals(MAGIC_3) || start.contentEquals(MAGIC_2) || start.contentEquals(MAGIC_1)

    fun readHead(from: InputStream): ByteArray? {
        val magic = from.readNBytes(MAGIC_3.size)
        if (!magic.contentEquals(MAGIC_3)) {
            val whole = magic + from.readNBytes(MAX_BACKUP_BYTES + 1 - magic.size)
            return whole.takeIf { it.size <= MAX_BACKUP_BYTES }
        }
        val start = from.readNBytes(HEADER_LEN_3 - magic.size + LENGTH_LEN)
        require(start.size == HEADER_LEN_3 - magic.size + LENGTH_LEN) { "Invalid or corrupted backup file." }
        val length = ByteBuffer.wrap(start, start.size - LENGTH_LEN, LENGTH_LEN).getInt()
        if (length !in 1..MAX_BACKUP_BYTES) return null
        val body = from.readNBytes(length)
        require(body.size == length) { "Invalid or corrupted backup file." }
        return magic + start + body
    }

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
        settings: BackupSettingsDto? = null,
        blobs: List<BackupBlob> = emptyList()
    ): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }

        validateForExport(notes, folders)
        val exportFolders = normalizeFolders(
            folders.map { BackupFolderDto(it.id, it.name, it.parentId, it.sortOrder, it.createdAt, it.uuid) }
        )

        val included = blobs.mapTo(HashSet()) { it.blob }
        val jsonRoot = JSONObject().apply {
            put("format", EXPECTED_FORMAT)
            val pictures = if (blobs.isEmpty()) emptyList() else {
                notes.flatMap { item -> item.lines.mapNotNull { line -> line.picture?.let(Picture::read) } }.filter { it.blob in included }
            }
            val version = when {
                blobs.isEmpty() -> VERSION_WITHOUT_PICTURES
                blobs.any { it.isNewSketch } || pictures.any { it.isNewSketch } -> CURRENT_VERSION
                pictures.any { it.isVoice } -> VERSION_WITHOUT_NEW_DRAWINGS
                pictures.any { it.isSketch } -> VERSION_WITHOUT_VOICE
                else -> VERSION_WITHOUT_DRAWINGS
            }
            put("version", version)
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
                    item.note.uuid?.let { put("uuid", it) }
                    val linesArr = JSONArray()
                    item.sortedLines().filter { line -> line.picture?.let(Picture::read)?.blob.let { if (line.lineType == NoteLineEntity.TYPE_PICTURE) it in included else true } }.forEach { line ->
                        linesArr.put(
                            JSONObject().apply {
                                put("text", line.text)
                                put("isChecklist", line.isChecklist)
                                put("isChecked", line.isChecked)
                                put("lineType", line.lineType)
                                line.uuid?.let { put("uuid", it) }
                                line.picture?.let { put("picture", it) }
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
                        folder.uuid?.let { put("uuid", it) }
                    }
                )
            }
            if (blobs.isNotEmpty()) {
                put("pictures", JSONArray().apply {
                    blobs.forEach { put(JSONObject().put("blob", it.blob).put("size", it.size).put("sha256", it.sha256)) }
                })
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
                        settings.fullPictures?.let { put("fullPictures", it) }
                        settings.boardPictures?.let { put("boardPictures", it) }
                        settings.widgetPictures?.let { put("widgetPictures", it) }
                        settings.highQualityVoice?.let { put("highQualityVoice", it) }
                        settings.voiceJumpSeconds?.let { put("voiceJumpSeconds", it) }
                        settings.voiceOnCards?.let { put("voiceOnCards", it) }
                        settings.boardOptions?.let { put("boardOptions", it.joinToString(",")) }
                    }
                )
            }
        }
        val plaintext = jsonRoot.toString().toByteArray(StandardCharsets.UTF_8)

        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val nonce1 = ByteArray(XCHACHA_NONCE_LEN).also { rng.nextBytes(it) }
        val nonce2 = ByteArray(AES_GCM_NONCE_LEN).also { rng.nextBytes(it) }

        val header = (if (blobs.isEmpty()) MAGIC_2 else MAGIC_3) + ByteBuffer.allocate(SETTINGS_LEN)
            .put(FORMAT_2).putInt(OwnKeySettings.memoryKib).put(OwnKeySettings.rounds.toByte()).put(OwnKeySettings.lanes.toByte())
            .array() + salt + nonce1 + nonce2
        val derived = deriveKeys(normalized, salt, OwnKeySettings)
        val xchachaKey = derived.copyOfRange(0, 32)
        val aesKey = derived.copyOfRange(32, 64)
        derived.fill(0)

        var layer1: ByteArray? = null
        return try {
            layer1 = xchacha20Poly1305Encrypt(xchachaKey, nonce1, plaintext, header)
            val layer2 = aesGcmEncrypt(aesKey, nonce2, layer1, header)

            val blob = if (blobs.isEmpty()) header + layer2 else header + ByteBuffer.allocate(LENGTH_LEN).putInt(layer2.size).array() + layer2
            check(blob.size <= MAX_BACKUP_BYTES) {
                "This backup would be too large (max ${MAX_BACKUP_BYTES / (1024 * 1024)} MB)."
            }
            val stored = blob.copyOfRange(blob.size - layer2.size, blob.size)
            val opened = aesGcmDecrypt(aesKey, nonce2, stored, header)
            val readBack = xchacha20Poly1305Decrypt(xchachaKey, nonce1, opened, header)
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

    internal fun lock(head: ByteArray, plain: ByteArray, passphrase: String): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.isNotEmpty())
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val nonce1 = ByteArray(XCHACHA_NONCE_LEN).also { rng.nextBytes(it) }
        val nonce2 = ByteArray(AES_GCM_NONCE_LEN).also { rng.nextBytes(it) }
        val whole = head + ByteBuffer.allocate(SETTINGS_LEN)
            .put(FORMAT_2).putInt(OwnKeySettings.memoryKib).put(OwnKeySettings.rounds.toByte()).put(OwnKeySettings.lanes.toByte())
            .array() + salt + nonce1 + nonce2
        val derived = deriveKeys(normalized, salt, OwnKeySettings)
        val first = derived.copyOfRange(0, 32)
        val second = derived.copyOfRange(32, 64)
        derived.fill(0)
        try {
            return whole + aesGcmEncrypt(second, nonce2, xchacha20Poly1305Encrypt(first, nonce1, plain, whole), whole)
        } finally {
            first.fill(0)
            second.fill(0)
        }
    }

    internal fun unlock(file: ByteArray, headSize: Int, passphrase: String): ByteArray {
        val size = headSize + SETTINGS_LEN + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN
        require(file.size > size + 32) { "Invalid or corrupted file." }
        val keys = readKeySettings(ByteBuffer.wrap(file, headSize, SETTINGS_LEN))
        val whole = file.copyOf(size)
        val salt = whole.copyOfRange(headSize + SETTINGS_LEN, headSize + SETTINGS_LEN + SALT_LEN)
        val nonce1 = whole.copyOfRange(headSize + SETTINGS_LEN + SALT_LEN, size - AES_GCM_NONCE_LEN)
        val nonce2 = whole.copyOfRange(size - AES_GCM_NONCE_LEN, size)
        val derived = deriveKeys(normalizePassphrase(passphrase), salt, keys)
        val first = derived.copyOfRange(0, 32)
        val second = derived.copyOfRange(32, 64)
        derived.fill(0)
        try {
            return xchacha20Poly1305Decrypt(first, nonce1, aesGcmDecrypt(second, nonce2, file.copyOfRange(size, file.size), whole), whole)
        } catch (e: java.security.GeneralSecurityException) {
            throw WrongPassphraseException(e)
        } catch (e: org.bouncycastle.crypto.InvalidCipherTextException) {
            throw WrongPassphraseException(e)
        } finally {
            first.fill(0)
            second.fill(0)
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
        val header = readHeader(blob)
        require(blob.size > header.size + 32) { "Invalid or corrupted backup file." }
        val normalized = normalizePassphrase(passphrase)
        val nonce1 = header.nonce1
        val nonce2 = header.nonce2
        val isLong = blob.copyOf(MAGIC_3.size).contentEquals(MAGIC_3)
        val layer2 = blob.copyOfRange(header.size + if (isLong) LENGTH_LEN else 0, blob.size)

        val derived = deriveKeys(normalized, header.salt, header.keys)
        val xchachaKey = derived.copyOfRange(0, 32)
        val aesKey = derived.copyOfRange(32, 64)
        derived.fill(0)

        var layer1: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            layer1 = aesGcmDecrypt(aesKey, nonce2, layer2, header.outerAad)
            plaintext = xchacha20Poly1305Decrypt(xchachaKey, nonce1, layer1, header.innerAad)
            val json = JSONObject(String(plaintext, StandardCharsets.UTF_8))

            val format = json.optString("format", "")
            if (format.isNotEmpty() && format != EXPECTED_FORMAT) {
                throw IllegalArgumentException("Unrecognized backup payload format.")
            }
            val version = json.optInt("version", 1)
            val now = System.currentTimeMillis()
            val newest = now + CLOCK_SLACK_MS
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
                    val picture = lObj.optString("picture", "").takeIf { it.isNotEmpty() && Picture.read(it) != null }
                    if (picture == null && rawType == NoteLineEntity.TYPE_PICTURE) continue
                    val safeType = when {
                        picture != null -> NoteLineEntity.TYPE_PICTURE
                        rawType in VALID_LINE_TYPES -> rawType
                        else -> NoteLineEntity.TYPE_TEXT
                    }
                    lines.add(
                        BackupLineDto(
                            text = if (picture != null) "" else lObj.optString("text", "").let(::cleanText).cutTo(TextLimits.LINE),
                            isChecklist = isChk || safeType == NoteLineEntity.TYPE_CHECKBOX,
                            isChecked = lObj.optBoolean("isChecked", false),
                            lineType = safeType,
                            uuid = knownUuid(lObj.optString("uuid", "")),
                            picture = picture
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
                        destructNotifyMinutes = if (obj.has("destructNotifyMinutes") && !obj.isNull("destructNotifyMinutes")) obj.optInt("destructNotifyMinutes").coerceIn(0, MOST_WARNING_MINUTES) else null,
                        folderId = if (obj.has("folderId") && !obj.isNull("folderId")) obj.optLong("folderId") else null,
                        createdAt = obj.optLong("createdAt", now).coerceIn(0L, newest),
                        updatedAt = obj.optLong("updatedAt", now).coerceIn(0L, newest),
                        lines = lines,
                        placedAt = if (obj.has("placedAt") && !obj.isNull("placedAt")) obj.optLong("placedAt") else null,
                        uuid = knownUuid(obj.optString("uuid", ""))
                    )
                )
            }
            val foldersArr = json.optJSONArray("folders") ?: JSONArray()
            val folders = ArrayList<BackupFolderDto>(foldersArr.length())
            for (i in 0 until foldersArr.length().coerceAtMost(MAX_FOLDERS)) {
                val fObj = foldersArr.getJSONObject(i)
                folders.add(
                    BackupFolderDto(
                        id = if (fObj.has("id") && !fObj.isNull("id")) fObj.optLong("id", -1L - i) else -1L - i,
                        name = cleanLine(fObj.optString("name", ""), TextLimits.FOLDER),
                        parentId = if (fObj.has("parentId") && !fObj.isNull("parentId")) fObj.optLong("parentId") else null,
                        sortOrder = fObj.optInt("sortOrder", i),
                        createdAt = fObj.optLong("createdAt", now).coerceIn(0L, newest),
                        uuid = knownUuid(fObj.optString("uuid", ""))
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
                    tellsAfterDestruct = if (s.has("tellsAfterDestruct")) s.optBoolean("tellsAfterDestruct") else null,
                    fullPictures = if (s.has("fullPictures")) s.optBoolean("fullPictures") else null,
                    boardPictures = if (s.has("boardPictures")) s.optBoolean("boardPictures") else null,
                    widgetPictures = if (s.has("widgetPictures")) s.optBoolean("widgetPictures") else null,
                    highQualityVoice = if (s.has("highQualityVoice")) s.optBoolean("highQualityVoice") else null,
                    voiceJumpSeconds = if (s.has("voiceJumpSeconds")) s.optInt("voiceJumpSeconds") else null,
                    voiceOnCards = if (s.has("voiceOnCards")) s.optBoolean("voiceOnCards") else null,
                    boardOptions = if (s.has("boardOptions")) s.optString("boardOptions").split(",") else null
                )
            }
            val pictureArr = json.optJSONArray("pictures") ?: JSONArray()
            require(pictureArr.length() <= MOST_PICTURES) { "Invalid or corrupted backup file." }
            val pictures = (0 until pictureArr.length()).map { i ->
                val p = pictureArr.getJSONObject(i)
                BackupBlob(p.getString("blob"), p.getLong("size"), p.getString("sha256"))
            }
            require(pictures.all { Picture.isBlobName(it.blob) && it.size in 1..LARGEST_PICTURES } && pictures.sumOf { it.size } <= LARGEST_PICTURES) {
                "Invalid or corrupted backup file."
            }
            BackupPayload(
                version = version,
                pictures = pictures,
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

    private fun readHeader(blob: ByteArray): Header {
        val magic = blob.copyOf(MAGIC_1.size)
        val isNew = magic.contentEquals(MAGIC_2) || magic.contentEquals(MAGIC_3)
        require(isNew || magic.contentEquals(MAGIC_1)) { "Unrecognized backup format." }
        val saltAt = magic.size + if (isNew) SETTINGS_LEN else 0
        val size = saltAt + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN
        require(blob.size > size) { "Invalid or corrupted backup file." }
        val keys = if (isNew) readKeySettings(ByteBuffer.wrap(blob, magic.size, SETTINGS_LEN)) else FirstKeySettings
        val nonce1At = saltAt + SALT_LEN
        val nonce2At = nonce1At + XCHACHA_NONCE_LEN
        val whole = blob.copyOf(size)
        return Header(
            keys = keys,
            salt = blob.copyOfRange(saltAt, nonce1At),
            nonce1 = blob.copyOfRange(nonce1At, nonce2At),
            nonce2 = blob.copyOfRange(nonce2At, size),
            outerAad = if (isNew) whole else blob.copyOf(nonce2At),
            innerAad = if (isNew) whole else magic,
            size = size
        )
    }

    private fun readKeySettings(from: ByteBuffer): KeySettings {
        val format = from.get()
        if (format > FORMAT_2) throw NewerBackupException(format.toInt())
        val memory = from.getInt()
        val rounds = from.get().toInt() and 0xFF
        val lanes = from.get().toInt() and 0xFF
        require(format == FORMAT_2 && lanes in 1..MOST_LANES && rounds in 1..MOST_ROUNDS && memory in 8 * lanes..MOST_MEMORY_KIB) {
            "Invalid or corrupted backup file."
        }
        return KeySettings(memory, rounds, lanes)
    }

    private fun deriveKeys(normalizedPassphrase: String, salt: ByteArray, keys: KeySettings): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(keys.memoryKib)
            .withIterations(keys.rounds)
            .withParallelism(keys.lanes)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(64)
        val passBytes = normalizedPassphrase.toByteArray(StandardCharsets.UTF_8)
        try {
            gen.generateBytes(passBytes, out)
        } catch (e: OutOfMemoryError) {
            throw IllegalArgumentException("This phone has too little memory for this backup.", e)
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
