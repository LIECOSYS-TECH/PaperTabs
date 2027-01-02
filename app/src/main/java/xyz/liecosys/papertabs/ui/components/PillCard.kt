// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.AnimationSpec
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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

@Composable
internal fun SonarCard(
    toast: SonarToast,
    index: Int,
    sizing: Sizing,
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
    val motion = remember { PillMotion(toast.uid, scope, density, reduced) }
    val stackStep = with(density) { 10.dp.toPx() }
    val idx = min(index, 2)
    val canFanNow by rememberUpdatedState(canFan)
    val isFanned by rememberUpdatedState(fanned)
    val fan by rememberUpdatedState(onFan)

    LaunchedEffect(toast.leaving) {
        if (!toast.leaving) return@LaunchedEffect motion.arrive()
        motion.leave()
        PaperSonarController.remove(toast.uid)
    }

    LaunchedEffect(toast.version, fanned, toast.leaving, motion.isHeld) {
        if (!toast.leaving && !fanned && !motion.isHeld && toast.durationMs > 0L) {
            delay(if (toast.onAction == null) toast.durationMs else timeToTap(context, toast.durationMs))
            PaperSonarController.dismiss(toast.uid)
        }
    }

    val stackSpec = if (reduced) snap<Float>() else PaperMotion.move()
    val stackFade = if (reduced) snap<Float>() else PaperMotion.fade()
    val boxW by animateFloatAsState(sizing.w, stackSpec, label = "sonarW")
    val boxH by animateFloatAsState(sizing.h, stackSpec, label = "sonarH")
    val stackScale by animateFloatAsState(if (fanned) 1f else Math.pow(0.95, idx.toDouble()).toFloat(), stackSpec, label = "sonarScale")
    val stackDy by animateFloatAsState(if (fanned) fanDy else stackStep * idx, stackSpec, label = "sonarDy")
    val stackAlpha by animateFloatAsState(
        if (fanned || index <= 2) 1f else 0f,
        stackFade,
        label = "sonarAlpha"
    )
    val stackContent by animateFloatAsState(if (fanned || index == 0) 1f else 0f, stackFade, label = "sonarContent")

    val pose by remember(topPx, cut, screenCx) { derivedStateOf { motion.pose(cut, screenCx, topPx, stackDy, boxW, boxH) } }
    val borderW = max(1, density.density.roundToInt()).toFloat()
    val dragState = rememberDraggableState { motion.drag(it, canFanNow && !isFanned) { fan(true) } }

    Box(
        modifier = Modifier
            .offset { pose.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .pillLook(motion, { pose }, { stackScale }, { stackAlpha })
            .layout { measurable, _ ->
                val p = pose
                val w = p.w.roundToInt().coerceAtLeast(1)
                val h = p.h.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .drawBehind { drawPill(pose, colors, borderW) }
            .holdsOpen(toast.uid, motion)
            .pointerInput(toast.uid) {
                detectTapGestures(onTap = { if (canFanNow) fan(!isFanned) })
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { motion.startDrag() },
                onDragStopped = { speed -> motion.endDrag(speed, topPx + boxH) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .sizedTo({ boxW }, { boxH })
                .graphicsLayer { alpha = (motion.content.value * stackContent).coerceIn(0f, 1f) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillIcon(toast, colors, reduced)
            PillText(toast, sizing, textStyle, textWidthOf, stackSpec, isFront, reduced)
            PillAction(toast, actionStyle)
        }
    }
}

private fun DrawScope.drawPill(p: Pose, colors: SonarColors, borderW: Float) {
    val w = size.width
    val h = size.height
    if (p.drop != null) {
        val outline = outlineOf(p.drop)
        drawPath(outline, colors.paper)
        clipPath(outline) { drawPath(outline, colors.border, style = Stroke(borderW * 2f)) }
        return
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

@Composable
private fun PillIcon(toast: SonarToast, colors: SonarColors, reduced: Boolean) {
    val iconData = toast.morphIcon ?: return
    val tint by fadingColor(colors.tone(toast.tone), tween(300), label = "sonarTint")
    val spin = if (toast.tone == SonarTone.LOADING && !reduced) {
        rememberInfiniteTransition(label = "sonarSpin").animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
            label = "sonarSpinAngle"
        )
    } else null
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

@Composable
private fun PillText(
    toast: SonarToast,
    sizing: Sizing,
    textStyle: TextStyle,
    textWidthOf: (String) -> Float,
    sizeSpec: AnimationSpec<Float>,
    isFront: Boolean,
    reduced: Boolean
) {
    val textHolder = remember(toast.uid) { arrayOf(toast.text) }
    val edges = remember(toast.text) {
        val computed = textEdges(textHolder[0], toast.text)
        textHolder[0] = toast.text
        computed
    }
    val textW by animateFloatAsState(textWidthOf(toast.text) + with(LocalDensity.current) { 2.dp.toPx() }, sizeSpec, label = "sonarTextW")
    val six = with(LocalDensity.current) { 6.dp.roundToPx() }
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
                        slideInVertically(tween(260, delayMillis = 60, easing = PILL_EASE)) { six }) togetherWith
                        (fadeOut(tween(200)) +
                            slideOutVertically(tween(200, easing = PILL_EASE)) { -six })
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
}

@Composable
private fun PillAction(toast: SonarToast, actionStyle: TextStyle) {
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

private fun Modifier.holdsOpen(uid: Long, motion: PillMotion) =
    pointerInput(uid) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            motion.isHeld = true
            try {
                do {
                    val event = awaitPointerEvent()
                } while (event.changes.any { it.pressed })
            } finally {
                motion.isHeld = false
            }
        }
    }

private fun Modifier.pillLook(motion: PillMotion, pose: () -> Pose, scale: () -> Float, fade: () -> Float) =
    graphicsLayer {
        val p = pose()
        transformOrigin = TransformOrigin(0.5f, 0f)
        scaleX = scale()
        scaleY = scale()
        alpha = motion.appear.value * fade() * (1f + (motion.dragY.value / (90f * density)).coerceIn(-0.7f, 0f))
        shape = RoundedCornerShape(CornerSize(p.r))
        clip = p.drop == null
        shadowElevation = if (p.drop == null) 8.dp.toPx() * motion.appear.value else 0f
    }
