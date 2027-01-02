// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.repository.forgetPictures
import xyz.liecosys.papertabs.data.repository.removeIfBlank
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.voice.CLEAR_BIT_RATE
import xyz.liecosys.papertabs.data.voice.HIGH_BIT_RATE
import xyz.liecosys.papertabs.data.voice.VoiceImport
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.cutVoice
import xyz.liecosys.papertabs.ui.board.exportedOf
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.whileShowing
import xyz.liecosys.papertabs.ui.pictures.MOST_AT_ONCE
import xyz.liecosys.papertabs.ui.pictures.sayIfTooMany
import xyz.liecosys.papertabs.ui.sketch.addPhoto

internal fun NoteEditorViewModel.addVoice(written: String, replaces: String?): Boolean {
    if (!canEdit) return false
    val voice = Picture.read(written) ?: return true
    if (lineOf(voice.blob) != null) return true
    val old = replaces?.let(::lineOf)
    if (old == null) return addPictures(listOf(written), null) != null
    replacePicture(old.clientKey, written)
    return true
}

fun NoteEditorViewModel.addPictures(added: List<String>, atKey: Long?): Long? {
    if (!canEdit || added.isEmpty()) return null
    val lines = _uiState.value.lines
    val at = lines.indexOfFirst { it.clientKey == atKey }
    val from = when {
        at == -1 -> lines.size - if (lines.lastOrNull()?.isEmpty == true) 1 else 0
        lines[at].isEmpty -> at
        else -> at + 1
    }
    val rows = lines.toMutableList()
    rows.addAll(from, added.map { EditableLine(clientKey = allocateKey(), lineType = NoteLineEntity.TYPE_PICTURE, picture = it) })
    if (rows.getOrNull(from + added.size)?.isPicture != false) rows.add(from + added.size, EditableLine(clientKey = allocateKey()))
    if (!fits(rows)) return null
    pushUndoSnapshot()
    _uiState.update { it.copy(lines = rows) }
    flushSave()
    return rows[from].clientKey
}

private const val ADDING_PICTURES = "picture-adding"
private const val ADDING_AUDIO = "voice-adding"

private fun NoteEditorViewModel.bringIn(context: Context, work: suspend () -> Unit) {
    repository.saves.begin()
    arriving++
    (context.applicationContext as PaperTabsApp).appScope.launch(Dispatchers.Main) {
        try {
            work()
        } finally {
            if (--arriving == 0 && wasLeftBlank && isBlank && !isDeleted) withContext(NonCancellable) {
                runCatching { repository.removeIfBlank(noteId, voiceHolder) }
            }
            repository.saves.end()
        }
    }
}

private suspend fun NoteEditorViewModel.arrived(context: Context, added: List<String>, atKey: Long?) {
    if (added.isEmpty()) return
    val app = context.applicationContext as PaperTabsApp
    suspend fun leave() {
        if (isDeleted) {
            repository.forgetPictures(added.mapNotNull { Picture.read(it)?.blob })
            return
        }
        withContext(Dispatchers.IO) { added.forEach { VoiceInbox.keep(app, noteId, it) } }
        VoiceInbox.deliver(app, saysWaiting = true)
    }
    if (isCleared) return leave()
    val waits = _uiState.value.requiresUnlock
    if (waits) withContext(Dispatchers.IO) { added.forEach { VoiceInbox.keep(app, noteId, it) } }
    whenReadable { readable ->
        if (!readable || isCleared) {
            repository.saves.begin()
            app.appScope.launch {
                try {
                    leave()
                } finally {
                    repository.saves.end()
                }
            }
            return@whenReadable
        }
        val missing = added.filter { written -> Picture.read(written)?.let { lineOf(it.blob) } == null }
        if (missing.isNotEmpty()) addPictures(missing, atKey)
        if (waits) VoiceInbox.deliver(app)
    }
}

