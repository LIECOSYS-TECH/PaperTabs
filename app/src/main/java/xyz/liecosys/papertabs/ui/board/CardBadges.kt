// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
internal fun CardBadges(note: NoteEntity, done: Int, boxes: Int, hidesTimes: Boolean, modifier: Modifier = Modifier) {
    val reminderAt = note.reminderAt
    val destructAt = note.destructAt
    if (boxes == 0 && reminderAt == null && destructAt == null) return
    val context = LocalContext.current
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (destructAt != null) {
            Badge(
                text = remember(destructAt) { formatShortReminder(context, destructAt) }.takeUnless { hidesTimes },
                label = stringResource(R.string.self_destruct_timer),
                icon = PaperIcons.MorphFuse,
                ink = PaperPalette.DeleteIconTint,
                fill = PaperPalette.DeleteIconBg
            )
        }
        if (reminderAt != null) {
            val now = System.currentTimeMillis()
            val isOverdue = note.isOverdue(now)
            val snoozeUntil = note.snoozeUntil?.takeIf { note.isSnoozed(now) }
            val time = remember(reminderAt) { formatShortReminder(context, reminderAt) }
            Badge(
                text = when {
                    hidesTimes -> null
                    snoozeUntil != null -> stringResource(R.string.snoozed_until, untilText(context, snoozeUntil))
                    isOverdue -> stringResource(R.string.overdue_since, time)
                    else -> time
                },
                label = stringResource(if (isOverdue) R.string.filter_overdue else R.string.reminder),
                icon = PaperIcons.MorphBell,
                ink = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.ChecklistActiveTint,
                fill = if (isOverdue) PaperPalette.DeleteIconBg else PaperPalette.ChecklistActiveBg
            )
        }
        if (boxes > 0) {
            Badge(
                text = stringResource(R.string.boxes_done, done, boxes),
                label = null,
                icon = null,
                ink = if (done == boxes) PaperPalette.ChecklistActiveTint else PaperPalette.MutedOliveTaupe,
                fill = PaperPalette.NoteWell
            )
        }
    }
}

@Composable
private fun Badge(text: String?, label: String?, icon: MorphIconData?, ink: Color, fill: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(fill)
            .padding(horizontal = 6.dp, vertical = if (text == null) 4.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (icon != null) MorphIcon(icon, contentDescription = label, tint = ink, modifier = Modifier.size(12.dp))
        if (text != null) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal class CutOff {
    var isCut by mutableStateOf(false)
}

internal fun Modifier.fadeWhenCut(max: Dp, paper: Color, cut: CutOff): Modifier = this
    .clipToBounds()
    .drawWithContent {
        drawContent()
        if (cut.isCut) {
            val fade = 36.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(listOf(paper.copy(alpha = 0f), paper), size.height - fade, size.height),
                topLeft = Offset(0f, size.height - fade),
                size = Size(size.width, fade)
            )
        }
    }
    .layout { measurable, constraints ->
        val content = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val height = minOf(content.height, max.roundToPx())
        cut.isCut = content.height > height
        layout(content.width, height) { content.place(0, 0) }
    }
