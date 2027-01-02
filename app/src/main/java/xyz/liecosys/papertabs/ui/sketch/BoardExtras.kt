// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private val HIDES = 12.dp
private const val WORD_MS = 1_200L
private const val LOST_MS = 1_000L
private const val REPEAT_AFTER_MS = 500L
private const val REPEAT_MS = 166L
private const val FASTER_MS = 83L
private const val FASTER_AFTER = 9
private const val MOST_READ = 200

@Composable
internal fun UndoWord(session: SketchSession, modifier: Modifier = Modifier) {
    val said = session.said
    var last by remember { mutableStateOf<Said?>(null) }
    if (said != null) last = said
    LaunchedEffect(said) {
        if (said == null) return@LaunchedEffect
        delay(WORD_MS)
        if (session.said === said) session.said = null
    }
    val isReduced = rememberReducedMotion()
    val grown = remember { Animatable(0f) }
    LaunchedEffect(said != null) {
        grown.animateTo(if (said != null) 1f else 0f, if (said != null) PaperMotion.menu() else PaperMotion.menuBack())
    }
    val isThere by remember { derivedStateOf { grown.value > 0f || grown.targetValue > 0f } }
    val now = last ?: return
    if (!isThere && said == null) return
    val text = stringResource(if (now.isRedo) R.string.step_redone else R.string.step_undone, stringResource(now.what))
    Box(
        modifier.zIndex(-1f)
            .graphicsLayer {
                if (isReduced) alpha = grown.value.coerceIn(0f, 1f)
                else translationX = -(size.height + HIDES.toPx()) * (1f - grown.value.coerceIn(0f, 1f))
            }
            .paperBarSurface(RoundedCornerShape(50))
            .layout { measurable, constraints ->
                val whole = measurable.measure(constraints.copy(minWidth = 0))
                val share = if (isReduced) 1f else grown.value.coerceAtLeast(0f)
                val wide = (whole.height + (whole.width - whole.height) * share).roundToInt().coerceIn(0, constraints.maxWidth)
                layout(wide, whole.height) { whole.place((wide - whole.width) / 2, 0) }
            }
            .graphicsLayer { if (!isReduced) alpha = ((grown.value - 0.35f) / 0.5f).coerceIn(0f, 1f) }
    ) {
        AnimatedContent(
            text,
            transitionSpec = {
                (
                    fadeIn(PaperMotion.fade()) togetherWith fadeOut(PaperMotion.fade())
                ).using(SizeTransform(clip = false) { _, _ -> PaperMotion.move() })
            },
            contentAlignment = Alignment.Center, label = "undone"
        ) { words ->
            Text(
                words, style = MaterialTheme.typography.labelLarge, color = PaperPalette.PrimaryInk, maxLines = 1,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
    }
}

internal fun Modifier.repeatsWhileHeld(isOn: Boolean, act: () -> Unit): Modifier = composed {
    val now by rememberUpdatedState(act)
    val scope = rememberCoroutineScope()
    if (!isOn) this else pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var count = 0
            val job: Job = scope.launch {
                delay(REPEAT_AFTER_MS)
                while (true) {
                    repeat(2) { withFrameNanos {} }
                    now()
                    count++
                    delay(if (count < FASTER_AFTER) REPEAT_MS else FASTER_MS)
                }
            }
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (count > 0) event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            } finally {
                job.cancel()
            }
        }
    }
}

private fun Modifier.middleAt(x: Float, y: Float): Modifier = layout { measurable, constraints ->
    val placed = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placed.width, placed.height) {
        placed.place(
            (x - placed.width / 2f).roundToInt().coerceIn(
                0,
                max(constraints.maxWidth - placed.width, 0)
            ), (y - placed.height / 2f).roundToInt().coerceIn(
                0,
                max(constraints.maxHeight - placed.height, 0)
            )
        )
    }
}