internal fun NoteEditorViewModel.importSketchPhoto(context: Context, uri: Uri, leftover: File? = null) {
    val resolver = context.applicationContext.contentResolver
    bringIn(context) {
        val ready = whileShowing(repository.quantityText(R.plurals.picture_adding, 1), ADDING_PICTURES) {
            withContext(Dispatchers.Default) { runCatching { PictureImport.read(resolver, uri, false) }.getOrNull() }
        }
        leftover?.delete()
        val session = sketching.takeUnless { isCleared }
        if (ready == null) {
            PaperSonarController.show(repository.text(R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
        } else if (session != null) {
            if (!session.addPhoto(SketchImage(ready.bytes, ready.width, ready.height))) {
                PaperSonarController.show(repository.text(R.string.board_photos_full))
            }
        } else {
            arrived(
                context,
                listOf(withContext(Dispatchers.IO) { repository.pictures.add(ready.bytes, ready.width, ready.height).write() }),
                null
            )
        }
    }
}

internal fun NoteEditorViewModel.putOnBoard(picture: Picture) {
    val session = sketching ?: return
    viewModelScope.launch {
        val image = withContext(Dispatchers.Default) {
            runCatching {
                val exported = checkNotNull(exportedOf(pictures, picture))
                val bytes = ByteArrayOutputStream().also(exported.writeTo).toByteArray()
                val ready = PictureImport.ready(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), isFull = false)
                SketchImage(ready.bytes, ready.width, ready.height)
            }.getOrNull()
        }
        if (image == null) PaperSonarController.show(repository.text(R.string.picture_add_failed), tone = SonarTone.DESTRUCTIVE)
        else if (!session.addPhoto(image)) PaperSonarController.show(repository.text(R.string.board_photos_full))
    }
}

fun NoteEditorViewModel.importPictures(context: Context, sent: List<Uri>, isFull: Boolean, leftover: File?, atKey: Long?) {
    val resolver = context.applicationContext.contentResolver
    bringIn(context) {
        val uris = sent.take(MOST_AT_ONCE)
        var isTooBig = false
        val added = whileShowing(repository.quantityText(R.plurals.picture_adding, uris.size), ADDING_PICTURES) {
            withContext(Dispatchers.Default) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val ready = PictureImport.read(resolver, uri, isFull)
                        repository.pictures.add(ready.bytes, ready.width, ready.height).write()
                    }.onFailure { if (it is OutOfMemoryError) isTooBig = true }.getOrNull()
                }
            }.also { arrived(context, it, atKey) }
        }
        leftover?.delete()
        if (added.size < uris.size) {
            PaperSonarController.show(
                repository.text(if (isTooBig) R.string.picture_too_big else R.string.picture_add_failed),
                tone = SonarTone.DESTRUCTIVE,
                key = ADDING_PICTURES
            )
        } else {
            sayIfTooMany(context, sent)
        }
    }
}

fun NoteEditorViewModel.importAudio(context: Context, sent: List<Uri>, atKey: Long?) {
    val app = context.applicationContext
    bringIn(context) {
        val uris = sent.take(MOST_AT_ONCE)
        val rate = if (AppSettings.highQualityVoice.value) HIGH_BIT_RATE else CLEAR_BIT_RATE
        val added = whileShowing(repository.text(R.string.voice_adding), ADDING_AUDIO) {
            withContext(Dispatchers.Default) {
                uris.mapNotNull { uri -> runCatching { VoiceImport.read(app, repository.pictures, uri, rate) }.getOrNull() }
            }.also { arrived(context, it, atKey) }
        }
        if (added.size < uris.size) {
            PaperSonarController.show(repository.text(R.string.voice_add_failed), tone = SonarTone.DESTRUCTIVE, key = ADDING_AUDIO)
        } else {
            sayIfTooMany(context, sent)
        }
    }
}

internal fun NoteEditorViewModel.cutRecording(clientKey: Long, voice: Picture, fromMs: Long, toMs: Long, keepsInside: Boolean) {
    if (!canEdit) return
    VoicePlayer.stop()
    viewModelScope.launch {
        val cut = withContext(Dispatchers.IO) { runCatching { cutVoice(pictures, voice, fromMs, toMs, keepsInside) } }.getOrNull()
        val isSame = canEdit && line(clientKey)?.picture?.let(Picture::read)?.blob == voice.blob
        if (cut == null || !isSame) {
            if (cut != null) pictures.delete(listOf(cut.blob))
            PaperSonarController.show(repository.text(R.string.voice_cut_failed), tone = SonarTone.DESTRUCTIVE)
            return@launch
        }
        val old = line(clientKey)?.picture
        changePicture(clientKey, cut.write())
        PaperSonarController.show(
            message = repository.text(R.string.voice_cut_done),
            tone = SonarTone.SUCCESS,
            actionLabel = repository.text(R.string.undo),
            onAction = { if (old != null) changePicture(clientKey, old) }
        )
    }
}

fun NoteEditorViewModel.changePicture(clientKey: Long, picture: String) {
    if (!canEdit || line(clientKey)?.picture.let { it == null || it == picture }) return
    pushUndoSnapshot()
    rewrite(clientKey) { it.copy(picture = picture) }
    flushSave()
}
