// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.settings.ExternalLinks
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.start.TileAnswer
import xyz.liecosys.papertabs.ui.start.askForTile
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.widget.PaperNoteWidgetReceiver

private enum class Offer { Backup, OldVersion, Widget, Tile }

private val NoteWithLines.isWritten: Boolean
    get() = note.isLocked || note.title.isNotBlank() || lines.any { it.text.isNotBlank() }

@Composable
internal fun BoardOffer(
    notes: List<NoteWithLines>,
    isQuiet: Boolean,
    onBackUp: () -> Unit,
    builtOnDay: Long = integerResource(R.integer.built_on_day).toLong()
) {
    val context = LocalContext.current
    val toldOldVersion by FirstStart.toldOldVersion.collectAsStateWithLifecycle()
    val now = rememberNow()
    val reminder by FirstStart.backupReminder.collectAsStateWithLifecycle()
    val askedAt by FirstStart.backupAskedAt.collectAsStateWithLifecycle()
    val offersWidget by FirstStart.offersWidget.collectAsStateWithLifecycle()
    val offersTile by FirstStart.offersTile.collectAsStateWithLifecycle()
    val offeredWidgetNow = rememberSaveable { offersWidget }
    val byHand = stringResource(R.string.tile_by_hand, stringResource(R.string.tile_new_papertab))
    val written = remember(notes) { notes.count { it.isWritten } }
    val offer = remember(written, isQuiet, now, reminder, askedAt, offersWidget, toldOldVersion, builtOnDay, offersTile) {
        when {
            isQuiet || written == 0 -> null
            FirstStart.isBackupDue(context, written, System.currentTimeMillis()) -> Offer.Backup
            FirstStart.isVersionOld(builtOnDay, System.currentTimeMillis()) -> Offer.OldVersion
            offersWidget && canPin(context) -> Offer.Widget
            offersTile && !offeredWidgetNow -> Offer.Tile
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
            Offer.OldVersion -> OfferCard(
                text = stringResource(R.string.old_version_offer),
                action = stringResource(R.string.check_updates),
                later = stringResource(R.string.not_now),
                onAction = {
                    FirstStart.toldOldVersion(context, builtOnDay)
                    ExternalLinks.open(context, ExternalLinks.releasesUrl(context))
                },
                onLater = { FirstStart.toldOldVersion(context, builtOnDay) }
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
            Offer.Tile -> OfferCard(
                text = stringResource(R.string.tile_offer),
                action = stringResource(R.string.add_tile),
                later = stringResource(R.string.no_thanks),
                onAction = {
                    askForTile(context) { answer ->
                        if (answer != TileAnswer.NOT_OFFERED) FirstStart.tileOffered(context) else {
                            PaperSonarController.show(byHand, tone = SonarTone.NEUTRAL)
                        }
                    }
                },
                onLater = { FirstStart.tileOffered(context) }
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
