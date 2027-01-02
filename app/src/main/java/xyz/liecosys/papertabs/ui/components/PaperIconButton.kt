// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

@Composable
fun PaperIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    selected: Boolean = false,
    stateDescription: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics {
                this.contentDescription = contentDescription
                if (stateDescription != null) this.stateDescription = stateDescription
            }
            .paperPress(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(fadingFill(if (selected) PaperPalette.AccentBg else PaperPalette.CanvasWell))
            .paperBorder(
                1.dp,
                if (selected) PaperPalette.AccentTint.copy(alpha = 0.55f) else PaperPalette.CardBorder,
                CircleShape
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun fadingFill(color: Color): Color = fadingColor(color, PaperMotion.fade(), label = "fill").value

@Composable
fun paperTextFieldColors(): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = PaperPalette.PrimaryInk,
        unfocusedTextColor = PaperPalette.PrimaryInk,
        disabledTextColor = PaperPalette.MutedOliveTaupe,
        focusedBorderColor = PaperPalette.AccentTint,
        unfocusedBorderColor = PaperPalette.MutedOliveTaupe.copy(alpha = 0.5f),
        disabledBorderColor = PaperPalette.CardBorder,
        focusedLabelColor = PaperPalette.AccentTint,
        unfocusedLabelColor = PaperPalette.MutedOliveTaupe,
        cursorColor = PaperPalette.AccentTint,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent
    )

val PaperFieldShape = RoundedCornerShape(PaperTokens.CornerMedium)
