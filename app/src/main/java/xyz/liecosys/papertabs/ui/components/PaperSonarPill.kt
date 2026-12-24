// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.view.ViewCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
    val rewindCount: Int,
    val durationMs: Long,
    val version: Int = 0,
    val leaving: Boolean = false
) {
    val text: String get() = if (rewindCount > 0) "$message  ×$rewindCount" else message
}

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
        rewindCount: Int = 0,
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
        val duration = durationMs ?: when (tone) {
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
                    rewindCount = rewindCount,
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
                    rewindCount = rewindCount,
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

    fun dismiss(uid: Long) {
        _toasts.update { list -> list.map { if (it.uid == uid && !it.leaving) it.copy(leaving = true) else it } }
    }

    internal fun remove(uid: Long) {
        _toasts.update { list -> list.filter { it.uid != uid } }
    }

    private fun mapIcon(icon: ImageVector?): MorphIconData? = when (icon) {
        null -> null
        PaperIcons.UndoArrow -> PaperIcons.MorphUndoArrow
        PaperIcons.RedoArrow -> PaperIcons.MorphRedoArrow
        PaperIcons.Bell -> PaperIcons.MorphBellActive
        PaperIcons.LockClosed -> PaperIcons.MorphLockClosed
        PaperIcons.ExportFile -> PaperIcons.MorphExportFile
        PaperIcons.Duplicate -> PaperIcons.MorphDuplicate
        PaperIcons.Share -> PaperIcons.MorphShare
        PaperIcons.BackupShield -> PaperIcons.MorphBackupShield
        PaperIcons.RestoreArrow -> PaperIcons.MorphRestoreArrow
        PaperIcons.Search -> PaperIcons.MorphSearch
        PaperIcons.CloseX -> PaperIcons.MorphCloseX
        PaperIcons.SettingsGear -> PaperIcons.MorphSettingsGear
        PaperIcons.TrashOutline -> PaperIcons.MorphTrashOpen
        PaperIcons.InfoCircle -> PaperIcons.MorphInfoCircle
        else -> null
    }
}

private val EASE = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val GRAVITY = CubicBezierEasing(0.55f, 0f, 1f, 0.45f)
private val RISE = CubicBezierEasing(0f, 0.55f, 0.45f, 1f)

private class SonarColors(night: Boolean) {
    val paper = if (night) Color(0xFF121316) else Color(0xFFFAFAF9)
    val ink = if (night) Color(0xFFE6E7EA) else Color(0xFF17181C)
    val ink70 = if (night) Color(0xFFB2B5BC) else Color(0xFF43464E)
    val ink55 = if (night) Color(0xFF8C9098) else Color(0xFF62666F)
    val border = if (night) Color(0xFF303237) else Color(0xFFD0D3D8)
    val green = if (night) Color(0xFF34D399) else Color(0xFF059669)
    val red = if (night) Color(0xFFFF0000) else Color(0xFFCA0000)
    val blue = if (night) Color(0xFF6E6EF8) else Color(0xFF0004BC)

    fun tone(tone: SonarTone): Color = when (tone) {
        SonarTone.SUCCESS -> green
        SonarTone.DESTRUCTIVE -> red
        SonarTone.WARNING -> ink70
        SonarTone.NEUTRAL, SonarTone.LOADING -> ink55
    }
}

private const val BIN_OPEN_MS = 700L

private class Cut(val cx: Float, val cy: Float, val d: Float)

private class Sizing(val w: Float, val h: Float, val textW: Float, val maxTextW: Float, val wraps: Boolean)

private class Pose(
    val x: Float, val y: Float, val w: Float, val h: Float, val r: Float,
    val fall: Boolean = false,
    val dcx: Float = 0f, val dcy: Float = 0f, val rx: Float = 0f, val ry: Float = 0f,
    val neck: Float = -1f, val ax: Float = 0f, val ay: Float = 0f, val ra: Float = 0f
)

private const val NECK_BREAK = 0.45f

