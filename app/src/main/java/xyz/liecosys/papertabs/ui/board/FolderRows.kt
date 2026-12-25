// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val STORED_WITHIN_MS = 2_500L

internal class RowMoves(val hold: Modifier, val up: (() -> Unit)?, val down: (() -> Unit)?)

@Stable
private class RowOrder(
    private val ids: List<Long>,
    private val heights: Map<Long, Int>,
    private val gap: Float,
    private val scope: CoroutineScope,
    private val onArranged: (List<Long>) -> Unit
) {
    var movingId by mutableStateOf<Long?>(null)
        private set
    var isHeld by mutableStateOf(false)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var target by mutableIntStateOf(0)

    private fun room(index: Int) = (heights[ids[index]] ?: 0) + gap

    private fun wayTo(from: Int, to: Int): Float =
        if (to > from) (from + 1..to).sumOf { room(it).toDouble() }.toFloat() else -(to until from).sumOf { room(it).toDouble() }.toFloat()

    fun shiftOf(id: Long): Float {
        val moving = movingId ?: return 0f
        val from = ids.indexOf(moving)
        return when (ids.indexOf(id)) {
            in from + 1..target -> -room(from)
            in target until from -> room(from)
            else -> 0f
        }
    }

    fun start(id: Long): Boolean {
        if (movingId != null || ids.size < 2) return false
        target = ids.indexOf(id)
        movingId = id
        isHeld = true
        return true
    }

    fun dragBy(delta: Float): Boolean {
        val from = ids.indexOf(movingId ?: return false)
        offset += delta
        val nearest = ids.indices.minBy { abs(wayTo(from, it) - offset) }
        if (nearest == target) return false
        target = nearest
        return true
    }

    fun drop() {
        val id = movingId ?: return
        isHeld = false
        val from = ids.indexOf(id)
        val to = target
        scope.launch {
            settle(wayTo(from, to))
            if (to != from) {
                onArranged(ids.toMutableList().apply { add(to, removeAt(from)) })
                delay(STORED_WITHIN_MS)
                target = from
                settle(0f)
            }
            movingId = null
        }
    }

    private suspend fun settle(at: Float) = animate(offset, at, animationSpec = PaperMotion.move()) { value, _ -> offset = value }

    fun step(id: Long, by: Int) {
        if (!start(id)) return
        target += by
        drop()
    }
}

@Composable
internal fun FolderRows(
    folders: List<FolderEntity>,
    gap: Dp,
    onArranged: (List<Long>) -> Unit,
    onHeldStill: (Long) -> Unit,
    row: @Composable (FolderEntity, RowMoves) -> Unit
) {
    if (folders.isEmpty()) return
    val ids = folders.map { it.id }
    val heights = remember { HashMap<Long, Int>() }
    val scope = rememberCoroutineScope()
    val arranged by rememberUpdatedState(onArranged)
    val heldStill by rememberUpdatedState(onHeldStill)
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val order = remember(ids, gapPx) { RowOrder(ids, heights, gapPx, scope) { arranged(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        folders.forEachIndexed { index, folder ->
            key(folder.id) {
                val isMoving = order.movingId == folder.id
                val shift by animateFloatAsState(
                    targetValue = order.shiftOf(folder.id),
                    animationSpec = if (order.movingId == null) snap() else PaperMotion.move(),
                    label = "rowShift"
                )
                val scale by animateFloatAsState(if (isMoving && order.isHeld) 1.03f else 1f, PaperMotion.move(), label = "rowScale")
                Box(
                    modifier = Modifier
                        .zIndex(if (isMoving) 1f else 0f)
                        .onSizeChanged { heights[folder.id] = it.height }
                        .graphicsLayer {
                            translationY = if (isMoving) order.offset else if (order.movingId != null) shift else 0f
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    row(
                        folder,
                        RowMoves(
                            hold = Modifier.holdToMove(folder.id, order) { heldStill(folder.id) },
                            up = { order.step(folder.id, -1) }.takeIf { index > 0 },
                            down = { order.step(folder.id, 1) }.takeIf { index < folders.lastIndex }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.holdToMove(id: Long, order: RowOrder, onHeldStill: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val heldStill by rememberUpdatedState(onHeldStill)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun tick(type: HapticFeedbackType) {
        if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(type)
    }
    return onGloballyPositioned { place[0] = it }.pointerInput(id, order) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitHold(down) ?: return@awaitEachGesture
            val row = place[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
            tick(HapticFeedbackType.LongPress)
            val canMove = order.start(id)
            var last = row.localToRoot(held).y
            var way = 0f
            var isOver = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val now = if (row.isAttached) row.localToRoot(change.position).y else last
                    change.consume()
                    if (!change.pressed) {
                        isOver = true
                        break
                    }
                    way += abs(now - last)
                    if (canMove && order.dragBy(now - last)) tick(HapticFeedbackType.TextHandleMove)
                    last = now
                }
            } finally {
                if (canMove) order.drop()
                if (isOver && way < viewConfiguration.touchSlop) heldStill()
            }
        }
    }
}
