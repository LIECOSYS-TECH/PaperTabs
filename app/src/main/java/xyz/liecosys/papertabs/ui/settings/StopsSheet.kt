// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.settings.ExternalLinks
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.editor.fullMoment
import xyz.liecosys.papertabs.ui.editor.fullMoment
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class Stop(val at: Long, @StringRes val reason: Int, val memoryMb: Long)

private const val MOST_STOPS = 20

internal fun stopReason(code: Int): Int? = when (code) {
    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> R.string.stop_crash
    ApplicationExitInfo.REASON_ANR -> R.string.stop_froze
    ApplicationExitInfo.REASON_LOW_MEMORY -> R.string.stop_memory
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> R.string.stop_start
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> R.string.stop_heavy
    else -> null
}

internal fun stopsOf(context: Context): List<Stop> =
    context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 0).mapNotNull { info ->
        stopReason(info.reason)?.let { Stop(info.timestamp, it, info.rss / 1024L) }
    }.take(MOST_STOPS)

internal fun stopsText(context: Context, stops: List<Stop>): String = buildString {
    append("PaperTabs ").append(ExternalLinks.versionName(context)).append(", Android ").append(Build.VERSION.RELEASE)
    append(", ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append("\n")
    stops.forEach { append('\n').append(fullMoment(context, it.at)).append(": ").append(context.getString(it.reason)).append(", ${it.memoryMb} MB") }
}

@Composable
internal fun StopsSheet(onClose: () -> Unit, load: (Context) -> List<Stop> = ::stopsOf) {
    val context = LocalContext.current
    val stops = remember { load(context) }
    PaperSheet(onDismissRequest = onClose) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.stops_row),
                style = MaterialTheme.typography.titleLarge,
                color = PaperPalette.PrimaryInk,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(if (stops.isEmpty()) R.string.stops_none else R.string.stops_about),
                style = MaterialTheme.typography.bodyMedium,
                color = PaperPalette.MutedOliveTaupe
            )
            stops.forEach { stop ->
                Column {
                    Text(stringResource(stop.reason), style = MaterialTheme.typography.titleSmall, color = PaperPalette.PrimaryInk)
                    Text(fullMoment(context, stop.at), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
                PaperButton(onClick = onClose) { Text(stringResource(R.string.close)) }
                if (stops.isNotEmpty()) PaperButton(primary = true, onClick = {
                    NoteSharing.shareText(context, stopsText(context, stops), "papertabs-stops")
                }) { Text(stringResource(R.string.share)) }
            }
        }
    }
}
