// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color

@Composable
fun fadingColor(targetValue: Color, animationSpec: AnimationSpec<Color>, label: String): State<Color> =
    key(PaperPalette.isDarkMode) { animateColorAsState(targetValue, animationSpec, label = label) }
