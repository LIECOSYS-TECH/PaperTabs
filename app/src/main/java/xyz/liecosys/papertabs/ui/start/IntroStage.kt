// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.board.restingTilt
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val STAGE_WIDTH = 340
private const val STAGE_HEIGHT = 300
private const val MAX_GROWTH = 1.4f
internal const val WAVE = "13254768593746285947362859473625849372615243"

internal class Show(private val time: () -> Float) {
    fun at(from: Float, to: Float): Float = PaperMotion.soft(((time() - from) / (to - from)).coerceIn(0f, 1f))

    @Composable
    fun passed(moment: Float): Boolean {
        val isPassed by remember(this, moment) { derivedStateOf { time() >= moment } }
        return isPassed
    }
}

@Composable
internal fun rememberShow(isOn: Boolean, millis: Int): Show {
    val isReduced = rememberReducedMotion()
    val time = remember { Animatable(if (isReduced) 1f else 0f) }
    LaunchedEffect(isOn, isReduced) {
        if (isReduced) time.snapTo(1f)
        if (isOn && time.value < 1f) time.animateTo(1f, tween((millis * (1f - time.value)).toInt(), easing = LinearEasing))
    }
    return remember(time) { Show { time.value } }
}

@Composable
internal fun Stage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val fit = minOf(maxWidth / STAGE_WIDTH.dp, maxHeight / STAGE_HEIGHT.dp).coerceAtMost(MAX_GROWTH)
        CompositionLocalProvider(LocalDensity provides Density(density.density * fit, 1f)) {
            Box(Modifier.requiredSize(STAGE_WIDTH.dp, STAGE_HEIGHT.dp), contentAlignment = Alignment.Center, content = content)
        }
    }
}

internal fun mix(a: Float, b: Float, share: Float) = a + (b - a) * share

internal fun Modifier.lands(show: Show, from: Float, card: Long, drift: () -> Float = { 0f }, depth: Float = 0f): Modifier = graphicsLayer {
    val here = show.at(from, from + 0.3f)
    alpha = (here * 2.5f).coerceAtMost(1f)
    translationY = -90.dp.toPx() * (1f - here)
    translationX = drift() * depth.dp.toPx()
    rotationZ = restingTilt(card) * (3f - 2f * here)
    val size = mix(1.18f, 1f, here)
    scaleX = size
    scaleY = size
}
