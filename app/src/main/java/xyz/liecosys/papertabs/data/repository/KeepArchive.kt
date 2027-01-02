// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.json.JSONException
import org.json.JSONObject
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.data.LongText
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity

internal class KeepNote(
    val title: String,
    val lines: List<QuickCaptureLineInput>,
    val label: String?,
    val color: String,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val files: List<KeepFile>
)

internal class KeepFile(val name: String, val isPicture: Boolean)

internal class KeepNotes(val notes: List<KeepNote>, val unreadable: Int)

internal class NotFromKeep : IOException("There are no Keep notes in this file.")

internal object KeepArchive {
    private const val MOST_NOTES = 20_000
    private const val LARGEST_NOTE = 4 * 1024 * 1024
    private const val LARGEST_TEXT = 128L * 1024 * 1024
    private const val LARGEST_MEDIA = 64 * 1024 * 1024
    private val NOT_MEDIA = listOf(".json", ".html", ".txt", ".csv")

    fun notes(input: InputStream): KeepNotes {
        val notes = ArrayList<KeepNote>()
        var unreadable = 0
        var found = 0
        var total = 0L
        forEachFile(input) { name, file ->
            if (!name.endsWith(".json", ignoreCase = true)) return@forEachFile
            val bytes = file.readNBytes(LARGEST_NOTE + 1)
            total += bytes.size
            if (total > LARGEST_TEXT || found >= MOST_NOTES) throw IOException("There is too much in this file.")
            val json = if (bytes.size > LARGEST_NOTE) null else parsed(bytes)
            if (json != null && !isNote(json)) return@forEachFile
            found++
            if (json == null) unreadable++ else if (!json.optBoolean("isTrashed")) notes += noteOf(json)
        }
        if (notes.isEmpty() && found == unreadable) throw NotFromKeep()
        return KeepNotes(notes.sortedByDescending { it.updatedAt }, unreadable)
    }

    fun media(input: InputStream, wanted: Set<String>, onFile: (String, ByteArray) -> Unit) = forEachFile(input) { name, file ->
        val short = nameOf(name)
        if (short !in wanted || NOT_MEDIA.any { name.endsWith(it, ignoreCase = true) }) return@forEachFile
        val bytes = file.readNBytes(LARGEST_MEDIA + 1)
        if (bytes.size <= LARGEST_MEDIA) onFile(short, bytes)
    }

    private fun nameOf(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    private fun forEachFile(input: InputStream, onFile: (String, InputStream) -> Unit) = ZipInputStream(input.buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (!entry.isDirectory) onFile(entry.name, zip)
        }
    }

    private fun parsed(bytes: ByteArray): JSONObject? = try {
        JSONObject(String(bytes, Charsets.UTF_8))
    } catch (problem: JSONException) {
        null
    }

    private fun isNote(json: JSONObject) =
        json.has("isTrashed") && (json.has("textContent") || json.has("listContent") || json.has("title") || json.has("attachments"))

    private fun noteOf(json: JSONObject): KeepNote {
        val text = LongText.split(cleanText(json.optString("textContent"))).filter { it.isNotBlank() }
            .map { QuickCaptureLineInput(it, NoteLineEntity.TYPE_TEXT) }
        val boxes = json.objects("listContent").flatMap { item ->
            val isTicked = item.optBoolean("isChecked")
            LongText.split(cleanText(item.optString("text"))).map { QuickCaptureLineInput(it, NoteLineEntity.TYPE_CHECKBOX, isTicked) }
        }
        val edited = json.optLong("userEditedTimestampUsec") / 1000L
        val created = json.optLong("createdTimestampUsec").let { if (it > 0L) it / 1000L else edited }
        return KeepNote(
            title = cleanLine(json.optString("title"), TextLimits.TITLE).trim(),
            lines = (text + boxes).take(TextLimits.LINES),
            label = json.objects("labels").firstNotNullOfOrNull { label -> cleanLine(label.optString("name"), TextLimits.FOLDER).trim().ifBlank { null } },
            color = json.optString("color"),
            isPinned = json.optBoolean("isPinned"),
            isArchived = json.optBoolean("isArchived"),
            createdAt = created,
            updatedAt = edited,
            files = json.objects("attachments").mapNotNull { file ->
                val name = nameOf(file.optString("filePath"))
                val type = file.optString("mimetype")
                val isPicture = type.startsWith("image/")
                KeepFile(name, isPicture).takeIf { name.isNotBlank() && (isPicture || type.startsWith("audio/")) }
            }
        )
    }

    private fun JSONObject.objects(name: String): List<JSONObject> =
        optJSONArray(name)?.let { list -> (0 until list.length()).mapNotNull(list::optJSONObject) }.orEmpty()
}
