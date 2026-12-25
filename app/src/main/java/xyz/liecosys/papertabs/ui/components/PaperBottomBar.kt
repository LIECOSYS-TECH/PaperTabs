// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

val BarHeight = 56.dp

@Composable
fun screenInsets(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

@Composable
fun PaperBottomBar(
    modifier: Modifier = Modifier,
    onHeight: (Dp) -> Unit = {},
    content: @Composable RowScope.() -> Unit
) {
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = PaperTokens.Space4, end = PaperTokens.Space4, bottom = PaperTokens.Space2),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .onSizeChanged { onHeight(with(density) { it.height.toDp() } + PaperTokens.Space2) },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.Bottom,
            content = content
        )
    }
}

fun Modifier.paperBarSurface(shape: Shape): Modifier = this
    .shadow(5.dp, shape)
    .clip(shape)
    .background(PaperPalette.AddButtonFill)
    .paperBorder(1.dp, PaperPalette.AddButtonBorder, shape)

@Composable
fun RowScope.PaperBarAction(
    text: String,
    icon: MorphIconData,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = PaperPalette.PrimaryInk
) {
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(BarHeight / 2),
        modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else PALE),
        outer = Modifier.weight(1f)
    ) {
        Column(
            modifier = Modifier.heightIn(min = BarHeight).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            MorphIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
            Text(text, fontSize = PaperTokens.TextSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun PaperRoundButton(
    icon: MorphIconData,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outer: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = PaperPalette.PrimaryInk,
    well: Color = PaperPalette.CanvasWell,
    hasDot: Boolean = false
) {
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        pressScale = 0.88f,
        onClickLabel = null,
        outer = outer,
        modifier = modifier.size(40.dp).alpha(if (enabled) 1f else PALE),
        shape = RoundedCornerShape(50),
        color = well,
        borderColor = PaperPalette.CardBorder
    ) {
        MorphIcon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
        if (hasDot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(8.dp)
                    .background(PaperPalette.AccentTint, RoundedCornerShape(50))
            )
        }
    }
}
