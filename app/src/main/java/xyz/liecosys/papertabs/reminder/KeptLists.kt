// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.brandColored
import xyz.liecosys.papertabs.widget.PhoneTheme

object KeptLists {
    const val CHANNEL = "kept_lists"
    private const val TAG = "kept"
    private const val KEY = "kept_in_notifications"
    private const val LINES_SHOWN = 7
    private const val NAME_LENGTH = 18
    private const val PAUSE_MS = 300L

    private val ids = MutableStateFlow<Set<Long>>(emptySet())
    val kept: StateFlow<Set<Long>> = ids.asStateFlow()
    private val oneAtATime = Mutex()
    private val shown = HashMap<Long, List<String>>()

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun load(context: Context) {
        ids.value = AppStorage.settings(context).getStringSet(KEY, null).orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }
    }

    private fun change(context: Context, edit: (Set<Long>) -> Set<Long>) {
        ids.update(edit)
        AppStorage.settings(context).edit { putStringSet(KEY, ids.value.mapTo(HashSet()) { it.toString() }) }
    }

    fun keep(context: Context, noteId: Long) {
        ensureChannel(context)
        change(context) { it + noteId }
    }

    suspend fun stop(context: Context, noteId: Long) = oneAtATime.withLock { forget(context, noteId) }

    private fun forget(context: Context, noteId: Long) {
        change(context) { it - noteId }
        hide(context, noteId)
    }

    private fun hide(context: Context, noteId: Long) {
        shown.remove(noteId)
        manager(context).cancel(TAG, ReminderNotices.idFor(noteId))
    }

    fun canKeep(lines: List<NoteLineEntity>) = lines.any { it.isChecklist && !it.isChecked && it.text.isNotBlank() }

    fun ensureChannel(context: Context) {
        if (manager(context).getNotificationChannel(CHANNEL) != null) return
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.kept_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun follow(app: PaperTabsApp) {
        load(app)
        ids.flatMapLatest { kept ->
            if (kept.isEmpty()) flowOf(Unit) else {
                combine(app.database.invalidationTracker.createFlow("notes", "note_lines"), AppSettings.appLockEnabled) { _, _ -> }
            }
        }.collectLatest {
            delay(PAUSE_MS)
            refresh(app)
        }
    }

    suspend fun refresh(app: PaperTabsApp) = oneAtATime.withLock {
        ids.value.forEach { id ->
            val row = runCatching { app.repository.getNoteRow(id) }.getOrElse { return@forEach }
            if (row == null || row.deletedAt != null || row.hasExpired() || row.isLocked) return@forEach forget(app, id)
            if (AppSettings.appLockEnabled.value) return@forEach hide(app, id)
            val item = runCatching { app.repository.getNoteWithLines(id) }.getOrNull()?.takeUnless { it.hasDecryptError } ?: return@forEach
            if (canKeep(item.sortedLines())) show(app, item) else forget(app, id)
        }
    }

    private fun show(context: Context, item: NoteWithLines) {
        ensureChannel(context)
        val note = item.note
        val boxes = item.sortedLines().filter { it.isChecklist && it.text.isNotBlank() }
        val open = boxes.filter { !it.isChecked }
        val isDark = PhoneTheme.isDark(context)
        val title = note.title.trim().ifEmpty { context.getString(R.string.kept_untitled) }
        val rows = open.take(LINES_SHOWN).map { (if (it.isIndented) "    " else "") + "\u2610 " + it.text.trim() }
        val more = open.size - rows.size
        val body = (rows + listOfNotNull(if (more > 0) context.getString(R.string.widget_more_lines, more) else null)).joinToString("\n")
        val left = context.getString(R.string.kept_left, open.size, boxes.size)
        val first = open.first()
        val content = listOf(title, body, left, first.id.toString(), isDark.toString())
        if (shown[note.id] == content && isStillThere(context, note.id)) return
        val stop = button(context, note.id, ReminderActionReceiver.ACTION_STOP_KEEPING, "stop-keeping")
        val name = first.text.trim().lineSequence().first().let { if (it.length > NAME_LENGTH) it.take(NAME_LENGTH).trimEnd() + "\u2026" else it }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_note)
            .setColor(NOTICE_BLUE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setLocalOnly(true)
            .setSilent(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSubText(left)
            .setContentTitle(brandColored(title, isDark))
            .setContentText(brandColored(rows.first().trim(), isDark))
            .setStyle(NotificationCompat.BigTextStyle().bigText(brandColored(body, isDark)))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(opens(context, note.id))
            .setDeleteIntent(stop)
            .addAction(
                NotificationCompat.Action.Builder(
                    0,
                    context.getString(R.string.kept_tick, name),
                    button(context, note.id, ReminderActionReceiver.ACTION_TICK, "tick-${first.id}") {
                        putExtra(ReminderActionReceiver.EXTRA_LINE_ID, first.id)
                    }
                ).setAuthenticationRequired(true).build()
            )
            .addAction(0, context.getString(R.string.voice_stop), stop)
            .build()
        manager(context).notify(TAG, ReminderNotices.idFor(note.id), notification)
        shown[note.id] = content
    }

    private fun isStillThere(context: Context, noteId: Long) =
        manager(context).activeNotifications.any { it.tag == TAG && it.id == ReminderNotices.idFor(noteId) }

    private fun opens(context: Context, noteId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        OwnIntents.mark(context, Intent(context, MainActivity::class.java)).apply {
            data = NoteReminderScheduler.addressOf(noteId, "kept")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun button(context: Context, noteId: Long, action: String, kind: String, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(action, NoteReminderScheduler.addressOf(noteId, kind), context, ReminderActionReceiver::class.java)
                .putExtra(ReminderActionReceiver.EXTRA_NOTE_ID, noteId)
                .apply(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
