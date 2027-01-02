// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import xyz.liecosys.papertabs.data.security.DecryptResult
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

private const val VERSION = "1"
private const val STEP = 256
private const val FIELD = '\u001F'
private const val PART = '\u001E'
private const val NOTHING = "-"
private const val TYPES = "TCBNPH"
private val TypeNames = listOf(
    NoteLineEntity.TYPE_TEXT,
    NoteLineEntity.TYPE_CHECKBOX,
    NoteLineEntity.TYPE_BULLET,
    NoteLineEntity.TYPE_NUMBER,
    NoteLineEntity.TYPE_PICTURE,
    NoteLineEntity.TYPE_HEADING
)

internal data class LineDetail(
    val id: Long,
    val type: String,
    val isChecklist: Boolean,
    val isChecked: Boolean,
    val isIndented: Boolean = false
)

internal data class NoteDetails(val note: NoteEntity, val lines: List<LineDetail>, val isDamaged: Boolean = false)

internal fun NoteLineEntity.detail(id: Long = this.id) = LineDetail(id, lineType, isChecklist, isChecked, isIndented)

internal object DetailCodec {
    val types: List<String> get() = TypeNames

    private fun pad(text: String): String {
        val size = text.toByteArray().size + 1
        return text + PART + " ".repeat((STEP - size % STEP) % STEP)
    }

    private fun Any?.field(): String = if (this == null) NOTHING else "+$this"

    private class Fields(text: String) {
        private val values = text.split(FIELD)
        val version = values[0]
        fun text(index: Int): String? = values.getOrNull(index)?.takeIf { it.startsWith("+") }?.substring(1)
        fun number(index: Int): Long? = text(index)?.toLong()
        fun mark(index: Int): Boolean = text(index) == "true"
    }

    fun write(note: NoteEntity, lines: List<LineDetail>): String {
        val fields = listOf(
            note.colorHex, note.sortOrder, note.isPinned, note.isLocked, note.folderId, note.deletedAt,
            note.reminderAt, note.reminderRepeat, note.destructAt, note.destructNotifyMinutes, note.createdAt, note.updatedAt,
            note.reminderShownAt, note.snoozeUntil, note.reminderLocalTime, note.reminderZone, note.trashedFolderName, note.placedAt
        )
        val text = StringBuilder(VERSION)
        fields.forEach { text.append(FIELD).append(it.field()) }
        text.append(PART)
        lines.forEach { line ->
            val marks = (if (line.isChecklist) 1 else 0) + (if (line.isChecked) 2 else 0) + (if (line.isIndented) 4 else 0)
            text.append(line.id).append(TYPES[TypeNames.indexOf(line.type).coerceAtLeast(0)]).append(marks)
        }
        return pad(text.toString())
    }

    fun readNote(text: String): NoteDetails {
        val parts = text.split(PART)
        val f = Fields(parts[0])
        require(f.version == VERSION)
        val note = NoteEntity(
            colorHex = requireNotNull(f.text(1)),
            sortOrder = requireNotNull(f.number(2)).toInt(),
            isPinned = f.mark(3),
            isLocked = f.mark(4),
            folderId = f.number(5),
            deletedAt = f.number(6),
            reminderAt = f.number(7),
            reminderRepeat = f.text(8),
            destructAt = f.number(9),
            destructNotifyMinutes = f.number(10)?.toInt(),
            createdAt = requireNotNull(f.number(11)),
            updatedAt = requireNotNull(f.number(12)),
            reminderShownAt = f.number(13),
            snoozeUntil = f.number(14),
            reminderLocalTime = f.text(15),
            reminderZone = f.text(16),
            trashedFolderName = f.text(17),
            placedAt = f.number(18),
            uuid = null
        )
        return NoteDetails(note, readLines(parts[1]))
    }

    private fun readLines(text: String): List<LineDetail> {
        val lines = ArrayList<LineDetail>()
        var id = 0L
        var at = 0
        while (at < text.length) {
            val char = text[at++]
            if (char in '0'..'9') {
                id = id * 10 + (char - '0')
                continue
            }
            val marks = text[at++] - '0'
            lines += LineDetail(id, TypeNames[TYPES.indexOf(char)], marks and 1 != 0, marks and 2 != 0, marks and 4 != 0)
            id = 0L
        }
        return lines
    }

    fun write(folder: FolderEntity): String =
        pad(listOf(VERSION, folder.parentId.field(), folder.sortOrder.field(), folder.createdAt.field()).joinToString(FIELD.toString()))

    fun readFolder(text: String): FolderEntity {
        val f = Fields(text.substringBefore(PART))
        require(f.version == VERSION)
        return FolderEntity(
            name = "",
            parentId = f.number(1),
            sortOrder = requireNotNull(f.number(2)).toInt(),
            createdAt = requireNotNull(f.number(3))
        )
    }
}

internal fun NoteCryptoVault.sealNote(id: Long, note: NoteEntity, lines: List<LineDetail>): String =
    encrypt(DetailCodec.write(note, lines), "note:$id:meta")

internal fun NoteCryptoVault.openNote(id: Long, meta: String): NoteDetails? =
    openWith(meta, "note:$id:meta", DetailCodec::readNote)

internal fun NoteCryptoVault.sealFolder(id: Long, folder: FolderEntity): String =
    encrypt(DetailCodec.write(folder), "folder:$id:meta")

internal fun NoteCryptoVault.openFolder(id: Long, meta: String): FolderEntity? =
    openWith(meta, "folder:$id:meta", DetailCodec::readFolder)

private fun <T> NoteCryptoVault.openWith(meta: String, field: String, read: (String) -> T): T? {
    if (meta.isEmpty()) return null
    val text = when (val opened = decryptChecked(meta, field)) {
        is DecryptResult.Success -> opened.text
        is DecryptResult.Failure -> if (opened.cause is Error) throw opened.cause else return null
    }
    return runCatching { read(text) }.getOrNull()
}

internal object DetailCache {
    private val read = HashMap<Long, Pair<String, NoteDetails>>()

    @Synchronized
    fun get(id: Long, meta: String): NoteDetails? = read[id]?.takeIf { it.first == meta }?.second

    @Synchronized
    fun put(id: Long, meta: String, details: NoteDetails) {
        read[id] = meta to details
    }

    @Synchronized
    fun clear() = read.clear()
}
