// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import java.time.LocalDateTime
import kotlinx.coroutines.Deferred
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.theme.PaperPalette

data class EditableLine(
    val clientKey: Long,
    val dbId: Long = 0L,
    val text: String = "",
    val lineType: String = NoteLineEntity.TYPE_TEXT,
    val isChecked: Boolean = false,
    val uuid: String? = null,
    val picture: String? = null,
    val isIndented: Boolean = false
) {
    val isHeading: Boolean
        get() = lineType == NoteLineEntity.TYPE_HEADING

    val isPicture: Boolean
        get() = picture != null

    val isSketch: Boolean
        get() = picture?.let(Picture::read)?.isSketch == true

    val isEmpty: Boolean
        get() = picture == null && text.isBlank()

    val isChecklist: Boolean
        get() = lineType == NoteLineEntity.TYPE_CHECKBOX

    val hasMark: Boolean
        get() = lineType == NoteLineEntity.TYPE_BULLET || lineType == NoteLineEntity.TYPE_NUMBER
}

internal fun EditableLine.inRowOf(shown: EditableLine?): EditableLine =
    if (shown == null) this else copy(dbId = shown.dbId, uuid = shown.uuid ?: uuid)

internal data class EditorSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<EditableLine>
)

internal data class PersistedLineSnapshot(
    val text: String,
    val lineType: String,
    val isChecked: Boolean,
    val picture: String? = null,
    val isIndented: Boolean = false
)

internal data class PersistedContentSnapshot(
    val title: String,
    val colorHex: String,
    val lines: List<PersistedLineSnapshot>
)

enum class NoteClosed { SelfDestructed, InTrash }

sealed interface NoteLeft {
    data object Kept : NoteLeft
    data object Removed : NoteLeft
    class Trashed(val noteId: Long, val written: Deferred<Boolean>, val title: String) : NoteLeft
}

class ShownChange(val key: Long?)

internal class CursorPlace(val key: Long?, val index: Int, val offset: Int, val load: Int)

data class NoteEditorUiState(
    val noteId: Long = 0L,
    val title: String = "",
    val colorHex: String = PaperPalette.DefaultColorHex,
    val folderId: Long? = null,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val reminderFirst: LocalDateTime? = null,
    val snoozeUntil: Long? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lines: List<EditableLine> = emptyList(),
    val isLoaded: Boolean = false,
    val requiresUnlock: Boolean = false,
    val decryptionError: Boolean = false,
    val isDamaged: Boolean = false,
    val notFoundError: Boolean = false,
    val closed: NoteClosed? = null,
    val saveError: String? = null,
    val saveNeedsUnlock: Boolean = false,
    val pendingFocusKey: Long? = null,
    val pendingFocusOffset: Int = 0,
    val shownChange: ShownChange? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
) {
    val isBlank: Boolean get() = title.isBlank() && lines.all { it.isEmpty }
}

