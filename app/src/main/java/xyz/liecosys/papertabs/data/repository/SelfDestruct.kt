// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.DestructWarning
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

suspend fun NoteRepository.setDestruct(noteId: Long, destructAt: Long?, notifyMinutes: Int?) {
    val before = noteDao.getNote(noteId)
    noteDao.setDestruct(noteId, destructAt, notifyMinutes)
    runCatching {
        if (destructAt != null && destructAt > System.currentTimeMillis()) {
            NoteReminderScheduler.scheduleDestruct(appContext, noteId, destructAt, notifyMinutes, warnNowIfLate = true)
        } else {
            NoteReminderScheduler.cancelDestruct(appContext, noteId)
        }
    }.onFailure {
        noteDao.setDestruct(noteId, before?.destructAt, before?.destructNotifyMinutes)
        throw it
    }
    ReminderNotices.cancelDestruct(appContext, noteId)
    PaperNoteWidgetUpdater.request(appContext)
}

suspend fun NoteRepository.keepNote(noteId: Long, about: Long?): Boolean {
    val destructAt = noteDao.getNote(noteId)?.destructAt ?: return false
    if (about != null && about != destructAt) return false
    setDestruct(noteId, null, null)
    return true
}

internal fun NoteRepository.silence(noteId: Long) {
    NoteReminderScheduler.cancelReminder(appContext, noteId)
    ReminderNotices.cancelReminder(appContext, noteId)
    ReminderNotices.cancelDestruct(appContext, noteId)
}

internal fun NoteRepository.silenceForGood(noteId: Long) {
    silence(noteId)
    forgetRetouch(noteId)
    NoteReminderScheduler.cancelDestruct(appContext, noteId)
}

fun NoteRepository.wasBurned(noteId: Long): Boolean = noteId in burned

suspend fun NoteRepository.selfDestruct(noteId: Long, untilMs: Long = System.currentTimeMillis()): Boolean {
    val destructAt = noteDao.getNote(noteId)?.destructAt ?: return false
    burned += noteId
    val blobs = noteDao.getPictureBlobsOf(listOf(noteId))
    if (noteDao.deleteIfExpired(noteId, untilMs) == 0) {
        burned -= noteId
        return false
    }
    silenceForGood(noteId)
    forgetDeletedText()
    forgetPictures(blobs + dropWhatWaits(noteId))
    DestructWarning.sayDeleted(appContext, noteId, destructAt)
    PaperNoteWidgetUpdater.updateAll(appContext)
    return true
}

internal fun NoteRepository.dropWhatWaits(noteId: Long): List<String> {
    VoiceRecorder.discardFor(noteId)
    VoicePlayer.stopFor(noteId)
    return VoiceInbox.dropFor(appContext, noteId)
}

suspend fun NoteRepository.cleanupExpiredDestructNotes() {
    noteDao.getExpiredDestructNotes(System.currentTimeMillis()).forEach { selfDestruct(it.id) }
}
