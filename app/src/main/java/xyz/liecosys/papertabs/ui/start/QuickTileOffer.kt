// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.quickcapture.QuickCaptureTileService
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal enum class TileAnswer { ADDED, REFUSED, NOT_OFFERED }

internal fun tileAnswer(code: Int): TileAnswer = when (code) {
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED, StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> TileAnswer.ADDED
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> TileAnswer.REFUSED
    else -> TileAnswer.NOT_OFFERED
}

internal fun askForTile(context: Context, onAnswer: (TileAnswer) -> Unit) {
    val bar = context.getSystemService(StatusBarManager::class.java) ?: return onAnswer(TileAnswer.NOT_OFFERED)
    AppLockSession.beginBriefExit()
    runCatching {
        bar.requestAddTileService(
            ComponentName(context, QuickCaptureTileService::class.java),
            context.getString(R.string.tile_new_papertab),
            Icon.createWithResource(context, R.drawable.ic_notification_note),
            context.mainExecutor
        ) { onAnswer(tileAnswer(it)) }
    }.onFailure { onAnswer(TileAnswer.NOT_OFFERED) }
}

@Composable
internal fun QuickTileOffer() {
    val context = LocalContext.current
    val byHand = stringResource(R.string.tile_by_hand, stringResource(R.string.tile_new_papertab))
    var isAdded by rememberSaveable { mutableStateOf(false) }
    if (isAdded) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MorphIcon(
                PaperIcons.MorphCheck,
                null,
                tint = PaperPalette.ChecklistActiveTint,
                modifier = Modifier.size(PaperTokens.IconMedium)
            )
            Text(stringResource(R.string.tile_is_added), style = MaterialTheme.typography.titleSmall, color = PaperPalette.PrimaryInk)
        }
    } else {
        PaperButton(onClick = {
            askForTile(context) { answer ->
                if (answer == TileAnswer.ADDED) isAdded = true
                if (answer == TileAnswer.NOT_OFFERED) PaperSonarController.show(byHand, tone = SonarTone.NEUTRAL)
            }
        }) { Text(stringResource(R.string.add_tile)) }
    }
}
