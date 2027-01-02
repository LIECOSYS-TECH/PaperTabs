// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.security.BackupRecord

enum class BackupReminder(val key: String, @StringRes val label: Int, val days: Int) {
    WEEKLY("week", R.string.backup_every_week, 7),
    MONTHLY("month", R.string.backup_every_month, 30),
    NEVER("never", R.string.backup_never, 0);

    companion object {
        fun fromKey(key: String?): BackupReminder = entries.firstOrNull { it.key == key } ?: NEVER
    }
}

enum class Intro { Hidden, First, Again }

object FirstStart {
    private const val INTRO_VERSION = 1
    private const val KEY_INTRO = "onboarding_version"
    private const val KEY_STARTED_AT = "first_start_at"
    private const val KEY_OLD_QUESTION = "asked_notification_permission_on_boot"
    private const val KEY_BACKUP_REMINDER = "backup_reminder"
    private const val KEY_BACKUP_ASKED_AT = "backup_asked_at"
    private const val KEY_OFFERS_WIDGET = "offers_widget"
    private const val KEY_OFFERS_TILE = "offers_tile"
    private const val KEY_OLD_VERSION_TOLD = "old_version_told"
    private const val OLD_AFTER_DAYS = 90
    private const val DAY_MS = 86_400_000L
    private const val FIRST_NOTES = 5
    private const val FIRST_DAYS = 3

    private val _intro = MutableStateFlow(Intro.Hidden)
    val intro: StateFlow<Intro> = _intro.asStateFlow()

    private val _backupReminder = MutableStateFlow(BackupReminder.NEVER)
    val backupReminder: StateFlow<BackupReminder> = _backupReminder.asStateFlow()

    private val _offersWidget = MutableStateFlow(false)
    val offersWidget: StateFlow<Boolean> = _offersWidget.asStateFlow()

    private val _offersTile = MutableStateFlow(false)
    val offersTile: StateFlow<Boolean> = _offersTile.asStateFlow()

    private val _backupAskedAt = MutableStateFlow(0L)
    val backupAskedAt: StateFlow<Long> = _backupAskedAt.asStateFlow()

    private val _toldOldVersion = MutableStateFlow(0L)
    val toldOldVersion: StateFlow<Long> = _toldOldVersion.asStateFlow()

    private var startedAt = 0L

    private fun prefs(context: Context): SharedPreferences =
        AppStorage.settings(context)

    suspend fun decide(context: Context, repository: NoteRepository) {
        val prefs = prefs(context)
        val isNew = !prefs.contains(KEY_INTRO) &&
            (prefs.contains(KEY_STARTED_AT) || withContext(Dispatchers.IO) { isNewHere(context, repository, prefs) })
        if (isNew) {
            if (!prefs.contains(KEY_STARTED_AT)) prefs.edit().putLong(KEY_STARTED_AT, System.currentTimeMillis()).apply()
        } else if (!prefs.contains(KEY_INTRO)) {
            prefs.edit().putInt(KEY_INTRO, INTRO_VERSION).apply()
        }
        load(prefs)
        if (_intro.value != Intro.Again) _intro.value = if (isNew) Intro.First else Intro.Hidden
    }

    private suspend fun isNewHere(context: Context, repository: NoteRepository, prefs: SharedPreferences): Boolean {
        val wasUsed = AppSettings.wasUpdated(context) || prefs.contains(KEY_OLD_QUESTION) || BackupRecord.lastAt(context) != null || AppSettings.isCustom
        return !wasUsed && repository.isEmpty()
    }

    private fun load(prefs: SharedPreferences) {
        _backupReminder.value = BackupReminder.fromKey(prefs.getString(KEY_BACKUP_REMINDER, null))
        _backupAskedAt.value = prefs.getLong(KEY_BACKUP_ASKED_AT, 0L)
        _offersWidget.value = prefs.getBoolean(KEY_OFFERS_WIDGET, false)
        _offersTile.value = prefs.getBoolean(KEY_OFFERS_TILE, false)
        _toldOldVersion.value = prefs.getLong(KEY_OLD_VERSION_TOLD, 0L)
        startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
    }

    fun isVersionOld(builtOnDay: Long, now: Long): Boolean =
        builtOnDay > 0L && builtOnDay != _toldOldVersion.value && now / DAY_MS - builtOnDay > OLD_AFTER_DAYS

    fun toldOldVersion(context: Context, builtOnDay: Long) {
        prefs(context).edit().putLong(KEY_OLD_VERSION_TOLD, builtOnDay).apply()
        _toldOldVersion.value = builtOnDay
    }

    fun showAgain() {
        _intro.value = Intro.Again
    }

    fun finish(context: Context, reminder: BackupReminder, isSkipped: Boolean = false) {
        if (_intro.value == Intro.First) {
            prefs(context).edit()
                .putInt(KEY_INTRO, INTRO_VERSION)
                .putBoolean(KEY_OFFERS_WIDGET, true)
                .putBoolean(KEY_OFFERS_TILE, isSkipped)
                .commit()
            _offersWidget.value = true
            _offersTile.value = isSkipped
        }
        setBackupReminder(context, reminder)
        _intro.value = Intro.Hidden
    }

    fun setBackupReminder(context: Context, reminder: BackupReminder) {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_STARTED_AT)) {
            startedAt = System.currentTimeMillis()
            prefs.edit().putLong(KEY_STARTED_AT, startedAt).apply()
        }
        prefs.edit().putString(KEY_BACKUP_REMINDER, reminder.key).apply()
        _backupReminder.value = reminder
    }

    fun askedForBackup(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_BACKUP_ASKED_AT, now).apply()
        _backupAskedAt.value = now
    }

    fun widgetOffered(context: Context) {
        prefs(context).edit().putBoolean(KEY_OFFERS_WIDGET, false).apply()
        _offersWidget.value = false
    }

    fun tileOffered(context: Context) {
        prefs(context).edit().putBoolean(KEY_OFFERS_TILE, false).apply()
        _offersTile.value = false
    }

    fun isBackupDue(context: Context, notes: Int, now: Long): Boolean =
        isBackupDue(_backupReminder.value, notes, now, startedAt, BackupRecord.lastAt(context), _backupAskedAt.value.takeIf { it > 0L })

    internal fun isBackupDue(reminder: BackupReminder, notes: Int, now: Long, startedAt: Long, lastBackup: Long?, askedAt: Long?): Boolean {
        if (reminder == BackupReminder.NEVER || notes == 0) return false
        val last = listOfNotNull(lastBackup, askedAt).maxOrNull()
            ?: return notes >= FIRST_NOTES || now - startedAt >= FIRST_DAYS * DAY_MS
        return now - last >= reminder.days * DAY_MS
    }
}
