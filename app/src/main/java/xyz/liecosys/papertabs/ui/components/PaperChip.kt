// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.paperTypographyFor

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
    val fill by animateColorAsState(
        if (isSelected) PaperPalette.ChosenFill else PaperPalette.CanvasWell, PaperMotion.fade(), label = "chipFill"
    )
    val ink by animateColorAsState(
        if (isSelected) PaperPalette.AccentTint else PaperPalette.PrimaryInk, PaperMotion.fade(), label = "chipInk"
    )
    Row(
        modifier = modifier
            .paperSelected(isSelected)
            .alpha(if (enabled) 1f else PALE)
            .paperPress(enabled = enabled, pressScale = 0.94f, role = Role.RadioButton, onClick = onClick)
            .clip(ChipShape)
            .background(fill)
            .paperBorder(if (isSelected) 1.5.dp else 1.dp, if (isSelected) PaperPalette.AccentTint else PaperPalette.ControlBorder, ChipShape)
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
            .paperPress(pressScale = 0.95f, onClickLabel = clearLabel, onClick = onClear)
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
        MorphIcon(PaperIcons.MorphCloseX, contentDescription = null, tint = PaperPalette.AccentTint, modifier = Modifier.size(PaperTokens.IconSmall))
    }
}

@Composable
fun PaperChips(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
) { content() }