private fun textWidth(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidth: Float
): Float {
    val r = measurer.measure(
        AnnotatedString(text),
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
    maxCardW: Float
): Sizing = with(density) {
    val iconW = if (t.morphIcon != null) 28.dp.toPx() else 0f
    val actionW = if (t.actionLabel != null && t.onAction != null) {
        10.dp.toPx() + textWidth(measurer, t.actionLabel, actionStyle, maxCardW)
    } else 0f
    val maxText = (maxCardW - 34.dp.toPx() - iconW - actionW).coerceAtLeast(80.dp.toPx())
    val r = measurer.measure(
        AnnotatedString(t.text),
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
    val night = rememberNightTheme()
    val colors = remember(night) { SonarColors(night) }
    val reduced = rememberReducedMotion()
    val measurer = rememberTextMeasurer()
    var fanned by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var hostW by remember { mutableStateOf(0f) }

    val topInset = max(
        WindowInsets.statusBars.getTop(density),
        WindowInsets.displayCutout.getTop(density)
    )
    val liveCount = toasts.count { !it.leaving }

    LaunchedEffect(liveCount) { if (liveCount < 2) fanned = false }
    LaunchedEffect(fanned) {
        if (fanned) {
            delay(4000)
            fanned = false
        }
    }

    val textStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = colors.ink
    )
    val actionStyle = textStyle.copy(fontWeight = FontWeight.SemiBold, color = colors.blue)

    val cut = remember(topInset, hostW, origin, view) {
        val rects = ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects.orEmpty()
        val h = view.height.toFloat()
        val w = view.width.toFloat()
        val pick = rects.filter { it.exactCenterY() < h / 4f }
            .minByOrNull { abs(it.exactCenterX() - w / 2f) }
        with(density) {
            if (pick != null) {
                val d = min(pick.width(), pick.height()).toFloat().coerceIn(6.dp.toPx(), 22.dp.toPx())
                Cut(pick.exactCenterX() - origin.x, pick.exactCenterY() - origin.y, d)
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
        if (hostW > 0f && toasts.isNotEmpty()) {
            val maxCardW = min(hostW - 32.dp.value * density.density, 420.dp.value * density.density)
            val sizes = remember(toasts, maxCardW, textStyle, actionStyle) {
                toasts.associate { it.uid to measureToast(it, measurer, textStyle, actionStyle, density, maxCardW) }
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
            val top = topInset + with(density) { 12.dp.toPx() }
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
                        textWidthOf = { msg -> textWidth(measurer, msg, textStyle, sizes[t.uid]!!.maxTextW) }
                    )
                }
            }
        }
    }
}

private class TextEdges(val prefix: String, val middle: String, val suffix: String)

private fun textEdges(from: String, to: String): TextEdges {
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
    val dragAcc = remember { floatArrayOf(0f) }

    LaunchedEffect(toast.leaving) {
        if (!toast.leaving) {
            if (reduced) {
                fall.snapTo(1f)
                shapeAnim.snapTo(1f)
                content.snapTo(1f)
                appear.animateTo(1f, tween(150))
            } else {
                launch { appear.animateTo(1f, tween(80)) }
                fall.animateTo(1f, tween(200, easing = GRAVITY))
                launch {
                    delay(110)
                    content.animateTo(1f, tween(240))
                }
                shapeAnim.animateTo(1f, tween(620, easing = EASE))
            }
        } else {
            if (reduced) {
                appear.animateTo(0f, tween(150))
            } else {
                launch { content.animateTo(0f, tween(140)) }
                shapeAnim.animateTo(0f, tween(620, easing = EASE))
                launch { delay(120); appear.animateTo(0f, tween(80)) }
                fall.animateTo(0f, tween(200, easing = RISE))
            }
            PaperSonarController.remove(toast.uid)
        }
    }

    LaunchedEffect(toast.version, fanned, toast.leaving) {
        if (!toast.leaving && !fanned && toast.durationMs > 0L) {
            delay(toast.durationMs)
            PaperSonarController.dismiss(toast.uid)
        }
    }

    val stackSpec = if (reduced) snap<Float>() else tween(340, easing = EASE)
    val boxW by animateFloatAsState(sizing.w, stackSpec, label = "sonarW")
    val boxH by animateFloatAsState(sizing.h, stackSpec, label = "sonarH")
    val stackScale by animateFloatAsState(if (fanned) 1f else Math.pow(0.95, idx.toDouble()).toFloat(), stackSpec, label = "sonarScale")
    val stackDy by animateFloatAsState(if (fanned) fanDy else stackStep * idx, stackSpec, label = "sonarDy")
    val stackAlpha by animateFloatAsState(
        if (fanned || index <= 2) 1f else 0f,
        stackSpec,
        label = "sonarAlpha"
    )
    val stackContent by animateFloatAsState(if (fanned || index == 0) 1f else 0f, stackSpec, label = "sonarContent")

    fun pose(): Pose {
        val p = shapeAnim.value
        val f = fall.value
        val d = lerp(cut.d, dot, f)
        val st = 1f + 0.7f * sin(PI.toFloat() * f)
        val w0 = d / sqrt(st)
        val h0 = d * st
        val extra = stackDy + dragY.value.coerceAtMost(0f)
        val cx = lerp(cut.cx, screenCx, f)
        val topY = lerp(cut.cy - h0 / 2f, topPx, f) + extra
        if (p <= 0f && f < 1f) {
            val rx = w0 / 2f
            val ry = h0 / 2f
            val dcyAbs = topY + ry
            val hasNeck = f < NECK_BREAK
            val t = if (hasNeck) f / NECK_BREAK else 1f
            val ra = cut.d / 2f * (1f - 0.3f * t)
            val axAbs = cut.cx
            val ayAbs = cut.cy + extra
            val x0 = if (hasNeck) min(cx - rx, axAbs - ra) else cx - rx
            val x1 = if (hasNeck) max(cx + rx, axAbs + ra) else cx + rx
            val y0 = if (hasNeck) min(topY, ayAbs - ra) else topY
            val y1 = topY + h0
            return Pose(
                x0, y0, x1 - x0, y1 - y0, min(rx, ry),
                fall = true,
                dcx = cx - x0, dcy = dcyAbs - y0, rx = rx, ry = ry,
                neck = if (hasNeck) t else -1f,
                ax = axAbs - x0, ay = ayAbs - y0, ra = ra
            )
        }
        val w = lerp(w0, boxW, p)
        val h = lerp(h0, boxH, p)
        val r = lerp(min(w0, h0) / 2f, radius, p)
        return Pose(cx - w / 2f, topY, w, h, r)
    }

    val tint by animateColorAsState(colors.tone(toast.tone), tween(300), label = "sonarTint")
    val spin = if (toast.tone == SonarTone.LOADING) {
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

    Box(
        modifier = Modifier
            .offset { pose().let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .graphicsLayer {
                val p = pose()
                transformOrigin = TransformOrigin(0.5f, 0f)
                scaleX = stackScale
                scaleY = stackScale
                alpha = appear.value * stackAlpha * (1f + (dragY.value / (90f * density.density)).coerceIn(-0.7f, 0f))
                shape = RoundedCornerShape(androidx.compose.foundation.shape.CornerSize(p.r))
                clip = !p.fall
            }
            .layout { measurable, _ ->
                val p = pose()
                val w = p.w.roundToInt().coerceAtLeast(1)
                val h = p.h.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .drawBehind {
                val p = pose()
                val w = size.width
                val h = size.height
                if (p.fall) {
                    val drop = Path().apply {
                        addOval(Rect(p.dcx - p.rx, p.dcy - p.ry, p.dcx + p.rx, p.dcy + p.ry))
                    }
                    val outline = if (p.neck >= 0f) {
                        val t = p.neck
                        val wn = lerp(p.ra * 0.8f, 1f, t * t)
                        val len = p.dcy - p.ay
                        val neck = Path().apply {
                            moveTo(p.ax - p.ra, p.ay)
                            cubicTo(
                                p.ax - wn, p.ay + len * 0.5f,
                                p.dcx - p.rx * 0.9f, p.dcy - p.ry * 0.9f,
                                p.dcx - p.rx * 0.85f, p.dcy - p.ry * 0.5f
                            )
                            lineTo(p.dcx + p.rx * 0.85f, p.dcy - p.ry * 0.5f)
                            cubicTo(
                                p.dcx + p.rx * 0.9f, p.dcy - p.ry * 0.9f,
                                p.ax + wn, p.ay + len * 0.5f,
                                p.ax + p.ra, p.ay
                            )
                            close()
                        }
                        Path.combine(PathOperation.Union, drop, neck)
                    } else drop
                    drawPath(outline, colors.paper)
                    clipPath(outline) { drawPath(outline, colors.border, style = Stroke(borderW * 2f)) }
                } else {
                    drawRoundRect(colors.paper, Offset.Zero, Size(w, h), CornerRadius(p.r))
                    drawRoundRect(
                        color = colors.border,
                        topLeft = Offset(borderW / 2f, borderW / 2f),
                        size = Size(w - borderW, h - borderW),
                        cornerRadius = CornerRadius(max(p.r - borderW / 2f, 0f)),
                        style = Stroke(borderW)
                    )
                }
            }
            .then(
                if (isFront) Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                else Modifier
            )
            .pointerInput(canFan) {
                detectTapGestures(onTap = { if (canFan) onFan(!fanned) })
            }
            .pointerInput(toast.uid, fanned) {
                detectVerticalDragGestures(
                    onDragStart = { dragAcc[0] = 0f },
                    onDragEnd = {
                        scope.launch {
                            if (dragY.value <= -dragDismiss) {
                                PaperSonarController.dismiss(toast.uid)
                            }
                            dragY.animateTo(0f, spring(stiffness = 600f))
                        }
                    },
                    onDragCancel = { scope.launch { dragY.animateTo(0f, spring(stiffness = 600f)) } },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        dragAcc[0] += dy
                        if (dragAcc[0] > dragFan && canFan && !fanned) {
                            onFan(true)
                            dragAcc[0] = 0f
                        }
                        scope.launch { dragY.snapTo(dragAcc[0].coerceAtMost(0f)) }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .requiredSize(
                    with(density) { sizing.w.toDp() },
                    with(density) { sizing.h.toDp() }
                )
                .graphicsLayer { alpha = content.value * stackContent }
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
                    strokeWidth = 1.5.dp,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = spin?.value ?: 0f }
                )
                Box(Modifier.width(10.dp))
            }
            Row(
                modifier = Modifier.requiredWidth(with(density) { textWidthOf(toast.text).toDp() + 2.dp }),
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
                        .paperPress(pressScale = 0.94f, hapticOnPress = false) {
                            onAction()
                            PaperSonarController.dismiss(toast.uid)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = action, style = actionStyle, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}
