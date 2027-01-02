// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private class StepTrail {
    private val steps = mutableListOf<Pair<Any, Rect?>>()
    private var at = -1

    fun goTo(step: Any, from: () -> Rect?): Int {
        val known = depthOf(step)
        if (known in 0..at) {
            at = known
            return at
        }
        while (steps.size > at + 1) steps.removeAt(steps.lastIndex)
        steps.add(step to if (steps.isEmpty()) null else from())
        at = steps.lastIndex
        return at
    }

    fun depthOf(step: Any): Int = steps.indexOfFirst { it.first == step }

    fun startOf(step: Any): Rect? = steps.firstOrNull { it.first == step }?.second
}

@Composable
internal fun <T : Any> PaperSteps(step: T, paper: Color, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val trail = remember { StepTrail() }
    val place = remember { TapSource() }
    val isReduced = rememberReducedMotion()
    remember(step) {
        trail.goTo(step) {
            val tapped = LastTap.take()?.source
            place.place?.takeIf { it.isAttached }?.let { tapped?.boundsIn(it) }
        }
    }
    AnimatedContent(
        targetState = step,
        modifier = modifier.fillMaxWidth().onPlaced { place.place = it },
        transitionSpec = {
            val opens = trail.depthOf(targetState) > trail.depthOf(initialState)
            val grows = trail.startOf(if (opens) targetState else initialState) != null && !isReduced
            val change = when {
                !grows -> fadeIn(tween(150, delayMillis = 90)) togetherWith fadeOut(tween(90))
                opens -> EnterTransition.None togetherWith fadeOut(tween(150, delayMillis = 90))
                else -> fadeIn(tween(90)) togetherWith ExitTransition.KeepUntilTransitionsFinished
            }
            change.targetContentZIndex = trail.depthOf(targetState).toFloat()
            change using SizeTransform(clip = false) { _, _ -> snap() }
        },
        label = "steps"
    ) { shown ->
        val start = trail.startOf(shown)
        val open by transition.animateFloat({ PaperMotion.move() }, label = "step") {
            if (it == EnterExitState.Visible || trail.depthOf(shown) < trail.depthOf(step)) 1f else 0f
        }
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    if (start == null || isReduced || open >= 1f) return@graphicsLayer
                    val share = open.coerceIn(0f, 1f)
                    shape = PartShape(lerp(start, Rect(Offset.Zero, size), share), PaperTokens.CornerMedium.toPx() * (1f - share))
                    clip = true
                    alpha = (share / 0.2f).coerceAtMost(1f)
                }
                .then(if (start == null) Modifier else Modifier.background(paper))
        ) { content(shown) }
    }
}
