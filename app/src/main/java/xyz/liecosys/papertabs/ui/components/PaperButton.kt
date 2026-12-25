// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import androidx.compose.foundation.shape.CircleShape

@Composable
fun PaperButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    contentColor: Color = PaperPalette.PrimaryInk,
    well: Color = PaperPalette.CanvasWell,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(50)
    val fill = if (primary) PaperPalette.FabBackground else well
    val border = if (primary) PaperPalette.FabBorder else PaperPalette.CardBorder
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .paperPress(enabled = enabled, pressScale = 0.96f, onClick = onClick)
            .clip(shape)
            .background(fill)
            .paperBorder(1.dp, border, shape)
            .semantics { role = Role.Button }
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) {
                content()
            }
        }
    }
}

fun Modifier.paperButtonSurface(shape: Shape = CircleShape, well: Color = PaperPalette.CanvasWell): Modifier =
    this
        .background(well, shape)
        .paperBorder(1.dp, PaperPalette.CardBorder, shape)
