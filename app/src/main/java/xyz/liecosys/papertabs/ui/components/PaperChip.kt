// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val ChipShape = RoundedCornerShape(50)

@Composable
fun PaperChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fontFamily: FontFamily? = null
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
                modifier = Modifier.padding(end = 6.dp).size(13.dp)
            )
        }
        Text(
            label,
            color = ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = fontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
            fontSize = PaperTokens.TextSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        MorphIcon(PaperIcons.MorphCloseX, contentDescription = null, tint = PaperPalette.AccentTint, modifier = Modifier.size(11.dp))
    }
}

@Composable
fun PaperChips(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
) { content() }
