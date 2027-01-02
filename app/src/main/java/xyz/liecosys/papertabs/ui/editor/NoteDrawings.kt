// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.Retouch
import xyz.liecosys.papertabs.data.repository.forgetRetouch
import xyz.liecosys.papertabs.data.repository.keepRetouch
import xyz.liecosys.papertabs.data.repository.retouchOf
import xyz.liecosys.papertabs.data.sketch.BoardPlaces
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.sketch.SketchSession
import xyz.liecosys.papertabs.ui.sketch.finishTyping
import xyz.liecosys.papertabs.ui.sketch.leaveMark
import xyz.liecosys.papertabs.ui.sketch.leavingView

internal fun NoteEditorViewModel.openSketch(clientKey: Long?, at: Long? = null, onProblem: (Throwable) -> Unit = {}) {
    if (!canEdit || sketching != null) return
    if (clientKey == null) {
        sketching = SketchSession(null, StoredSketch(Sketch(), false, null), null, at)
        return
    }
    val written = line(clientKey)?.picture ?: return
    viewModelScope.launch {
        withContext(Dispatchers.Default) { runCatching { repository.pictures.sketch(checkNotNull(Picture.read(written))) } }
            .onSuccess {
                if (canEdit && sketching == null) {
                    sketching = SketchSession(
                        clientKey,
                        it,
                        written,
                        place = Picture.read(written)?.let { picture -> BoardPlaces.of(repository.pictures.context, picture.blob) }
                    )
                }
            }
            .onFailure(onProblem)
    }
}

internal suspend fun NoteEditorViewModel.findRetouch(): Long? {
    if (retouch == null) repository.retouchOf(noteId)?.let {
        retouch = it
        hasRetouchFile = true
    }
    val found = retouch ?: return null
    return lineOf(found.picture.blob)?.clientKey ?: null.also { retouching(null) }
}

internal fun NoteEditorViewModel.retouching(now: Retouch?) {
    retouch = now
    if (now != null || !hasRetouchFile) return
    hasRetouchFile = false
    flushScope.launch { repository.forgetRetouch(noteId) }
}

private fun NoteEditorViewModel.keepRetouch() {
    val now = retouch?.takeIf { canEdit } ?: return
    if (repository.keepRetouch(noteId, now, _uiState.value.isLocked)) hasRetouchFile = true
}

private fun NoteEditorViewModel.keepPlace() {
    val session = sketching ?: return
    val picture = session.key?.let(::line)?.picture?.let(Picture::read) ?: return
    session.leavingView()?.let { BoardPlaces.keep(repository.pictures.context, picture.blob, it) }
}

internal fun NoteEditorViewModel.closeSketch() {
    keepPlace()
    sketching = null
}

private fun NoteEditorViewModel.putSketch(session: SketchSession, picture: Picture): Boolean {
    val key = session.key?.takeIf { line(it) != null }
    if (key == null) {
        session.key = addPictures(listOf(picture.write()), session.at) ?: return false
        session.hasSnapshot = true
        return true
    }
    if (!session.hasSnapshot) pushUndoSnapshot()
    session.hasSnapshot = true
    replacePicture(key, picture.write())
    return true
}

internal fun NoteEditorViewModel.replacePicture(key: Long, next: String) {
    rewrite(key) { it.copy(picture = next) }
    flushSave()
}

internal fun NoteEditorViewModel.saveSketch(session: SketchSession, onDone: (Boolean) -> Unit) {
    if (session.isSaving) return
    session.isSaving = true
    session.leaveMark()
    repository.saves.begin()
    flushScope.launch(Dispatchers.Main) {
        try {
            val picture = runCatching { withContext(Dispatchers.IO) { repository.pictures.add(session.sketch) } }.getOrNull()
            val worked = picture != null && canEdit && putSketch(session, picture)
            session.isSaving = false
            onDone(worked)
        } finally {
            repository.saves.end()
        }
    }
}

internal fun NoteEditorViewModel.draftSketch(isHiding: Boolean = false) {
    keepRetouch()
    val session = sketching ?: return
    keepPlace()
    if (!canEdit || session.isSaving && !isHiding) return
    session.finishTyping()
    if (!session.isSaving && (!session.isChanged || session.sketch === session.drafted)) return
    if (session.isNew && session.drafted == null && session.sketch.isEmpty) return
    if (!session.isSaving) session.leaveMark()
    val before = session.saved.takeUnless { session.isNew || session.isSaving }
    val picture = runCatching { repository.pictures.add(session.sketch, isDraft = !session.isSaving, saved = before) }.getOrNull() ?: return
    if (putSketch(session, picture)) session.drafted = session.sketch
    keepPlace()
}

internal fun NoteEditorViewModel.discardSketch(session: SketchSession) {
    if (session.isViewOnly || session.drafted == null || !canEdit) return
    val key = session.key?.takeIf { line(it) != null } ?: return
    if (session.isNew) {
        deleteLine(key)
        return
    }
    val before = session.origin?.takeIf { written ->
        runCatching { repository.pictures.sketch(checkNotNull(Picture.read(written))).isDraft }.getOrDefault(true).not()
    } ?: runCatching { repository.pictures.add(checkNotNull(session.saved)).write() }.getOrNull() ?: return
    replacePicture(key, before)
}
