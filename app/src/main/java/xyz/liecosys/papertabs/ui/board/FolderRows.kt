// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.ui.components.DragBin
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.components.binnable
import xyz.liecosys.papertabs.ui.components.rememberFeel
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
        if (movingId != null || id !in ids) return false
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

    fun putBack() {
        movingId?.let { target = ids.indexOf(it) }
        drop()
    }

    private suspend fun settle(at: Float) = animate(offset, at, animationSpec = PaperMotion.move()) { value, _ -> offset = value }

    fun step(id: Long, by: Int) {
        if (!start(id)) return
        target += by
        drop()
    }
}

private class ShownRow(val folder: FolderEntity, val isThere: MutableTransitionState<Boolean>)

@Composable
private fun rememberRows(folders: List<FolderEntity>): List<ShownRow> {
    val states = remember { HashMap<Long, MutableTransitionState<Boolean>>() }
    val before = remember { arrayOf(emptyList<FolderEntity>()) }
    val isFirst = remember { booleanArrayOf(true) }
    val there = folders.mapTo(HashSet()) { it.id }
    val shown = folders.toMutableList()
    before[0].forEachIndexed { index, old ->
        if (old.id in there) return@forEachIndexed
        val state = states[old.id] ?: return@forEachIndexed
        if (state.isIdle && !state.currentState) states.remove(old.id) else shown.add(index.coerceAtMost(shown.size), old)
    }
    val rows = shown.map { folder ->
        val state = states.getOrPut(folder.id) { MutableTransitionState(isFirst[0]) }
        state.targetState = folder.id in there
        ShownRow(folder, state)
    }
    before[0] = shown
    isFirst[0] = false
    return rows
}

@Composable
internal fun FolderRows(
    folders: List<FolderEntity>,
    gap: Dp,
    onArranged: (List<Long>) -> Unit,
    onHeldStill: (Long) -> Unit,
    onBinned: (Long) -> Unit,
    row: @Composable (FolderEntity, RowMoves) -> Unit
) {
    val ids = folders.map { it.id }
    val rows = rememberRows(folders)
    if (rows.isEmpty()) return
    val heights = remember { HashMap<Long, Int>() }
    val scope = rememberCoroutineScope()
    val arranged by rememberUpdatedState(onArranged)
    val heldStill by rememberUpdatedState(onHeldStill)
    val binned by rememberUpdatedState(onBinned)
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val order = remember(ids, gapPx) { RowOrder(ids, heights, gapPx, scope) { arranged(it) } }
    Column {
        rows.forEach { entry ->
            val folder = entry.folder
            val index = ids.indexOf(folder.id)
            key(folder.id) {
                AnimatedVisibility(
                    visibleState = entry.isThere,
                    modifier = Modifier.zIndex(if (order.movingId == folder.id) 1f else 0f),
                    enter = expandVertically(PaperMotion.list()) + fadeIn(PaperMotion.fade()),
                    exit = shrinkVertically(PaperMotion.list()) + fadeOut(PaperMotion.fade())
                ) {
                    val isMoving = order.movingId == folder.id
                    val shift by animateFloatAsState(
                        targetValue = order.shiftOf(folder.id),
                        animationSpec = if (order.movingId == null) snap() else PaperMotion.move(),
                        label = "rowShift"
                    )
                    val scale by animateFloatAsState(if (isMoving && order.isHeld) 1.03f else 1f, PaperMotion.move(), label = "rowScale")
                    Box(
                        modifier = Modifier
                            .padding(top = if (folder.id == rows.first().folder.id) 0.dp else gap)
                            .onSizeChanged { heights[folder.id] = it.height }
                            .graphicsLayer {
                                translationY = if (isMoving) order.offset else if (order.movingId != null) shift else 0f
                                scaleX = scale
                                scaleY = scale
                            }
                            .binnable("folder:${folder.id}")
                    ) {
                        row(
                            folder,
                            RowMoves(
                                hold = Modifier.holdToMove(folder.id, order, { binned(folder.id) }) { heldStill(folder.id) },
                                up = { order.step(folder.id, -1) }.takeIf { index > 0 },
                                down = { order.step(folder.id, 1) }.takeIf { index in 0 until folders.lastIndex }
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.holdToMove(id: Long, order: RowOrder, onBinned: () -> Unit, onHeldStill: () -> Unit): Modifier {
    val binned by rememberUpdatedState(onBinned)
    val feel = rememberFeel()
    val heldStill by rememberUpdatedState(onHeldStill)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun tick(type: HapticFeedbackType) {
        feel(type)
    }
    return onGloballyPositioned { place[0] = it }.pointerInput(id, order) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitHold(down) ?: return@awaitEachGesture
            val row = place[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
            tick(HapticFeedbackType.LongPress)
            val canMove = order.start(id)
            if (canMove) DragBin.lift("folder:$id")
            var last = row.localToRoot(held).y
            var way = 0f
            var isOver = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val at = if (row.isAttached) row.localToRoot(change.position) else null
                    val now = at?.y ?: last
                    change.consume()
                    if (!change.pressed) {
                        isOver = true
                        break
                    }
                    way += abs(now - last)
                    val isOverBin = canMove && at != null && DragBin.move(at)
                    if (canMove && order.dragBy(now - last) && !isOverBin) tick(HapticFeedbackType.SegmentFrequentTick)
                    last = now
                }
            } finally {
                if (canMove) {
                    if (DragBin.drop(isOver) { binned() }) order.putBack() else order.drop()
                }
                if (canMove && way >= viewConfiguration.touchSlop) tick(HapticFeedbackType.GestureEnd)
                if (isOver && way < viewConfiguration.touchSlop) heldStill()
            }
        }
    }
}