@Composable
internal fun BoxScope.BoardOffers(session: SketchSession, onFull: () -> Unit) {
    val offer = session.offer
    var last by remember { mutableStateOf<Offer?>(null) }
    if (offer != null) last = offer
    val shown = last
    val view = session.view
    if (shown != null && view != null) {
        val away = with(LocalDensity.current) { 44.dp.toPx() }
        AnimatedVisibility(
            offer != null,
            Modifier.middleAt(view.screenX(shown.x, session.width).toFloat(), view.screenY(shown.y, session.height).toFloat() - away),
            enter = scaleIn(PaperMotion.menu(), transformOrigin = TransformOrigin(0.5f, 1f)) + fadeIn(PaperMotion.fade()),
            exit = scaleOut(PaperMotion.menuBack(), transformOrigin = TransformOrigin(0.5f, 1f)) + fadeOut(PaperMotion.fade())
        ) {
            PaperButton(onClick = {
                session.offer = null
                if (shown.kind == Offered.Unlock) session.unlock(shown.id) else if (!session.pasteAt(shown.x, shown.y)) onFull()
            }) { Text(stringResource(if (shown.kind == Offered.Unlock) R.string.unlock_item else R.string.paste_drawing)) }
        }
    }
    val degrees = session.degrees
    if (degrees != null) Text(
        stringResource(R.string.degrees, degrees), style = MaterialTheme.typography.labelLarge, color = PaperPalette.PrimaryInk,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp).paperBarSurface(RoundedCornerShape(50)).padding(
            horizontal = 16.dp,
            vertical = 10.dp
        )
    )
}

private class Lost(val x: Float, val y: Float, val angle: Float, val to: Bounds)

private fun lostOf(session: SketchSession, view: SketchView, density: Float): Lost? {
    val shown = view.shown(session.width, session.height)
    val items = session.sketch.items
    if (items.isEmpty() || items.any { it.bounds.touches(shown) && max(it.bounds.width, it.bounds.height) * view.scale > 0.5 }) return null
    val near = items.minBy { item ->
        val b = item.bounds
        max(max(b.left - shown.right, shown.left - b.right), 0.0) + max(max(b.top - shown.bottom, shown.top - b.bottom), 0.0)
    }.bounds
    val dx = near.centerX - view.x
    val dy = near.centerY - view.y
    val wide = session.width / 2 - 40 * density
    val tall = session.height / 2 - 150 * density
    if (wide <= 0 || tall <= 0) return null
    val share = min(
        if (dx == 0.0) Double.MAX_VALUE else wide / abs(dx),
        if (dy == 0.0) Double.MAX_VALUE else tall / abs(dy)
    ).coerceAtMost(1e300)
    return Lost(
        (session.width / 2 + dx * share).toFloat(),
        (session.height / 2 + dy * share).toFloat(),
        (atan2(dy, dx) * 180 / PI).toFloat(),
        near
    )
}

@Composable
internal fun LostArrow(session: SketchSession) {
    val density = LocalDensity.current.density
    var lost by remember { mutableStateOf<Lost?>(null) }
    LaunchedEffect(session) {
        snapshotFlow { if (session.isMoving && lost == null) null else session.view to session.sketch.items }.collectLatest { spot ->
            val found = spot?.first?.let { lostOf(session, it, density) }
            if (found != null && lost == null) delay(LOST_MS)
            lost = found
        }
    }
    val now = lost ?: return
    Box(Modifier.offset { IntOffset((now.x - 24.dp.toPx()).roundToInt(), (now.y - 24.dp.toPx()).roundToInt()) }) {
        PaperRoundButton(
            PaperIcons.MorphBackArrow, stringResource(R.string.to_nearest), { session.flyTo(now.to, density) },
            Modifier.rotate(now.angle + 180f).paperBarSurface(RoundedCornerShape(50))
        )
    }
}

