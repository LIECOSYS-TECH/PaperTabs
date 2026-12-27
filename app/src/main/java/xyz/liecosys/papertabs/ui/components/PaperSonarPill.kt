// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.positionInWindow
import androidx.core.view.ViewCompat
import kotlin.math.abs
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import kotlinx.coroutines.CoroutineStart
import kotlin.math.exp
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.Orientation
import xyz.liecosys.papertabs.ui.theme.fadingColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.SideEffect
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import android.view.accessibility.AccessibilityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.theme.LocalWritingScale
import xyz.liecosys.papertabs.ui.theme.PaperPalette

enum class SonarTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    DESTRUCTIVE,
    LOADING
}

data class SonarToast(
    val uid: Long,
    val source: String?,
    val message: String,
    val tone: SonarTone,
    val morphIcon: MorphIconData?,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val durationMs: Long,
    val version: Int = 0,
    val leaving: Boolean = false
) {
    val text: String get() = message
}

private val ICON_GAP = 10.dp
internal const val ARRIVE_MS = 480
internal const val LEAVE_MS = 370
private const val DROP_MS = 200
private const val NECK_BREAK = 0.45f
private const val THROW_MS = 160
private const val FLICK_DP = 1000
private const val WITH_BUTTON_MS = 8000L

internal fun timeToTap(context: Context, usualMs: Long): Long =
    context.getSystemService(AccessibilityManager::class.java)
        .getRecommendedTimeoutMillis(usualMs.toInt(), AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong()

object PaperSonarController {
    private const val MAX_LIVE = 3
    private const val TOUCH_WINDOW_MS = 6000L

    private val uids = AtomicLong(0)
    private val sources = AtomicLong(0)
    private val _toasts = MutableStateFlow<List<SonarToast>>(emptyList())
    val toasts: StateFlow<List<SonarToast>> = _toasts.asStateFlow()

    @Volatile private var touchSource: String? = null
    @Volatile private var touchAt: Long = 0L

    fun newSource(): String = "ctl#${sources.incrementAndGet()}"

    fun noteTouch(source: String) {
        touchSource = source
        touchAt = SystemClock.elapsedRealtime()
    }

    private fun recentTouch(): String? {
        val src = touchSource ?: return null
        return if (SystemClock.elapsedRealtime() - touchAt <= TOUCH_WINDOW_MS) src else null
    }

    fun show(
        message: String,
        tone: SonarTone = SonarTone.NEUTRAL,
        icon: ImageVector? = null,
        morphIcon: MorphIconData? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long? = null,
        key: String? = null
    ) {
        val resolvedMorph = morphIcon ?: mapIcon(icon) ?: when (tone) {
            SonarTone.SUCCESS -> PaperIcons.MorphCircleCheck
            SonarTone.WARNING -> PaperIcons.MorphCircleAlert
            SonarTone.DESTRUCTIVE -> PaperIcons.MorphCircleX
            SonarTone.LOADING -> PaperIcons.MorphLoader
            SonarTone.NEUTRAL -> null
        }
        val duration = durationMs ?: if (onAction != null) WITH_BUTTON_MS else when (tone) {
            SonarTone.NEUTRAL, SonarTone.SUCCESS -> 4000L
            SonarTone.WARNING, SonarTone.DESTRUCTIVE -> 6000L
            SonarTone.LOADING -> 0L
        }
        val source = key ?: recentTouch()
        _toasts.update { list ->
            val match = list.firstOrNull {
                (source != null && it.source == source) || it.message == message
            }
            if (match != null) {
                val updated = match.copy(
                    source = source ?: match.source,
                    message = message,
                    tone = tone,
                    morphIcon = resolvedMorph,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    durationMs = duration,
                    version = match.version + 1,
                    leaving = false
                )
                listOf(updated) + list.filter { it.uid != match.uid }
            } else {
                val fresh = SonarToast(
                    uid = uids.incrementAndGet(),
                    source = source,
                    message = message,
                    tone = tone,
                    morphIcon = resolvedMorph,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    durationMs = duration
                )
                var live = 0
                (listOf(fresh) + list).map {
                    if (it.leaving) it else {
                        live++
                        if (live > MAX_LIVE) it.copy(leaving = true) else it
                    }
                }
            }
        }
    }

    fun dismiss() {
        _toasts.update { list -> list.map { if (it.leaving) it else it.copy(leaving = true) } }
    }

    fun take(uid: Long): Boolean {
        val isLive = _toasts.value.any { it.uid == uid && !it.leaving }
        dismiss(uid)
        return isLive
    }

    fun dismiss(uid: Long) {
        _toasts.update { list -> list.map { if (it.uid == uid && !it.leaving) it.copy(leaving = true) else it } }
    }

    internal fun remove(uid: Long) {
        _toasts.update { list -> list.filter { it.uid != uid } }
    }

    private fun mapIcon(icon: ImageVector?): MorphIconData? = when (icon) {
        null -> null
        PaperIcons.Bell -> PaperIcons.MorphBellActive
        PaperIcons.LockClosed -> PaperIcons.MorphLockClosed
        PaperIcons.ExportFile -> PaperIcons.MorphExportFile
        PaperIcons.Duplicate -> PaperIcons.MorphDuplicate
        PaperIcons.RestoreArrow -> PaperIcons.MorphRestoreArrow
        PaperIcons.TrashOutline -> PaperIcons.MorphTrashOpen
        else -> null
    }
}

private val EASE = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val SPEEDING = CubicBezierEasing(0.55f, 0f, 1f, 0.45f)
private val SLOWING = CubicBezierEasing(0f, 0.55f, 0.45f, 1f)

private class SonarColors(isDark: Boolean) {
    private val isCream = !isDark
    val paper = if (isCream) Color(0xFFFFFDF7) else Color(0xFF393835)
    val ink = if (isCream) Color(0xFF1E1D1A) else Color(0xFFF4F0E6)
    val quiet = if (isCream) Color(0xFF575346) else Color(0xFFCDC6B8)
    val border = ink.copy(alpha = 0.12f)
    val success = if (isCream) Color(0xFF047857) else Color(0xFF62D39D)
    val error = if (isCream) Color(0xFFB00000) else Color(0xFFFF453A)
    val warning = if (isCream) Color(0xFF8A5A00) else Color(0xFFE0B050)
    val action = if (isCream) Color(0xFF154E7A) else Color(0xFFB5DCFC)

    fun tone(tone: SonarTone): Color = when (tone) {
        SonarTone.SUCCESS -> success
        SonarTone.DESTRUCTIVE -> error
        SonarTone.WARNING -> warning
        SonarTone.NEUTRAL, SonarTone.LOADING -> quiet
    }
}

private val MESSAGE_WIDTH = 120.dp
private val MESSAGE_HEIGHT = 40.dp
private const val BIN_OPEN_MS = 700L

private class Sizing(val w: Float, val h: Float, val textW: Float, val maxTextW: Float, val wraps: Boolean)

private class Cut(val cx: Float, val cy: Float, val d: Float)

private class Drop(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val neck: Float, val ax: Float, val ay: Float, val ra: Float)

private class Pose(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float, val drop: Drop? = null)

private fun outlineOf(drop: Drop): Path {
    val round = Path().apply { addOval(Rect(drop.cx - drop.rx, drop.cy - drop.ry, drop.cx + drop.rx, drop.cy + drop.ry)) }
    if (drop.neck < 0f) return round
    val thin = lerp(drop.ra * 0.8f, 1f, drop.neck * drop.neck)
    val half = drop.ay + (drop.cy - drop.ay) * 0.5f
    val neck = Path().apply {
        moveTo(drop.ax - drop.ra, drop.ay)
        cubicTo(drop.ax - thin, half, drop.cx - drop.rx * 0.9f, drop.cy - drop.ry * 0.9f, drop.cx - drop.rx * 0.85f, drop.cy - drop.ry * 0.5f)
        lineTo(drop.cx + drop.rx * 0.85f, drop.cy - drop.ry * 0.5f)
        cubicTo(drop.cx + drop.rx * 0.9f, drop.cy - drop.ry * 0.9f, drop.ax + thin, half, drop.ax + drop.ra, drop.ay)
        close()
    }
    return Path.combine(PathOperation.Union, round, neck)
}

private fun textWidth(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidth: Float,
    writingScale: Float
): Float {
    val r = measurer.measure(
        AnnotatedString(text).branded(PaperPalette.isDarkMode, writingScale),
        style,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1))
    )
    var right = 0f
    for (i in 0 until r.lineCount) right = max(right, r.getLineRight(i))
    return ceil(right) + 1f
}

