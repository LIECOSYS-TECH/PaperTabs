// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperMotion

internal val MESSAGE_TOP = 46.dp
internal val VOICE_PILL_TOP = 54.dp
private val TOP_ROW = 56.dp
internal val TOP_PILL_ROOM = 60.dp
private val MESSAGE_BELOW_PILL = 12.dp

internal object TopPill {
    var isShown by mutableStateOf(false)
}

@Composable
internal fun topPillRoom() = animateDpAsState(if (TopPill.isShown) TOP_PILL_ROOM else 0.dp, PaperMotion.move(), label = "topPillRoom")

@Composable
internal fun TopPillRoom(isUnderTopRow: Boolean = true) {
    val room by topPillRoom()
    if (room > 0.dp) Spacer(Modifier.height(if (isUnderTopRow) room else room + TOP_ROW * (room / TOP_PILL_ROOM)))
}

internal fun messageTop(room: Dp): Dp = MESSAGE_TOP + room + MESSAGE_BELOW_PILL * (room / TOP_PILL_ROOM)
