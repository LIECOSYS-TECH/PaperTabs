// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PastelSwatch

@Composable
internal fun ColorDots(
    modifier: Modifier = Modifier,
    isChosen: (PastelSwatch) -> Boolean = { false },
    onChoose: (PastelSwatch) -> Unit
) {
    var held by remember { mutableStateOf<String?>(null) }
    val chosenName = PaperPalette.PastelSwatches.firstOrNull(isChosen)?.name
    LaunchedEffect(chosenName) { held = null }
    Column(modifier = modifier.fillMaxWidth().animateContentSize(PaperMotion.move()), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PaperPalette.PastelSwatches.forEach { swatch ->
                val chosen = isChosen(swatch)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .paperSelected(chosen, swatch.name)
                        .paperPress(pressScale = 0.88f, role = Role.RadioButton, onLongClick = { held = swatch.name }) { onChoose(swatch) }
                        .clip(CircleShape)
                        .background(swatch.color)
                        .paperBorder(if (chosen) 2.dp else 1.dp, if (chosen) PaperPalette.PrimaryInk else PaperPalette.ControlBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (chosen) MorphIcon(PaperIcons.MorphCheck, contentDescription = null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(16.dp))
                }
            }
        }
        val name = held ?: chosenName
        if (name != null) {
            AnimatedContent(name, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {}, label = "colorName") {
                Text(it, fontSize = PaperTokens.TextSmall, color = PaperPalette.MutedOliveTaupe, maxLines = 1)
            }
        }
    }
}