private fun measureToast(
    t: SonarToast,
    measurer: TextMeasurer,
    textStyle: TextStyle,
    actionStyle: TextStyle,
    density: Density,
    maxCardW: Float,
    writingScale: Float
): Sizing = with(density) {
    val iconW = if (t.morphIcon != null) (PaperTokens.IconMedium + ICON_GAP).toPx() else 0f
    val actionW = if (t.actionLabel != null && t.onAction != null) {
        10.dp.toPx() + textWidth(measurer, t.actionLabel, actionStyle, maxCardW, writingScale)
    } else 0f
    val maxText = (maxCardW - 34.dp.toPx() - iconW - actionW).coerceAtLeast(80.dp.toPx())
    val r = measurer.measure(
        AnnotatedString(t.text).branded(PaperPalette.isDarkMode, writingScale),
        textStyle,
        constraints = Constraints(maxWidth = maxText.toInt())
    )
    var right = 0f
    for (i in 0 until r.lineCount) right = max(right, r.getLineRight(i))
    val tw = ceil(right) + 1f
    val th = r.size.height.toFloat()
    Sizing(
        w = 34.dp.toPx() + iconW + tw + actionW,
        h = 24.dp.toPx() + max(th, 18.dp.toPx()),
        textW = tw,
        maxTextW = maxText,
        wraps = r.lineCount > 1
    )
}

