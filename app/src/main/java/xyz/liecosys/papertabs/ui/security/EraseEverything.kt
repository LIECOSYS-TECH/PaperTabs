// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.content.Context
import android.content.Intent
import android.os.Process
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperSteps
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

object BackupRecord {
    private const val KEY_LAST_BACKUP = "last_backup_at"
    private const val KEY_WITHOUT_LOCKED = "last_backup_without_locked"
    private const val KEY_TEXT_ONLY = "last_backup_text_only"

    var count by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) =
        AppStorage.settings(context)

    fun save(
        context: Context,
        at: Long = System.currentTimeMillis(),
        withoutLocked: Boolean = false,
        isTextOnly: Boolean = false
    ) {
        prefs(context).edit()
            .putLong(KEY_LAST_BACKUP, at)
            .putBoolean(KEY_WITHOUT_LOCKED, withoutLocked)
            .putBoolean(KEY_TEXT_ONLY, isTextOnly)
            .apply()
        count++
    }

    fun wasTextOnly(context: Context) = prefs(context).getBoolean(KEY_TEXT_ONLY, false)

    fun wasWithoutLocked(context: Context) = prefs(context).getBoolean(KEY_WITHOUT_LOCKED, false)

    fun lastAt(context: Context): Long? = prefs(context).getLong(KEY_LAST_BACKUP, 0L).takeIf { it > 0L }
}

