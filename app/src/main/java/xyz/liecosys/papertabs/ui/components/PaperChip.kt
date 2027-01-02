// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.theme.paperTypographyFor

private const val FILL_MS = 200
private val ChipShape = RoundedCornerShape(50)

@Composable
fun PaperChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    font: PaperFontStyle? = null,
    spoken: String? = null
) {
    val grown = animateFloatAsState(if (isSelected) 1f else 0f, tween(FILL_MS), label = "chipFill")
    val interactions = remember { MutableInteractionSource() }
    var touched by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(interactions) { interactions.interactions.collect { if (it is PressInteraction.Press) touched = it.pressPosition } }
    val ink by fadingColor(
        if (isSelected) PaperPalette.AccentTint else PaperPalette.PrimaryInk, PaperMotion.fade(), label = "chipInk"
    )
    Row(
        modifier = modifier
            .paperSelected(isSelected)
            .alpha(if (enabled) 1f else PALE)
            .paperPress(enabled = enabled, role = Role.RadioButton, interactionSource = interactions, onClick = onClick)
            .clip(ChipShape)
            .background(PaperPalette.CanvasWell)
            .drawBehind {
                if (grown.value <= 0f) return@drawBehind
                val from = touched?.takeIf { it.isSpecified } ?: center
                val reach = Offset(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y)).getDistance()
                drawCircle(PaperPalette.ChosenFill, reach * grown.value, from)
            }
            .paperBorder(
                if (isSelected) 1.5.dp else 1.dp,
                if (isSelected) PaperPalette.AccentTint else PaperPalette.ControlBorder,
                ChipShape
            )
            .heightIn(min = 36.dp)
            .padding(horizontal = PaperTokens.Space3, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(isSelected) {
            MorphIcon(
                PaperIcons.MorphCheck,
                contentDescription = null,
                tint = ink,
                drawsIn = transition.currentState != EnterExitState.Visible,
                modifier = Modifier.padding(end = 6.dp).size(PaperTokens.IconSmall)
            )
        }
        Text(
            label,
            color = ink,
            style = font?.let { paperTypographyFor(it).bodyMedium } ?: MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken }
        )
    }
}

@Composable
fun PaperActiveChip(label: String, clearLabel: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .paperPress(onClickLabel = clearLabel, onClick = onClear)
            .clip(ChipShape)
            .background(PaperPalette.ChosenFill)
            .paperBorder(1.5.dp, PaperPalette.AccentTint, ChipShape)
            .heightIn(min = 32.dp)
            .padding(horizontal = PaperTokens.Space3),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = PaperPalette.AccentTint,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        MorphIcon(
            PaperIcons.MorphCloseX,
            contentDescription = null,
            tint = PaperPalette.AccentTint,
            modifier = Modifier.size(PaperTokens.IconSmall)
        )
    }
}

@Composable
fun PaperChips(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
    verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2)
) { content() }
