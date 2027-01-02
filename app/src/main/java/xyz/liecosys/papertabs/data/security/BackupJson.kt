// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.local.knownUuid
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal object BackupJson {
    private const val EXPECTED_FORMAT = "papertabs-offline-backup"
    internal const val CURRENT_VERSION = 8
    private const val VERSION_WITHOUT_NEW_DRAWINGS = 7
    private const val VERSION_WITHOUT_VOICE = 6
    private const val VERSION_WITHOUT_DRAWINGS = 5
    private const val VERSION_WITHOUT_PICTURES = 4
    private const val MOST_PICTURES = 100_000
    private const val MOST_WARNING_MINUTES = 7 * 24 * 60
    private const val CLOCK_SLACK_MS = 24 * 60 * 60 * 1000L
    private const val DAMAGED = "Invalid or corrupted backup file."
    private val VALID_LINE_TYPES = setOf(
        NoteLineEntity.TYPE_TEXT,
        NoteLineEntity.TYPE_CHECKBOX,
        NoteLineEntity.TYPE_BULLET,
        NoteLineEntity.TYPE_NUMBER,
        NoteLineEntity.TYPE_HEADING
    )

    fun write(notes: List<NoteWithLines>, folders: List<FolderEntity>, settings: BackupSettings?, blobs: List<BackupBlob>): ByteArray {
        val included = blobs.mapTo(HashSet()) { it.blob }
        val root = JSONObject()
            .put("format", EXPECTED_FORMAT)
            .put("version", versionFor(notes, blobs, included))
            .put("exportedAt", System.currentTimeMillis())
        if (blobs.isNotEmpty()) {
            root.put("pictures", array(blobs) { JSONObject().put("blob", it.blob).put("size", it.size).put("sha256", it.sha256) })
        }
        val sorted = normalizeFolders(folders.map { BackupFolder(it.id, it.name, it.parentId, it.sortOrder, it.createdAt, it.uuid) })
        root.put("folders", array(sorted, ::folderJson))
        root.put("notes", array(notes) { noteJson(it, included) })
        if (settings != null) root.put("settings", settingsJson(settings))
        return root.toString().toByteArray(StandardCharsets.UTF_8)
    }

    fun read(plaintext: ByteArray): BackupPayload {
        val json = JSONObject(String(plaintext, StandardCharsets.UTF_8))
        val format = json.optString("format", "")
        require(format.isEmpty() || format == EXPECTED_FORMAT) { "Unrecognized backup payload format." }
        val version = json.optInt("version", 1)
        if (version < 1 || version > CURRENT_VERSION) throw NewerBackupException(version)
        val now = System.currentTimeMillis()
        val notes = json.getJSONArray("notes")
        require(notes.length() <= BackupCipher.MAX_BACKUP_NOTES) {
            "Backup exceeds maximum supported note count (${BackupCipher.MAX_BACKUP_NOTES})."
        }
        val folders = json.optJSONArray("folders") ?: JSONArray()
        return BackupPayload(
            version = version,
            pictures = picturesOf(json.optJSONArray("pictures") ?: JSONArray()),
            folders = normalizeFolders(
                (0 until folders.length().coerceAtMost(BackupCipher.MAX_FOLDERS)).map { folderOf(folders.getJSONObject(it), it, now) }
            ),
            notes = (0 until notes.length()).map { noteOf(notes.getJSONObject(it), now) },
            settings = json.optJSONObject("settings")?.let(::settingsOf),
            exportedAt = json.optLong("exportedAt", 0L).takeIf { it > 0L }
        )
    }

    fun normalizeFolders(folders: List<BackupFolder>): List<BackupFolder> {
        val unique = LinkedHashMap<Long, BackupFolder>()
        for (f in folders) unique.putIfAbsent(f.id, f)

        fun topLevelParentOf(folder: BackupFolder): Long? {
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

    private fun <T> array(items: List<T>, write: (T) -> JSONObject) = JSONArray().also { array -> items.forEach { array.put(write(it)) } }

    private fun JSONObject.putKnown(vararg values: Pair<String, Any?>) = apply {
        values.forEach { (name, value) -> if (value != null) put(name, value) }
    }

    private fun versionFor(notes: List<NoteWithLines>, blobs: List<BackupBlob>, included: Set<String>): Int {
        if (blobs.isEmpty()) return VERSION_WITHOUT_PICTURES
        val pictures = notes.flatMap { item ->
            item.lines.mapNotNull { line -> line.picture?.let(Picture::read) }
        }.filter { it.blob in included }
        return when {
            blobs.any { it.isNewSketch } || pictures.any { it.isNewSketch } -> CURRENT_VERSION
            pictures.any { it.isVoice } -> VERSION_WITHOUT_NEW_DRAWINGS
            pictures.any { it.isSketch } -> VERSION_WITHOUT_VOICE
            else -> VERSION_WITHOUT_DRAWINGS
        }
    }

    private fun noteJson(item: NoteWithLines, included: Set<String>): JSONObject {
        val note = item.note
        val lines = item.sortedLines().filter {
            it.lineType != NoteLineEntity.TYPE_PICTURE || it.picture?.let(Picture::read)?.blob in included
        }
        return JSONObject().putKnown(
            "title" to note.title,
            "colorHex" to note.colorHex,
            "isPinned" to note.isPinned,
            "isLocked" to note.isLocked,
            "folderId" to note.folderId,
            "reminderAt" to note.reminderAt,
            "reminderRepeat" to note.reminderRepeat,
            "reminderLocalTime" to note.reminderLocalTime,
            "destructAt" to note.destructAt,
            "destructNotifyMinutes" to note.destructNotifyMinutes,
            "createdAt" to note.createdAt,
            "updatedAt" to note.updatedAt,
            "placedAt" to note.placedAt,
            "uuid" to note.uuid,
            "lines" to array(lines, ::lineJson)
        )
    }

    private fun lineJson(line: NoteLineEntity) = JSONObject().putKnown(
        "text" to line.text,
        "isChecklist" to line.isChecklist,
        "isChecked" to line.isChecked,
        "lineType" to line.lineType,
        "uuid" to line.uuid,
        "picture" to line.picture,
        "isIndented" to line.isIndented.takeIf { it }
    )

    private fun folderJson(folder: BackupFolder) = JSONObject().putKnown(
        "id" to folder.id,
        "name" to folder.name,
        "parentId" to folder.parentId,
        "sortOrder" to folder.sortOrder,
        "createdAt" to folder.createdAt,
        "uuid" to folder.uuid
    )

    private fun settingsJson(settings: BackupSettings) = JSONObject().putKnown(
        "fontStyle" to settings.fontStyle,
        "themeMode" to settings.themeMode,
        "appLockEnabled" to settings.appLockEnabled,
        "autoSortChecked" to settings.autoSortChecked,
        "ticksOnBoard" to settings.ticksOnBoard,
        "appIconColor" to settings.appIconColor,
        "flagSecureEnabled" to settings.flagSecureEnabled,
        "hideLockedTitles" to settings.hideLockedTitles,
        "defaultNoteColor" to settings.defaultNoteColor,
        "trashRetentionDays" to settings.trashRetentionDays,
        "isListView" to settings.isListView,
        "boardSort" to settings.boardSort,
        "hapticsEnabled" to settings.hapticsEnabled,
        "tellsAfterDestruct" to settings.tellsAfterDestruct,
        "fullPictures" to settings.fullPictures,
        "boardPictures" to settings.boardPictures,
        "widgetPictures" to settings.widgetPictures,
        "highQualityVoice" to settings.highQualityVoice,
        "voiceJumpSeconds" to settings.voiceJumpSeconds,
        "voiceOnCards" to settings.voiceOnCards,
        "boardOptions" to settings.boardOptions?.joinToString(",")
    )

    private fun JSONObject.isGiven(name: String) = has(name) && !isNull(name)

    private fun JSONObject.long(name: String) = if (isGiven(name)) optLong(name) else null

    private fun JSONObject.text(name: String) = if (has(name)) optString(name) else null

    private fun JSONObject.flag(name: String) = if (has(name)) optBoolean(name) else null

    private fun JSONObject.number(name: String) = if (has(name)) optInt(name) else null

    private fun JSONObject.moment(name: String, now: Long) = optLong(name, now).coerceIn(0L, now + CLOCK_SLACK_MS)

    private fun noteOf(json: JSONObject, now: Long): BackupNote {
        val color = json.optString("colorHex", PaperPalette.DefaultColorHex)
        val lines = json.optJSONArray("lines") ?: JSONArray()
        return BackupNote(
            title = cleanLine(json.optString("title", ""), TextLimits.TITLE),
            colorHex = if (PaperPalette.PastelSwatches.any { it.storedKey.equals(color, ignoreCase = true) }) color
            else PaperPalette.DefaultColorHex,
            isPinned = json.optBoolean("isPinned", false),
            isLocked = json.optBoolean("isLocked", false),
            reminderAt = json.long("reminderAt"),
            reminderRepeat = json.optString("reminderRepeat", "").let(RepeatRule::known),
            reminderLocalTime = json.optString("reminderLocalTime", "").takeIf { runCatching { LocalDateTime.parse(it) }.isSuccess },
            destructAt = json.long("destructAt"),
            destructNotifyMinutes = if (json.isGiven("destructNotifyMinutes")) json.optInt("destructNotifyMinutes")
                .coerceIn(0, MOST_WARNING_MINUTES) else null,
            folderId = json.long("folderId"),
            createdAt = json.moment("createdAt", now),
            updatedAt = json.moment("updatedAt", now),
            lines = (0 until lines.length().coerceAtMost(TextLimits.LINES)).mapNotNull { lineOf(lines.getJSONObject(it)) },
            placedAt = json.long("placedAt"),
            uuid = knownUuid(json.optString("uuid", ""))
        )
    }

    private fun lineOf(json: JSONObject): BackupLine? {
        val isBox = json.optBoolean("isChecklist", false)
        val written = json.optString("lineType", "").ifBlank { if (isBox) NoteLineEntity.TYPE_CHECKBOX else NoteLineEntity.TYPE_TEXT }
        val picture = json.optString("picture", "").takeIf { it.isNotEmpty() && Picture.read(it) != null }
        if (picture == null && written == NoteLineEntity.TYPE_PICTURE) return null
        val type = when {
            picture != null -> NoteLineEntity.TYPE_PICTURE
            written in VALID_LINE_TYPES -> written
            else -> NoteLineEntity.TYPE_TEXT
        }
        return BackupLine(
            text = if (picture != null) "" else json.optString("text", "").let(::cleanText).cutTo(TextLimits.LINE),
            isChecklist = isBox || type == NoteLineEntity.TYPE_CHECKBOX,
            isChecked = json.optBoolean("isChecked", false),
            lineType = type,
            uuid = knownUuid(json.optString("uuid", "")),
            picture = picture,
            isIndented = NoteLineEntity.isList(type) && json.optBoolean("isIndented", false)
        )
    }

    private fun folderOf(json: JSONObject, index: Int, now: Long) = BackupFolder(
        id = if (json.isGiven("id")) json.optLong("id", -1L - index) else -1L - index,
        name = cleanLine(json.optString("name", ""), TextLimits.FOLDER),
        parentId = json.long("parentId"),
        sortOrder = json.optInt("sortOrder", index),
        createdAt = json.moment("createdAt", now),
        uuid = knownUuid(json.optString("uuid", ""))
    )

    private fun settingsOf(json: JSONObject) = BackupSettings(
        fontStyle = json.text("fontStyle"),
        themeMode = json.text("themeMode"),
        appLockEnabled = json.flag("appLockEnabled"),
        autoSortChecked = json.flag("autoSortChecked"),
        ticksOnBoard = json.flag("ticksOnBoard"),
        appIconColor = json.text("appIconColor"),
        flagSecureEnabled = json.flag("flagSecureEnabled"),
        hideLockedTitles = json.flag("hideLockedTitles"),
        defaultNoteColor = json.text("defaultNoteColor"),
        trashRetentionDays = json.number("trashRetentionDays"),
        isListView = json.flag("isListView"),
        boardSort = json.text("boardSort"),
        hapticsEnabled = json.flag("hapticsEnabled"),
        tellsAfterDestruct = json.flag("tellsAfterDestruct"),
        fullPictures = json.flag("fullPictures"),
        boardPictures = json.flag("boardPictures"),
        widgetPictures = json.flag("widgetPictures"),
        highQualityVoice = json.flag("highQualityVoice"),
        voiceJumpSeconds = json.number("voiceJumpSeconds"),
        voiceOnCards = json.flag("voiceOnCards"),
        boardOptions = json.text("boardOptions")?.split(",")
    )

    private fun picturesOf(json: JSONArray): List<BackupBlob> {
        require(json.length() <= MOST_PICTURES) { DAMAGED }
        val pictures = (0 until json.length()).map { json.getJSONObject(it) }.map {
            BackupBlob(it.getString("blob"), it.getLong("size"), it.getString("sha256"))
        }
        val areSound = pictures.all {
            Picture.isBlobName(it.blob) && it.size in 1..BackupCipher.LARGEST_PICTURES
        } && pictures.sumOf { it.size } <= BackupCipher.LARGEST_PICTURES
        require(areSound) { DAMAGED }
        return pictures
    }
}
