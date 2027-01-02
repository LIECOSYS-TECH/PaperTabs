// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val DROP_MS = 200
private const val NECK_BREAK = 0.45f
private const val THROW_MS = 160
private const val FLICK_DP = 1000
internal val PILL_EASE = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val SPEEDING = CubicBezierEasing(0.55f, 0f, 1f, 0.45f)
private val SLOWING = CubicBezierEasing(0f, 0.55f, 0.45f, 1f)

internal class Cut(val cx: Float, val cy: Float, val d: Float)

internal class Drop(
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    val neck: Float,
    val ax: Float,
    val ay: Float,
    val ra: Float
)

internal class Pose(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float, val drop: Drop? = null)

internal fun outlineOf(drop: Drop): Path {
    val round = Path().apply { addOval(Rect(drop.cx - drop.rx, drop.cy - drop.ry, drop.cx + drop.rx, drop.cy + drop.ry)) }
    if (drop.neck < 0f) return round
    val thin = lerp(drop.ra * 0.8f, 1f, drop.neck * drop.neck)
    val half = drop.ay + (drop.cy - drop.ay) * 0.5f
    val neck = Path().apply {
        moveTo(drop.ax - drop.ra, drop.ay)
        cubicTo(
            drop.ax - thin,
            half,
            drop.cx - drop.rx * 0.9f,
            drop.cy - drop.ry * 0.9f,
            drop.cx - drop.rx * 0.85f,
            drop.cy - drop.ry * 0.5f
        )
        lineTo(drop.cx + drop.rx * 0.85f, drop.cy - drop.ry * 0.5f)
        cubicTo(drop.cx + drop.rx * 0.9f, drop.cy - drop.ry * 0.9f, drop.ax + thin, half, drop.ax + drop.ra, drop.ay)
        close()
    }
    return Path.combine(PathOperation.Union, round, neck)
}

internal class PillMotion(private val uid: Long, private val scope: CoroutineScope, density: Density, private val isReduced: Boolean) {
    private val dot = with(density) { 34.dp.toPx() }
    private val radius = with(density) { 16.dp.toPx() }
    private val dragDismiss = with(density) { 28.dp.toPx() }
    private val dragFan = with(density) { 24.dp.toPx() }
    private val dragGive = with(density) { 10.dp.toPx() }
    private val flick = with(density) { FLICK_DP.dp.toPx() }
    val appear = Animatable(0f)
    val content = Animatable(0f)
    val dragY = Animatable(0f)
    private val fall = Animatable(0f)
    private val shape = Animatable(0f)
    private var pulled = 0f
    private var isThrown = false
    var isHeld by mutableStateOf(false)

    suspend fun arrive(): Unit = coroutineScope {
        if (isThrown) {
            isThrown = false
            dragY.snapTo(0f)
        }
        if (isReduced) {
            fall.snapTo(1f)
            shape.snapTo(1f)
            content.snapTo(1f)
            fadeAnyway { appear.animateTo(1f, tween(150)) }
        } else {
            launch { appear.animateTo(1f, tween(60)) }
            launch { content.animateTo(1f, tween(140, delayMillis = DROP_MS + 60)) }
            fall.animateTo(1f, tween(DROP_MS, easing = SPEEDING))
            shape.animateTo(1f, tween(ARRIVE_MS - DROP_MS, easing = PILL_EASE))
        }
    }

    suspend fun leave(): Unit = coroutineScope {
        if (isThrown) {
            fadeAnyway { appear.animateTo(0f, tween(THROW_MS)) }
        } else if (isReduced) {
            fadeAnyway { appear.animateTo(0f, tween(150)) }
        } else {
            launch { content.animateTo(0f, tween(70)) }
            launch { appear.animateTo(0f, tween(50, delayMillis = LEAVE_MS - 50)) }
            shape.animateTo(0f, tween(LEAVE_MS - DROP_MS, easing = PILL_EASE))
            fall.animateTo(0f, tween(DROP_MS, easing = SLOWING))
        }
    }

    fun pose(cut: Cut, screenCx: Float, topPx: Float, stackDy: Float, boxW: Float, boxH: Float): Pose {
        val p = shape.value
        val f = fall.value
        val d = lerp(cut.d, dot, f)
        val st = 1f + 0.7f * sin(PI.toFloat() * f)
        val w0 = d / sqrt(st)
        val h0 = d * st
        val moved = stackDy + dragY.value
        val cx = lerp(cut.cx, screenCx, f)
        val y = lerp(cut.cy - h0 / 2f, topPx, f) + moved
        if (p <= 0f && f < 1f) {
            val rx = w0 / 2f
            val ry = h0 / 2f
            val hangs = f < NECK_BREAK
            val part = if (hangs) f / NECK_BREAK else 1f
            val ra = cut.d / 2f * (1f - 0.3f * part)
            val holeY = cut.cy + moved
            val left = if (hangs) min(cx - rx, cut.cx - ra) else cx - rx
            val right = if (hangs) max(cx + rx, cut.cx + ra) else cx + rx
            val upper = if (hangs) min(y, holeY - ra) else y
            return Pose(
                left, upper, right - left, y + h0 - upper, min(rx, ry),
                Drop(cx - left, y + ry - upper, rx, ry, if (hangs) part else -1f, cut.cx - left, holeY - upper, ra)
            )
        }
        val w = lerp(w0, boxW, p)
        return Pose(cx - w / 2f, y, w, lerp(h0, boxH, p), lerp(min(w0, h0) / 2f, radius, p))
    }

    fun startDrag() {
        pulled = 0f
    }

    fun drag(by: Float, canFan: Boolean, onFan: () -> Unit) {
        pulled += by
        if (pulled > dragFan && canFan) {
            onFan()
            pulled = 0f
        }
        val pull = pulled
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            dragY.snapTo(if (pull <= 0f) pull else dragGive * (1f - exp(-pull / (3f * dragGive))))
        }
    }

    fun endDrag(speed: Float, bottom: Float) {
        pulled = 0f
        if (dragY.value <= -dragDismiss || (speed < -flick && dragY.value < 0f)) {
            isThrown = true
            PaperSonarController.dismiss(uid)
            val rest = (bottom + dragY.value).coerceAtLeast(0f)
            scope.launch { dragY.animateTo(dragY.value - rest, PaperMotion.fade(), initialVelocity = speed.coerceAtMost(-flick)) }
        } else {
            scope.launch { dragY.animateTo(0f, PaperMotion.move()) }
        }
    }
}