@Composable
fun PaperSonarHost(modifier: Modifier = Modifier) {
    val toasts by PaperSonarController.toasts.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val view = LocalView.current
    val night = PaperPalette.isDarkMode
    val colors = remember(night) { SonarColors(night) }
    val reduced = rememberReducedMotion()
    val measurer = rememberTextMeasurer()
    val writingScale = LocalWritingScale.current
    var fanned by remember { mutableStateOf(false) }
    var hostW by remember { mutableFloatStateOf(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    val topInset = max(WindowInsets.statusBars.getTop(density), WindowInsets.displayCutout.getTop(density))
    val room by topPillRoom()
    val liveCount = toasts.count { !it.leaving }

    val feel = rememberFeel()
    val failed = toasts.firstOrNull()?.takeIf { it.source == SAVE_FAILED && !it.leaving }?.let { it.uid to it.version }
    LaunchedEffect(failed) { if (failed != null) feel(HapticFeedbackType.Reject) }
    LaunchedEffect(liveCount) { if (liveCount < 2) fanned = false }
    LaunchedEffect(fanned) {
        if (fanned) {
            delay(4000)
            fanned = false
        }
    }

    val textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.ink)
    val actionStyle = textStyle.copy(fontWeight = FontWeight.Bold, color = colors.action)

    val cut = remember(topInset, hostW, origin, view) {
        val hole = ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects.orEmpty()
            .filter { it.exactCenterY() < view.height / 4f }
            .minByOrNull { abs(it.exactCenterX() - view.width / 2f) }
        with(density) {
            if (hole != null) {
                val d = min(hole.width(), hole.height()).toFloat().coerceIn(6.dp.toPx(), 22.dp.toPx())
                Cut(hole.exactCenterX() - origin.x, hole.exactCenterY() - origin.y, d)
            } else {
                Cut(hostW / 2f, 8.dp.toPx(), 10.dp.toPx())
            }
        }
    }

    Box(
        modifier = modifier.onGloballyPositioned {
            origin = it.positionInWindow()
            hostW = it.size.width.toFloat()
        }
    ) {
        val top = topInset + with(density) { messageTop(room).toPx() }
        val spot = with(density) { Size(MESSAGE_WIDTH.toPx(), MESSAGE_HEIGHT.toPx()) }
        SideEffect {
            PaperFolds.message = if (hostW > 0f) Rect(Offset(hostW / 2f - spot.width / 2f, top), spot) else null
        }
        FoldingCards()
        if (hostW > 0f && toasts.isNotEmpty()) {
            val maxCardW = min(hostW - 32.dp.value * density.density, 420.dp.value * density.density)
            val sizes = remember(toasts, maxCardW, textStyle, actionStyle) {
                toasts.associate { it.uid to measureToast(it, measurer, textStyle, actionStyle, density, maxCardW, writingScale) }
            }
            val gap = with(density) { 8.dp.toPx() }
            val front = sizes[toasts.first().uid]!!
            val fanOffsets = remember(toasts, sizes) {
                var acc = 0f
                toasts.map { t ->
                    val o = acc
                    acc += sizes[t.uid]!!.h + gap
                    o
                }
            }
            for (i in toasts.indices.reversed()) {
                val t = toasts[i]
                key(t.uid) {
                    SonarCard(
                        toast = t,
                        index = i,
                        sizing = sizes[t.uid]!!,
                        front = front,
                        fanned = fanned,
                        fanDy = fanOffsets[i],
                        screenCx = hostW / 2f,
                        topPx = top,
                        cut = cut,
                        colors = colors,
                        reduced = reduced,
                        textStyle = textStyle,
                        actionStyle = actionStyle,
                        isFront = i == 0,
                        canFan = liveCount > 1,
                        onFan = { fanned = it },
                        textWidthOf = { msg -> textWidth(measurer, msg, textStyle, sizes[t.uid]!!.maxTextW, writingScale) }
                    )
                }
            }
        }
    }
}

private class TextEdges(val prefix: String, val middle: String, val suffix: String)

private fun textEdges(from: String, to: String): TextEdges {
    if (hasBrand(to)) return TextEdges("", to, "")
    val shorter = minOf(from.length, to.length)
    var head = 0
    while (head < shorter && from[head] == to[head]) head++
    var tail = 0
    while (tail < shorter - head && from[from.length - 1 - tail] == to[to.length - 1 - tail]) tail++
    return TextEdges(
        prefix = to.substring(0, head),
        middle = to.substring(head, to.length - tail),
        suffix = to.substring(to.length - tail)
    )
}

private fun Modifier.sizedTo(width: () -> Float, height: (() -> Float)? = null): Modifier = layout { measurable, constraints ->
    val w = width().roundToInt().coerceAtLeast(0)
    val h = height?.invoke()?.roundToInt()?.coerceAtLeast(0)
    val placeable = measurable.measure(if (h == null) constraints.copy(minWidth = w, maxWidth = w) else Constraints.fixed(w, h))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun SonarCard(
    toast: SonarToast,
    index: Int,
    sizing: Sizing,
    front: Sizing,
    fanned: Boolean,
    fanDy: Float,
    screenCx: Float,
    topPx: Float,
    cut: Cut,
    colors: SonarColors,
    reduced: Boolean,
    textStyle: TextStyle,
    actionStyle: TextStyle,
    isFront: Boolean,
    canFan: Boolean,
    onFan: (Boolean) -> Unit,
    textWidthOf: (String) -> Float
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val textHolder = remember(toast.uid) { arrayOf(toast.text) }
    val edges = remember(toast.text) {
        val computed = textEdges(textHolder[0], toast.text)
        textHolder[0] = toast.text
        computed
    }
    val dot = with(density) { 34.dp.toPx() }
    val radius = with(density) { 16.dp.toPx() }
    val stackStep = with(density) { 10.dp.toPx() }
    val idx = min(index, 2)

    val appear = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    val shapeAnim = remember { Animatable(0f) }
    val content = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    var isHeld by remember { mutableStateOf(false) }
    var isThrown by remember { mutableStateOf(false) }
    val canFanNow by rememberUpdatedState(canFan)
    val isFanned by rememberUpdatedState(fanned)
    val fan by rememberUpdatedState(onFan)

    LaunchedEffect(toast.leaving) {
        if (!toast.leaving) {
            if (isThrown) {
                isThrown = false
                dragY.snapTo(0f)
            }
            if (reduced) {
                fall.snapTo(1f)
                shapeAnim.snapTo(1f)
                content.snapTo(1f)
                fadeAnyway { appear.animateTo(1f, tween(150)) }
            } else {
                launch { appear.animateTo(1f, tween(60)) }
                launch { content.animateTo(1f, tween(140, delayMillis = DROP_MS + 60)) }
                fall.animateTo(1f, tween(DROP_MS, easing = SPEEDING))
                shapeAnim.animateTo(1f, tween(ARRIVE_MS - DROP_MS, easing = EASE))
            }
        } else {
            if (isThrown) {
                fadeAnyway { appear.animateTo(0f, tween(THROW_MS)) }
            } else if (reduced) {
                fadeAnyway { appear.animateTo(0f, tween(150)) }
            } else {
                launch { content.animateTo(0f, tween(70)) }
                launch { appear.animateTo(0f, tween(50, delayMillis = LEAVE_MS - 50)) }
                shapeAnim.animateTo(0f, tween(LEAVE_MS - DROP_MS, easing = EASE))
                fall.animateTo(0f, tween(DROP_MS, easing = SLOWING))
            }
            PaperSonarController.remove(toast.uid)
        }
    }

    LaunchedEffect(toast.version, fanned, toast.leaving, isHeld) {
        if (!toast.leaving && !fanned && !isHeld && toast.durationMs > 0L) {
            delay(if (toast.onAction == null) toast.durationMs else timeToTap(context, toast.durationMs))
            PaperSonarController.dismiss(toast.uid)
        }
    }

    val stackSpec = if (reduced) snap<Float>() else PaperMotion.move()
    val stackFade = if (reduced) snap<Float>() else PaperMotion.fade()
    val boxW by animateFloatAsState(sizing.w, stackSpec, label = "sonarW")
    val boxH by animateFloatAsState(sizing.h, stackSpec, label = "sonarH")
    val textW by animateFloatAsState(textWidthOf(toast.text) + with(density) { 2.dp.toPx() }, stackSpec, label = "sonarTextW")
    val stackScale by animateFloatAsState(if (fanned) 1f else Math.pow(0.95, idx.toDouble()).toFloat(), stackSpec, label = "sonarScale")
    val stackDy by animateFloatAsState(if (fanned) fanDy else stackStep * idx, stackSpec, label = "sonarDy")
    val stackAlpha by animateFloatAsState(
        if (fanned || index <= 2) 1f else 0f,
        stackFade,
        label = "sonarAlpha"
    )
    val stackContent by animateFloatAsState(if (fanned || index == 0) 1f else 0f, stackFade, label = "sonarContent")

    val pose by remember(topPx, cut, screenCx, dot, radius) { derivedStateOf {
        val p = shapeAnim.value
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
            return@derivedStateOf Pose(
                left, upper, right - left, y + h0 - upper, min(rx, ry),
                Drop(cx - left, y + ry - upper, rx, ry, if (hangs) part else -1f, cut.cx - left, holeY - upper, ra)
            )
        }
        val w = lerp(w0, boxW, p)
        Pose(cx - w / 2f, y, w, lerp(h0, boxH, p), lerp(min(w0, h0) / 2f, radius, p))
    } }

    val tint by fadingColor(colors.tone(toast.tone), tween(300), label = "sonarTint")
    val spin = if (toast.tone == SonarTone.LOADING && !reduced) {
        rememberInfiniteTransition(label = "sonarSpin").animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
            label = "sonarSpinAngle"
        )
    } else null
    val six = with(density) { 6.dp.roundToPx() }
    val borderW = max(1, density.density.roundToInt()).toFloat()
    val dragDismiss = with(density) { 28.dp.toPx() }
    val dragFan = with(density) { 24.dp.toPx() }
    val dragGive = with(density) { 10.dp.toPx() }
    val flick = with(density) { FLICK_DP.dp.toPx() }
    val pulled = remember { floatArrayOf(0f) }
    val dragState = rememberDraggableState { dy ->
        pulled[0] += dy
        if (pulled[0] > dragFan && canFanNow && !isFanned) {
            fan(true)
            pulled[0] = 0f
        }
        val pull = pulled[0]
        scope.launch(start = CoroutineStart.UNDISPATCHED) { dragY.snapTo(if (pull <= 0f) pull else dragGive * (1f - exp(-pull / (3f * dragGive)))) }
    }

    Box(
        modifier = Modifier
            .offset { pose.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .graphicsLayer {
                val p = pose
                transformOrigin = TransformOrigin(0.5f, 0f)
                scaleX = stackScale
                scaleY = stackScale
                alpha = appear.value * stackAlpha * (1f + (dragY.value / (90f * density.density)).coerceIn(-0.7f, 0f))
                shape = RoundedCornerShape(androidx.compose.foundation.shape.CornerSize(p.r))
                clip = p.drop == null
                shadowElevation = if (p.drop == null) 8.dp.toPx() * appear.value else 0f
            }
            .layout { measurable, _ ->
                val p = pose
                val w = p.w.roundToInt().coerceAtLeast(1)
                val h = p.h.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .drawBehind {
                val p = pose
                val w = size.width
                val h = size.height
                if (p.drop != null) {
                    val outline = outlineOf(p.drop)
                    drawPath(outline, colors.paper)
                    clipPath(outline) { drawPath(outline, colors.border, style = Stroke(borderW * 2f)) }
                    return@drawBehind
                }
                drawRoundRect(colors.paper, Offset.Zero, Size(w, h), CornerRadius(p.r))
                drawRoundRect(
                    color = colors.border,
                    topLeft = Offset(borderW / 2f, borderW / 2f),
                    size = Size(w - borderW, h - borderW),
                    cornerRadius = CornerRadius(max(p.r - borderW / 2f, 0f)),
                    style = Stroke(borderW)
                )
            }
            .pointerInput(toast.uid) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHeld = true
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        isHeld = false
                    }
                }
            }
            .pointerInput(toast.uid) {
                detectTapGestures(onTap = { if (canFanNow) fan(!isFanned) })
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { pulled[0] = 0f },
                onDragStopped = { speed ->
                    pulled[0] = 0f
                    if (dragY.value <= -dragDismiss || (speed < -flick && dragY.value < 0f)) {
                        isThrown = true
                        PaperSonarController.dismiss(toast.uid)
                        val rest = (topPx + boxH + dragY.value).coerceAtLeast(0f)
                        scope.launch { dragY.animateTo(dragY.value - rest, PaperMotion.fade(), initialVelocity = speed.coerceAtMost(-flick)) }
                    } else {
                        scope.launch { dragY.animateTo(0f, PaperMotion.move()) }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .sizedTo({ boxW }, { boxH })
                .graphicsLayer { alpha = (content.value * stackContent).coerceIn(0f, 1f) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val iconData = toast.morphIcon
            if (iconData != null) {
                var shownIcon by remember(iconData) { mutableStateOf(iconData) }
                LaunchedEffect(iconData) {
                    if (iconData == PaperIcons.MorphTrashOpen) {
                        delay(BIN_OPEN_MS)
                        shownIcon = PaperIcons.MorphTrashIdle
                    }
                }
                MorphIcon(
                    icon = shownIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .size(PaperTokens.IconMedium)
                        .graphicsLayer { rotationZ = spin?.value ?: 0f }
                )
                Box(Modifier.width(ICON_GAP))
            }
            Row(
                modifier = Modifier
                    .sizedTo({ textW })
                    .clearAndSetSemantics {
                        contentDescription = toast.text
                        text = AnnotatedString(toast.text)
                        if (isFront) liveRegion = LiveRegionMode.Polite
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (sizing.wraps) {
                    Text(text = toast.text, style = textStyle)
                    return@Row
                }
                if (edges.prefix.isNotEmpty()) {
                    Text(text = edges.prefix, style = textStyle, softWrap = false)
                }
                AnimatedContent(
                    targetState = edges.middle,
                    transitionSpec = {
                        val t: ContentTransform = if (reduced) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(tween(260, delayMillis = 60)) +
                                slideInVertically(tween(260, delayMillis = 60, easing = EASE)) { six }) togetherWith
                                (fadeOut(tween(200)) +
                                    slideOutVertically(tween(200, easing = EASE)) { -six })
                        }
                        t.using(SizeTransform(clip = false) { _, _ -> snap() })
                    },
                    label = "sonarText"
                ) { mid ->
                    if (mid.isNotEmpty()) {
                        Text(text = mid, style = textStyle, softWrap = false)
                    }
                }
                if (edges.suffix.isNotEmpty()) {
                    Text(text = edges.suffix, style = textStyle, softWrap = false)
                }
            }
            val action = toast.actionLabel
            val onAction = toast.onAction
            if (action != null && onAction != null) {
                Box(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .requiredHeight(40.dp)
                        .paperPress {
                            if (PaperSonarController.take(toast.uid)) onAction()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = action, style = actionStyle, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}
