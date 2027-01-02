// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import kotlinx.coroutines.flow.map
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture

internal fun NoteEditorViewModel.written(style: NoteText): String = _uiState.value.let { state ->
    writeNote(state.title, state.lines.filterNot { it.isPicture }.map { MarkedLine(it.lineType, it.text, it.isChecked, it.isIndented) }, style)
}

internal fun NoteEditorViewModel.exportLines(): List<NoteLineEntity> = _uiState.value.lines.mapIndexed { index, line ->
    NoteLineEntity(
        id = line.dbId,
        noteId = noteId,
        text = line.text,
        isChecklist = line.isChecklist,
        isChecked = line.isChecked,
        lineOrder = index,
        lineType = line.lineType,
        picture = line.picture,
        isIndented = line.isIndented
    )
}

internal fun NoteEditorViewModel.shownPictures(): List<Picture> = _uiState.value.lines.mapNotNull { line ->
    line.picture?.let(Picture::read)
}

fun NoteEditorViewModel.suggestedExportBaseName(): String = noteFileName(_uiState.value.title, noteId)
