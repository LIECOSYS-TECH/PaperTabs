// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.PastelSwatch

private const val HELD_NAME_MS = 2_000L

@Composable
internal fun ColorDots(
    modifier: Modifier = Modifier,
    isChosen: ((PastelSwatch) -> Boolean)? = null,
    onChoose: (PastelSwatch) -> Unit
) {
    var held by remember { mutableStateOf<Int?>(null) }
    val chosenName = PaperPalette.PastelSwatches.firstOrNull { isChosen?.invoke(it) == true }?.label
    LaunchedEffect(chosenName) { held = null }
    LaunchedEffect(held) {
        if (held == null) return@LaunchedEffect
        delay(HELD_NAME_MS)
        held = null
    }
    Column(modifier = modifier.fillMaxWidth().animateContentSize(PaperMotion.move()), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaperPalette.PastelSwatches.forEach { swatch ->
                val chosen = isChosen?.invoke(swatch) == true
                val name = stringResource(swatch.label)
                val action = stringResource(R.string.set_color_to, name.lowercase())
                ColorDot(
                    color = swatch.color,
                    isChosen = chosen,
                    modifier =
                        if (isChosen != null) Modifier.paperSelected(chosen, name) else Modifier.semantics { contentDescription = action },
                    role = if (isChosen != null) Role.RadioButton else Role.Button,
                    onLongClick = { held = swatch.label }
                ) { onChoose(swatch) }
            }
        }
        val name = held ?: chosenName
        if (name != null) {
            AnimatedContent(name, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {}, label = "colorName") {
                Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun RowScope.ColorDot(
    color: Color,
    isChosen: Boolean,
    modifier: Modifier = Modifier,
    tick: Color = PaperPalette.PrimaryInk,
    role: Role = Role.RadioButton,
    onLongClick: (() -> Unit)? = null,
    onChoose: () -> Unit
) {
    val ring by animateFloatAsState(if (isChosen) 1f else 0f, PaperMotion.press(), label = "dotRing")
    val ringInk = PaperPalette.AccentTint
    val edge = PaperPalette.ControlBorder
    Box(
        modifier = Modifier
            .weight(1f)
            .height(PaperTokens.Touch)
            .then(modifier)
            .paperPress(role = role, onLongClick = onLongClick, onClick = onChoose)
            .drawBehind {
                val dot = 16.dp.toPx()
                val line = 2.dp.toPx()
                drawCircle(color, dot)
                drawCircle(edge, dot - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
                if (ring > 0.01f) {
                    drawCircle(ringInk, dot + (2.dp.toPx() + line / 2) * ring, alpha = ring.coerceIn(0f, 1f), style = Stroke(line))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (isChosen) {
            MorphIcon(PaperIcons.MorphCheck, contentDescription = null, tint = tick, modifier = Modifier.size(PaperTokens.IconSmall))
        }
    }
}
