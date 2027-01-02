// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val PULSE_MS = 650
private const val STAYS_MS = 2_200L

@Composable
internal fun BucketSigns(session: SketchSession, isReduced: Boolean, modifier: Modifier = Modifier) {
    val pulse = remember { Animatable(0f) }
    val opening = session.opening
    LaunchedEffect(opening) {
        if (opening == null) return@LaunchedEffect
        pulse.snapTo(0f)
        snapshotFlow { session.flight == null }.first { it }
        if (!isReduced) pulse.animateTo(2f, tween(PULSE_MS * 2, easing = LinearEasing))
        delay(STAYS_MS)
        if (session.opening === opening) session.opening = null
    }
    val slow = session.pours.firstOrNull()?.takeIf { it.isSlow }
    val red = PaperPalette.DeleteIconTint
    val accent = PaperPalette.AccentTint
    if (slow != null) {
        val turn by rememberInfiniteTransition(label = "pour").animateFloat(
            0f,
            360f,
            infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "turn"
        )
        Canvas(modifier) {
            val view = session.view ?: return@Canvas
            val x = view.screenX(slow.x, size.width.toDouble()).toFloat()
            val y = view.screenY(slow.y, size.height.toDouble()).toFloat()
            val radius = 14.dp.toPx()
            drawCircle(accent.copy(alpha = 0.2f), radius, Offset(x, y), style = Stroke(3.dp.toPx()))
            drawArc(
                accent,
                if (isReduced) 0f else turn,
                100f,
                false,
                Offset(x - radius, y - radius),
                Size(radius * 2, radius * 2),
                style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
    if (opening != null) Canvas(modifier) {
        val view = session.view ?: return@Canvas
        val at = Offset(view.screenX(opening.x, size.width.toDouble()).toFloat(), view.screenY(opening.y, size.height.toDouble()).toFloat())
        val swell = sin((pulse.value % 1f) * PI).toFloat()
        val radius = max(20.dp.toPx(), (opening.wide * view.scale / 2).toFloat() + 8.dp.toPx())
        drawCircle(red, radius, at, style = Stroke(2.5.dp.toPx()))
        drawCircle(red.copy(alpha = 0.45f), radius + (4.dp.toPx() + 6.dp.toPx() * swell), at, style = Stroke(1.5.dp.toPx()))
    }
}
