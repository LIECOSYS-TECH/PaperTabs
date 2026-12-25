// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.content.Context
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

object BackupRecord {
    private const val KEY_LAST_BACKUP = "last_backup_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)

    fun save(context: Context, at: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_LAST_BACKUP, at).apply()
    }

    fun lastAt(context: Context): Long? = prefs(context).getLong(KEY_LAST_BACKUP, 0L).takeIf { it > 0L }
}

fun eraseSummary(context: Context, notes: Int, trashed: Int, lastBackupAt: Long?): String {
    val counts = if (trashed > 0) {
        context.resources.getQuantityString(R.plurals.erase_notes_and_trash, notes, notes, trashed)
    } else {
        context.resources.getQuantityString(R.plurals.erase_notes, notes, notes)
    }
    val backup = if (lastBackupAt != null) {
        val zone = ZoneId.systemDefault()
        val sameYear = Instant.ofEpochMilli(lastBackupAt).atZone(zone).year == LocalDate.now(zone).year
        val day = DateUtils.formatDateTime(
            context,
            lastBackupAt,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or
                if (sameYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
        )
        context.getString(R.string.last_backup, day)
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
        val notes = runCatching { repository.getActiveNoteCountOnce() }.getOrDefault(0)
        val trashed = runCatching { repository.getTrashedNoteCountOnce() }.getOrDefault(0)
        value = eraseSummary(context, notes, trashed, BackupRecord.lastAt(context))
    }
    return summary
}

suspend fun needsVerificationToErase(context: Context): Boolean {
    FontStyleStore.init(context)
    if (FontStyleStore.appLockEnabled.value) return true
    val repository = (context.applicationContext as PaperTabsApp).repository
    return runCatching { repository.hasAnyLockedNotesOrTrash() }.getOrDefault(true)
}

@Composable
fun EraseEverythingDialog(activity: ComponentActivity, onBackUp: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var erasing by remember { mutableStateOf(false) }
    PaperAlertDialog(
        shape = RoundedCornerShape(PaperTokens.CornerLarge),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!erasing) onDismiss() },
        title = { Text(stringResource(R.string.erase_title)) },
        text = { Text(rememberEraseSummary()) },
        dismissButton = {
            PaperButton(primary = true, enabled = !erasing, onClick = onBackUp) {
                Text(stringResource(R.string.back_up_first))
            }
        },
        confirmButton = {
            PaperButton(
                modifier = Modifier.ignoreCoveredTouches(),
                enabled = !erasing,
                onClick = {
                    erasing = true
                    scope.launch { eraseEverythingAndQuit(activity) }
                }
            ) {
                Text(stringResource(R.string.erase_everything), color = PaperPalette.DeleteIconTint)
            }
        }
    )
}

suspend fun eraseEverythingAndQuit(activity: ComponentActivity) {
    (activity.application as PaperTabsApp).performFullWipe(activity)
    Toast.makeText(activity, activity.getString(R.string.erase_done), Toast.LENGTH_LONG).show()
    quitApp(activity)
}

fun quitApp(activity: ComponentActivity) {
    activity.finishAffinity()
    android.os.Process.killProcess(android.os.Process.myPid())
}