internal fun SketchSession.press(event: KeyEvent, density: Float, onBack: () -> Unit, onFull: () -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown || isViewOnly) return false
    val step = density * (if (event.isShiftPressed) 10 else 1) / (view?.scale ?: return false)
    if (event.key == Key.Escape) {
        onBack()
        return true
    }
    if (typing != null) return false
    if (event.isCtrlPressed) {
        when (event.key) {
            Key.Z -> if (event.isShiftPressed) redo() else undo()
            Key.Y -> redo()
            Key.C -> copyChosen()
            Key.X -> cutChosen()
            Key.V -> if (!paste()) onFull()
            Key.D -> if (!duplicateChosen()) onFull()
            Key.A -> {
                use(SketchTool.Pick)
                chooseAll()
            }
            else -> return false
        }
        return true
    }
    when (event.key) {
        Key.Delete, Key.Backspace -> if (chosen.isEmpty()) return false else deleteChosen()
        Key.DirectionLeft -> if (chosen.isEmpty()) return false else nudge(-step, 0.0)
        Key.DirectionRight -> if (chosen.isEmpty()) return false else nudge(step, 0.0)
        Key.DirectionUp -> if (chosen.isEmpty()) return false else nudge(0.0, -step)
        Key.DirectionDown -> if (chosen.isEmpty()) return false else nudge(0.0, step)
        Key.Plus, Key.Equals, Key.NumPadAdd -> zoomBy(1.25)
        Key.Minus, Key.NumPadSubtract -> zoomBy(0.8)
        Key.Zero, Key.NumPad0 -> showAll(density)
        else -> return false
    }
    return true
}

@Composable
private fun nameOf(item: SketchItem): String {
    val name = when (item) {
        is Ink -> stringResource(if (item.isMarker) R.string.seen_highlight else R.string.seen_line)
        is Arrow -> stringResource(R.string.seen_arrow)
        is Fill -> stringResource(R.string.seen_fill)
        is Photo -> stringResource(R.string.seen_photo)
        is Words -> stringResource(R.string.seen_text, item.text)
        is Shape -> if (item.label.isBlank()) stringResource(R.string.seen_shape) else stringResource(R.string.seen_shape_text, item.label)
    }
    return if (item.isLocked) stringResource(R.string.seen_locked, name) else name
}

@Composable
internal fun BoardReader(session: SketchSession) {
    val context = LocalContext.current
    val isReading = remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    if (!isReading) return
    val view = session.view ?: return
    val density = LocalDensity.current
    val resources = LocalResources.current
    val shown = view.shown(session.width, session.height)
    val rows = session.sketch.items.filter { it.bounds.touches(shown) }.take(MOST_READ)
        .sortedWith(compareBy({ ((it.bounds.top - shown.top) * view.scale / (density.density * 48)).toInt() }, { it.bounds.left }))
    rows.forEach { item ->
        val name = nameOf(item)
        val left = view.screenX(item.bounds.left, session.width).coerceIn(0.0, session.width)
        val top = view.screenY(item.bounds.top, session.height).coerceIn(0.0, session.height)
        val right = view.screenX(item.bounds.right, session.width).coerceIn(0.0, session.width)
        val bottom = view.screenY(item.bounds.bottom, session.height).coerceIn(0.0, session.height)
        Box(
            Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .size(with(density) { max(right - left, 1.0).toFloat().toDp() }, with(density) { max(bottom - top, 1.0).toFloat().toDp() })
                .semantics {
                    contentDescription = name
                    if (!session.isViewOnly && !item.isLocked) customActions = listOf(
                        CustomAccessibilityAction(resources.getString(R.string.choose_tool)) {
                            session.use(SketchTool.Pick)
                            session.choose(item, 1 / view.scale)
                            true
                        },
                        CustomAccessibilityAction(resources.getString(R.string.delete)) {
                            session.commit(SketchEdits.without(session.sketch.items, setOf(item.id)))
                            true
                        },
                        CustomAccessibilityAction(resources.getString(R.string.to_front)) {
                            session.commit(SketchEdits.toFront(session.sketch.items, setOf(item.id)))
                            true
                        }
                    )
                }
        )
    }
}