private fun backupDay(context: Context, at: Long): String {
    val zone = ZoneId.systemDefault()
    val sameYear = Instant.ofEpochMilli(at).atZone(zone).year == LocalDate.now(zone).year
    val year = if (sameYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
    return dateText(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or year)
}

internal fun lastBackupText(context: Context): String {
    val at = BackupRecord.lastAt(context) ?: return context.getString(R.string.last_backup_none)
    return listOfNotNull(
        context.getString(R.string.last_backup_on, backupDay(context, at)),
        context.getString(R.string.last_backup_only_text).takeIf { BackupRecord.wasTextOnly(context) },
        context.getString(R.string.last_backup_no_locked).takeIf { BackupRecord.wasWithoutLocked(context) }
    ).joinToString(", ")
}

@Composable
internal fun rememberLastBackup(): String {
    val context = LocalContext.current
    return remember(context, BackupRecord.count, rememberNow()) { lastBackupText(context) }
}

fun eraseSummary(context: Context, notes: Int?, trashed: Int, lastBackupAt: Long?): String {
    val counts = if (notes == null) {
        context.getString(R.string.erase_all_notes)
    } else if (trashed > 0) {
        context.resources.getQuantityString(R.plurals.erase_notes_and_trash, notes, notes, trashed)
    } else {
        context.resources.getQuantityString(R.plurals.erase_notes, notes, notes)
    }
    val backup = if (lastBackupAt != null) {
        val day = backupDay(context, lastBackupAt)
        val said = context.getString(
            if (BackupRecord.wasWithoutLocked(context)) R.string.last_backup_without_locked else R.string.last_backup,
            day
        )
        if (BackupRecord.wasTextOnly(context)) "$said ${context.getString(R.string.backup_was_text_only)}" else said
    } else {
        context.getString(R.string.no_backup_yet)
    }
    return "$counts $backup"
}

@Composable
fun rememberEraseSummary(): String {
    val context = LocalContext.current
    val summary by produceState("") {
        val repository = (context.applicationContext as PaperTabsApp).repository
        val notes = runCatching { repository.getActiveNoteCountOnce() }.getOrNull()
        val trashed = runCatching { repository.getTrashedNoteCountOnce() }.getOrNull()
        value = eraseSummary(context, notes, trashed ?: 0, BackupRecord.lastAt(context))
    }
    return summary
}

suspend fun needsVerificationToErase(context: Context): Boolean {
    AppSettings.init(context)
    if (AppSettings.appLockEnabled.value || OwnerCheck.canAuthenticate(context)) return true
    val repository = (context.applicationContext as PaperTabsApp).repository
    return runCatching { repository.hasAnyLockedNotesOrTrash() }.getOrDefault(true)
}

private enum class EraseStep { WHAT, WORD }

@Composable
private fun WhatGoes() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val rows by produceState(emptyList<Pair<MorphIconData, String>>(), resources) {
        val repository = (context.applicationContext as PaperTabsApp).repository
        val folders = runCatching { repository.getAllFoldersOnce().size }.getOrDefault(0)
        val bytes = runCatching { withContext(Dispatchers.IO) { repository.pictures.totalBytes() } }.getOrDefault(0L)
        value = listOfNotNull(
            (PaperIcons.MorphFolder to resources.getQuantityString(R.plurals.folders_count, folders, folders)).takeIf { folders > 0 },
            (
                PaperIcons.MorphPicture to resources.getString(R.string.erase_files, Formatter.formatShortFileSize(context, bytes))
            ).takeIf { bytes > 0L },
            PaperIcons.MorphSettingsGear to resources.getString(R.string.erase_settings)
        )
    }
    rows.forEach { (icon, words) ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MorphIcon(icon, null, tint = PaperPalette.DeleteIconTint, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(words, style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        }
    }
}

@Composable
fun EraseEverythingDialog(activity: ComponentActivity, onBackUp: (() -> Unit)?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val word = stringResource(R.string.erase_word)
    val prompt = stringResource(R.string.erase_type_word, word)
    val summary = rememberEraseSummary()
    var step by remember { mutableStateOf(EraseStep.WHAT) }
    var typed by remember { mutableStateOf("") }
    var erasing by remember { mutableStateOf(false) }
    PaperAlertDialog(
        containerColor = PaperPalette.BoardCanvas,
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!erasing) onDismiss() },
        title = { Text(stringResource(R.string.erase_title)) },
        text = {
            PaperSteps(step, PaperPalette.BoardCanvas) { shown ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (shown == EraseStep.WHAT) {
                        Text(summary)
                        WhatGoes()
                    } else {
                        Text(prompt)
                        PaperKeyboard {
                            OutlinedTextField(
                                value = typed,
                                onValueChange = { typed = it },
                                singleLine = true,
                                enabled = !erasing,
                                shape = PaperFieldShape,
                                colors = paperTextFieldColors(),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = prompt }
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (step == EraseStep.WHAT && onBackUp != null) {
                PaperButton(primary = true, onClick = onBackUp) { Text(stringResource(R.string.back_up_first)) }
            } else {
                PaperButton(enabled = !erasing, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        confirmButton = {
            if (step == EraseStep.WHAT) {
                PaperButton(modifier = Modifier.ignoreCoveredTouches(), onClick = { step = EraseStep.WORD }) {
                    Text(stringResource(R.string.go_on))
                }
            } else {
                PaperButton(
                    destructive = true,
                    modifier = Modifier.ignoreCoveredTouches(),
                    enabled = !erasing && typed.trim() == word,
                    onClick = {
                        erasing = true
                        (activity.application as PaperTabsApp).appScope.launch(Dispatchers.Main) { eraseEverythingAndQuit(activity) }
                    }
                ) { Text(stringResource(R.string.erase_everything)) }
            }
        }
    )
}

suspend fun eraseEverythingAndQuit(activity: ComponentActivity) {
    val app = activity.application as PaperTabsApp
    try {
        app.performFullWipe(app)
        Toast.makeText(app, app.getString(R.string.erase_done), Toast.LENGTH_LONG).show()
    } finally {
        quitApp(activity)
    }
}

fun quitApp(activity: ComponentActivity) {
    activity.finishAffinity()
    Process.killProcess(Process.myPid())
}

fun restartApp(activity: ComponentActivity) {
    activity.packageManager.getLaunchIntentForPackage(activity.packageName)?.let {
        activity.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
    Process.killProcess(Process.myPid())
}
