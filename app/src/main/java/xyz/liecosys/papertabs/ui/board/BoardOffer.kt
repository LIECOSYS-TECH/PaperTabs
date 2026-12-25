// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.widget.PaperNoteWidgetReceiver

private enum class Offer { Backup, Widget }

private val NoteWithLines.isWritten: Boolean
    get() = note.isLocked || note.title.isNotBlank() || lines.any { it.text.isNotBlank() }

@Composable
internal fun BoardOffer(notes: List<NoteWithLines>, isQuiet: Boolean, onBackUp: () -> Unit) {
    val context = LocalContext.current
    val now = rememberNow()
    val reminder by FirstStart.backupReminder.collectAsStateWithLifecycle()
    val askedAt by FirstStart.backupAskedAt.collectAsStateWithLifecycle()
    val offersWidget by FirstStart.offersWidget.collectAsStateWithLifecycle()
    val written = remember(notes) { notes.count { it.isWritten } }
    val offer = remember(written, isQuiet, now, reminder, askedAt, offersWidget) {
        when {
            isQuiet || written == 0 -> null
            FirstStart.isBackupDue(context, written, System.currentTimeMillis()) -> Offer.Backup
            offersWidget && canPin(context) -> Offer.Widget
            else -> null
        }
    }
    var last by remember { mutableStateOf(offer) }
    SideEffect { if (offer != null) last = offer }
    AnimatedVisibility(
        visible = offer != null,
        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
    ) {
        when (offer ?: last) {
            Offer.Backup -> OfferCard(
                text = stringResource(R.string.backup_offer),
                action = stringResource(R.string.back_up_now),
                later = stringResource(R.string.later),
                onAction = {
                    FirstStart.askedForBackup(context)
                    onBackUp()
                },
                onLater = { FirstStart.askedForBackup(context) }
            )
            Offer.Widget -> OfferCard(
                text = stringResource(R.string.widget_offer),
                action = stringResource(R.string.add_widget),
                later = stringResource(R.string.no_thanks),
                onAction = {
                    AppLockSession.beginBriefExit()
                    pin(context)
                    FirstStart.widgetOffered(context)
                },
                onLater = { FirstStart.widgetOffered(context) }
            )
            null -> Unit
        }
    }
}

private fun canPin(context: Context): Boolean =
    AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

private fun pin(context: Context) {
    runCatching {
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, PaperNoteWidgetReceiver::class.java), null, null)
    }
}

@Composable
private fun OfferCard(text: String, action: String, later: String, onAction: () -> Unit, onLater: () -> Unit) {
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    Column(
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(primary = true, onClick = onAction) { Text(action) }
            PaperButton(onClick = onLater) { Text(later) }
        }
    }
}
