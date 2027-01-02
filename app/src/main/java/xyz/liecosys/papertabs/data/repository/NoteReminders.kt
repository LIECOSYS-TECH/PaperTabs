// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.reminder.AlarmMigration
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.reminder.ReminderAlert
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.RepeatRule
import xyz.liecosys.papertabs.reminder.RepeatUnit
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.reminder.toMillis
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

class ZoneTimes(val local: Long, val original: Long)

class ReminderCheck(val at: Long, val worked: Boolean)

class NoteReminders(
    private val dao: NoteDao,
    private val context: Context,
    private val repository: NoteRepository
) {
    private val checking = Mutex()
    private val prefs get() = AppStorage.settings(context)

    private val _asksAboutZone = MutableStateFlow(false)
    val asksAboutZone: StateFlow<Boolean> = _asksAboutZone.asStateFlow()

    @Volatile
    var zoneTimes: ZoneTimes? = null
        private set

    suspend fun setByUser(noteId: Long, plan: ReminderPlan?) {
        val before = dao.getNote(noteId) ?: throw NoteGoneException()
        dao.setReminder(
            noteId = noteId,
            reminderAt = plan?.at,
            repeat = plan?.repeat,
            localTime = plan?.first?.toString(),
            zone = plan?.let { ZoneId.systemDefault().id }
        )
        try {
            NoteReminderScheduler.cancelReminder(context, noteId)
            if (plan != null) NoteReminderScheduler.scheduleReminder(context, noteId, plan.at)
        } catch (e: Exception) {
            dao.setReminder(
                noteId,
                before.reminderAt,
                before.reminderRepeat,
                before.reminderLocalTime,
                before.reminderZone,
                before.reminderShownAt,
                before.snoozeUntil
            )
            throw e
        }
        ReminderNotices.cancelReminder(context, noteId)
        PaperNoteWidgetUpdater.request(context)
    }

    suspend fun cameDue(note: NoteEntity) {
        val next = nextAfterNow(note)
        if (next == null) {
            dao.setReminderShown(note.id, System.currentTimeMillis())
        } else {
            dao.setReminderMoment(note.id, next)
            NoteReminderScheduler.scheduleReminder(context, note.id, next)
        }
    }

    suspend fun snoozeCameDue(note: NoteEntity) =
        dao.setSnooze(note.id, null, note.reminderShownAt)

    fun ringNextTime(note: NoteEntity) {
        nextAfterNow(note)?.let { NoteReminderScheduler.scheduleReminder(context, note.id, it) }
    }

    private fun nextAfterNow(note: NoteEntity): Long? {
        val at = note.reminderAt ?: return null
        val zone = ZoneId.systemDefault()
        val now = maxOf(System.currentTimeMillis(), at)
        return RepeatRule.next(note.firstReminder ?: localTime(at, zone), note.reminderRepeat, zone, now)
    }

    suspend fun snooze(noteId: Long, until: Long, about: Long?) {
        val note = dao.getNote(noteId) ?: return
        if (note.deletedAt != null || note.reminderAt == null) return
        if (note.reminderRepeat == null && about != null && note.reminderAt != about) return
        dao.setSnooze(noteId, until, note.reminderShownAt ?: System.currentTimeMillis().takeIf { note.reminderAt <= it })
        try {
            NoteReminderScheduler.scheduleSnooze(context, noteId, until)
        } catch (e: Exception) {
            dao.setSnooze(noteId, note.snoozeUntil, note.reminderShownAt)
            throw e
        }
    }

    suspend fun cancelSnooze(noteId: Long) {
        val note = dao.getNote(noteId) ?: return
        dao.setSnooze(noteId, null, note.reminderShownAt)
        NoteReminderScheduler.cancelSnooze(context, noteId)
    }

    suspend fun finish(noteId: Long, about: Long?) {
        val note = dao.getNote(noteId) ?: return
        if (note.reminderRepeat != null) {
            cancelSnooze(noteId)
        } else if (note.reminderAt != null && note.reminderAt == about) {
            setByUser(noteId, null)
        }
    }

    suspend fun wake(note: NoteEntity) {
        val now = System.currentTimeMillis()
        val at = note.reminderAt
        when {
            at == null -> Unit
            at > now -> NoteReminderScheduler.scheduleReminder(context, note.id, at)
            else -> cameDue(note)
        }
        val snoozed = note.snoozeUntil ?: return
        if (snoozed > now) NoteReminderScheduler.scheduleSnooze(context, note.id, snoozed) else cancelSnooze(note.id)
    }

    suspend fun check() = withContext(Dispatchers.IO) {
        val failure = checking.withLock {
            runCatching {
                AlarmMigration.run(context, dao, repository)
                followZone()
                val failures = dao.getNotesWithReminder().mapNotNull { runCatching { ring(it) }.exceptionOrNull() }
                repository.rescheduleTimers()
                failures.firstOrNull()?.let { throw it }
            }.exceptionOrNull()
        }
        prefs.edit {
            putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            putString(KEY_CHECK_ERROR, failure?.javaClass?.simpleName)
        }
    }

    fun lastCheck(): ReminderCheck? = prefs.getLong(KEY_CHECKED_AT, 0L).takeIf { it > 0L }
        ?.let { ReminderCheck(it, prefs.getString(KEY_CHECK_ERROR, null) == null) }

    private suspend fun ring(note: NoteEntity) {
        val now = System.currentTimeMillis()
        val at = note.reminderAt
        when {
            at == null -> Unit
            at > now -> NoteReminderScheduler.scheduleReminder(context, note.id, at)
            note.reminderShownAt == null -> ReminderAlert.fire(context, repository, note.id, isSnooze = false)
        }
        val snoozed = note.snoozeUntil ?: return
        if (snoozed > now) {
            NoteReminderScheduler.scheduleSnooze(context, note.id, snoozed)
        } else {
            ReminderAlert.fire(context, repository, note.id, isSnooze = true)
        }
    }

    suspend fun takeMissed(): Int = ReminderAlert.alone {
        if (ReminderNotices.canShow(context, ReminderNotices.REMINDERS)) return@alone 0
        val now = System.currentTimeMillis()
        val missed = dao.getNotesWithReminder().filter { note ->
            note.isDue(now) || (note.snoozeUntil != null && note.snoozeUntil <= now)
        }
        missed.forEach { note ->
            if (note.isDue(now)) cameDue(note)
            if (note.snoozeUntil != null && note.snoozeUntil <= now) dao.getNote(note.id)?.let { snoozeCameDue(it) }
        }
        missed.size
    }

    private fun NoteEntity.isDue(now: Long) = reminderAt != null && reminderAt <= now && reminderShownAt == null

    private suspend fun followZone() {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var zoneBefore: String? = null
        val kept = prefs.getStringSet(KEY_KEPT_MOMENT, null).orEmpty().toMutableSet()
        dao.getNotesWithReminder().forEach { note ->
            val at = note.reminderAt ?: return@forEach
            val first = note.firstReminder
            if (first == null || note.reminderZone == null) {
                dao.moveReminder(note.id, at, localTime(at, zone).toString(), zone.id)
            } else if (note.reminderZone != zone.id && at > now) {
                val before = runCatching { ZoneId.of(note.reminderZone) }.getOrNull() ?: return@forEach
                if (note.countsHours) {
                    dao.moveReminder(note.id, at, first.sameMomentIn(before, zone).toString(), zone.id)
                    return@forEach
                }
                val moved = RepeatRule.next(first, note.reminderRepeat, zone, now) ?: first.toMillis(zone)
                if (moved <= now || note.id.toString() in kept) {
                    kept += note.id.toString()
                    dao.moveReminder(note.id, at, first.sameMomentIn(before, zone).toString(), zone.id)
                } else {
                    zoneBefore = zoneBefore ?: before.id
                    dao.moveReminder(note.id, moved, first.toString(), zone.id)
                }
            }
        }
        zoneBefore?.let { before -> if (prefs.getString(KEY_ZONE_BEFORE, null) == null) prefs.edit { putString(KEY_ZONE_BEFORE, before) } }
        val asked = prefs.getString(KEY_ZONE_BEFORE, null)
        val isAsking = asked != null && asked != zone.id
        prefs.edit {
            if (!isAsking) remove(KEY_ZONE_BEFORE)
            if (isAsking && kept.isNotEmpty()) putStringSet(KEY_KEPT_MOMENT, kept) else remove(KEY_KEPT_MOMENT)
        }
        zoneTimes = if (isAsking) nextTimes(runCatching { ZoneId.of(asked) }.getOrNull(), zone, kept) else null
        _asksAboutZone.value = isAsking
    }

    private suspend fun nextTimes(before: ZoneId?, zone: ZoneId, kept: Set<String>): ZoneTimes? {
        if (before == null) return null
        val now = System.currentTimeMillis()
        val next = dao.getNotesWithReminder()
            .filter { it.isMovable(now, kept) }
            .minByOrNull { it.reminderAt ?: Long.MAX_VALUE } ?: return null
        val local = next.reminderAt ?: return null
        val (_, original) = next.inOldZone(before, zone, now) ?: return null
        return ZoneTimes(local, original).takeIf { local != original }
    }

    private fun NoteEntity.isMovable(now: Long, kept: Set<String>) =
        reminderAt != null && reminderAt > now && firstReminder != null && !countsHours && id.toString() !in kept

    private fun NoteEntity.inOldZone(before: ZoneId, zone: ZoneId, now: Long): Pair<LocalDateTime, Long>? {
        val moved = firstReminder?.sameMomentIn(before, zone) ?: return null
        return moved to (RepeatRule.next(moved, reminderRepeat, zone, now) ?: moved.toMillis(zone))
    }

    suspend fun answerZone(keepLocalTime: Boolean) = withContext(Dispatchers.IO) {
        checking.withLock {
            val before = prefs.getString(KEY_ZONE_BEFORE, null)?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val kept = prefs.getStringSet(KEY_KEPT_MOMENT, null).orEmpty()
            if (!keepLocalTime && before != null) {
                dao.getNotesWithReminder().forEach { note ->
                    if (!note.isMovable(now, kept)) return@forEach
                    val (moved, movedAt) = note.inOldZone(before, zone, now) ?: return@forEach
                    dao.moveReminder(note.id, movedAt, moved.toString(), zone.id)
                    NoteReminderScheduler.scheduleReminder(context, note.id, movedAt)
                }
            }
            prefs.edit {
                remove(KEY_ZONE_BEFORE)
                remove(KEY_KEPT_MOMENT)
            }
            _asksAboutZone.value = false
        }
    }

    private val NoteEntity.countsHours get() = RepeatRule.every(reminderRepeat)?.unit == RepeatUnit.HOURS

    private fun LocalDateTime.sameMomentIn(from: ZoneId, to: ZoneId): LocalDateTime =
        atZone(from).withZoneSameInstant(to).toLocalDateTime()

    private companion object {
        const val KEY_CHECKED_AT = "reminders_checked_at"
        const val KEY_CHECK_ERROR = "reminders_check_error"
        const val KEY_KEPT_MOMENT = "reminders_kept_moment"
        const val KEY_ZONE_BEFORE = "reminder_zone_before"
    }
}
