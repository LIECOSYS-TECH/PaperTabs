// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.brandColored
import xyz.liecosys.papertabs.widget.PhoneTheme

object ReminderAlert {
    const val EARLY_MS = 60_000L
    private const val MAX_LINES = 4
    private val oneAtATime = Mutex()

    suspend fun <T> alone(work: suspend () -> T): T = oneAtATime.withLock { work() }

    suspend fun fire(context: Context, repository: NoteRepository, noteId: Long, isSnooze: Boolean) = alone {
        val row = repository.getNoteRow(noteId) ?: return@alone
        if (row.deletedAt != null || row.hasExpired()) return@alone
        val due = if (isSnooze) row.snoozeUntil else row.reminderAt.takeIf { row.reminderShownAt == null }
        if (due == null || due > System.currentTimeMillis() + EARLY_MS) return@alone
        if (!ReminderNotices.canShow(context, ReminderNotices.REMINDERS)) {
            if (!isSnooze) repository.ringNextTime(row)
            return@alone
        }
        val note = repository.getNoteWithLines(noteId) ?: return@alone
        show(context, note, row.reminderAt ?: due)
        if (isSnooze) repository.snoozeCameDue(row) else repository.reminderCameDue(row)
    }

    private fun show(context: Context, item: NoteWithLines, dueAt: Long) {
        ReminderNotices.ensureChannels(context)
        AppSettings.init(context)
        val note = item.note
        val name = note.title.trim().ifEmpty { context.getString(R.string.app_name) }
        val isTitleHidden = note.isLocked && AppSettings.hideLockedTitles.value
        val isAppLocked = AppSettings.appLockEnabled.value
        val title = when {
            isTitleHidden -> context.getString(R.string.private_note)
            isAppLocked -> context.getString(R.string.reminder_notice)
            else -> name
        }
        val body = when {
            note.isLocked -> context.getString(R.string.reminder_notice_locked)
            isAppLocked -> context.getString(R.string.reminder_notice_open)
            else -> preview(item).ifEmpty { context.getString(R.string.reminder_notice_open) }
        }
        val isOpen = OpenNote.isOnScreen(note.id)
        val open = PendingIntent.getActivity(
            context,
            0,
            OwnIntents.mark(context, Intent(context, MainActivity::class.java)).apply {
                data = NoteReminderScheduler.addressOf(note.id, "open")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_NOTE_ID, note.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicVersion = builder(context)
            .setContentTitle(context.getString(if (isTitleHidden) R.string.private_note else R.string.reminder_notice))
            .setContentText(context.getString(R.string.reminder_notice_public))
            .build()
        val notification = builder(context)
            .setContentTitle(brandColored(title, PhoneTheme.isDark(context)))
            .setContentText(brandColored(body.lineSequence().first(), PhoneTheme.isDark(context)))
            .setStyle(NotificationCompat.BigTextStyle().bigText(brandColored(body, PhoneTheme.isDark(context))))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setAutoCancel(true)
            .setSilent(isOpen)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.snooze_15m), button(context, note.id, ReminderActionReceiver.ACTION_SNOOZE_15M, dueAt))
            .addAction(0, context.getString(R.string.snooze_1h), button(context, note.id, ReminderActionReceiver.ACTION_SNOOZE_1H, dueAt))
            .addAction(0, context.getString(doneWord(note.reminderRepeat)), button(context, note.id, ReminderActionReceiver.ACTION_MARK_DONE, dueAt))
            .build()
        ReminderNotices.showReminder(context, note.id, notification)
        if (isOpen) OpenNote.say(context.getString(R.string.reminder_here), PaperIcons.MorphBellActive, SonarTone.NEUTRAL)
    }

    internal fun doneWord(repeat: String?) = if (repeat == null) R.string.done else R.string.done_this_time

    private fun builder(context: Context) = NotificationCompat.Builder(context, ReminderNotices.REMINDERS)
        .setSmallIcon(R.drawable.ic_notification_note)
        .setColor(NOTICE_BLUE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(Notification.CATEGORY_REMINDER)
        .setLocalOnly(true)

    private fun preview(item: NoteWithLines): String = item.sortedLines().asSequence()
        .filter { it.text.isNotBlank() }
        .take(MAX_LINES)
        .joinToString("\n") { line ->
            val text = line.text.trim()
            when {
                !line.isChecklist -> text
                line.isChecked -> "\u2611 $text"
                else -> "\u2610 $text"
            }
        }

    internal fun button(context: Context, noteId: Long, action: String, dueAt: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(action, NoteReminderScheduler.addressOf(noteId, "button"), context, ReminderActionReceiver::class.java)
                .putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, noteId)
                .putExtra(ReminderActionReceiver.EXTRA_TIME, dueAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
