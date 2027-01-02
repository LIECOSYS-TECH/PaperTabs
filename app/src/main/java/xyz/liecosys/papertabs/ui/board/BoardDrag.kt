// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemInfo
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.ui.components.DragBin
import xyz.liecosys.papertabs.ui.components.awaitHold
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private val EDGE = 72.dp
private val FASTEST = 900.dp
private const val GIVE = 0.3f
private const val LAYOUT_WITHIN_MS = 400L

internal fun cardBinId(noteId: Long) = "note:$noteId"

internal class CardSpot(val id: Long, val index: Int, val rect: Rect)

internal fun swapTarget(me: CardSpot, place: Rect, others: List<CardSpot>, isList: Boolean, notBack: Long?): Long? {
    if (!isList) return others.firstOrNull { it.id != notBack && it.rect.contains(place.center) }?.id
    val below = others.filter { it.index > me.index && place.bottom > it.rect.center.y }.maxByOrNull { it.index }
    val above = others.filter { it.index < me.index && place.top < it.rect.center.y }.minByOrNull { it.index }
    return (if (place.center.y > me.rect.center.y) below else above)?.id
}

internal fun edgeSpeed(place: Rect, top: Float, bottom: Float, edge: Float): Float {
    val over = top + edge - place.top
    val under = place.bottom - (bottom - edge)
    return when {
        over > 0f && over >= under -> -(over / edge).coerceAtMost(1f)
        under > 0f -> (under / edge).coerceAtMost(1f)
        else -> 0f
    }
}

@Stable
internal class BoardDrag(private val grid: LazyStaggeredGridState, private val scope: CoroutineScope) {
    var heldId by mutableStateOf<Long?>(null)
        private set
    var noteId by mutableStateOf<Long?>(null)
        private set
    var isCarried by mutableStateOf(false)
        private set
    private var place by mutableStateOf(Offset.Zero)
    private val settle = Animatable(Offset.Zero, Offset.VectorConverter)
    private var hasMoved = false
    var travelled = 0f
        private set
    var goesBack = false
        private set
    private var leftIndex = -1
    private var leftAt = 0L
    private var notBack: Long? = null

    var isList = false
    var mates: (Long) -> Set<Long> = { emptySet() }
    var onSwap: (Long, Long) -> Unit = { _, _ -> }
    var onDrop: (Long, Boolean) -> Unit = { _, _ -> }

    val isBusy get() = noteId != null || heldId != null

    private fun slotOf(id: Long): LazyStaggeredGridItemInfo? = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    private fun LazyStaggeredGridItemInfo.spot(id: Long) = CardSpot(id, index, Rect(offset.toOffset(), size.toSize()))

    fun hold(id: Long): Boolean {
        if (isBusy) return false
        heldId = id
        return true
    }

    fun letGo(id: Long) {
        if (heldId == id) heldId = null
    }

    fun start(id: Long): Boolean {
        val slot = slotOf(id) ?: return false
        place = slot.offset.toOffset()
        hasMoved = false
        goesBack = false
        travelled = 0f
        leftIndex = -1
        notBack = null
        noteId = id
        isCarried = true
        return true
    }

    fun moveBy(way: Offset, isOverBin: Boolean = false) {
        place += way
        travelled += way.getDistance()
        if (!isOverBin) swapIfOver()
    }

    fun binned() {
        val id = noteId ?: return
        isCarried = false
        noteId = null
        scope.launch { settle.snapTo(Offset.Zero) }
        onDrop(id, false)
    }

    fun swapIfOver() {
        val id = noteId ?: return
        if (!isCarried) return
        val me = slotOf(id) ?: return
        val now = System.nanoTime() / 1_000_000
        if (me.index == leftIndex && now - leftAt < LAYOUT_WITHIN_MS) return
        leftIndex = -1
        val rect = Rect(place, me.size.toSize())
        val group = mates(id)
        val others = grid.layoutInfo.visibleItemsInfo.mapNotNull { item ->
            (item.key as? Long)?.takeIf { it != id && it in group }?.let { key -> item.spot(key) }
        }
        if (others.none { it.id == notBack && it.rect.contains(rect.center) }) notBack = null
        val target = swapTarget(me.spot(id), rect, others, isList, notBack) ?: return
        leftIndex = me.index
        leftAt = now
        notBack = target
        hasMoved = true
        grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        onSwap(id, target)
    }

    fun offsetOf(id: Long): Offset {
        if (noteId != id) return Offset.Zero
        if (!isCarried) return settle.value
        val slot = slotOf(id) ?: return Offset.Zero
        return shownPlace(id) - slot.offset.toOffset()
    }

    private fun shownPlace(id: Long): Offset {
        val group = mates(id)
        val seen = grid.layoutInfo.visibleItemsInfo
        val mine = seen.filter { it.key in group }
        if (mine.isEmpty()) return place
        val hasFirst = seen.any { it.index == mine.minOf { card -> card.index } - 1 } || mine.minOf { it.index } == 0
        val top = if (hasFirst) mine.minOf { it.offset.y }.toFloat() else Float.NEGATIVE_INFINITY
        return Offset(place.x, if (place.y < top) top + (place.y - top) * GIVE else place.y)
    }

    fun putBack() {
        goesBack = true
        hasMoved = false
        drop()
    }

    fun drop(speed: Offset = Offset.Zero) {
        val id = noteId ?: return
        val from = offsetOf(id)
        val moved = hasMoved
        scope.launch {
            settle.snapTo(from)
            isCarried = false
            onDrop(id, moved)
            settle.animateTo(Offset.Zero, PaperMotion.move(), speed)
            noteId = null
        }
    }

    suspend fun followEdges(edge: Float, fastest: Float) {
        var last = withFrameNanos { it }
        while (isCarried) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            if (DragBin.isOver) continue
            val slot = slotOf(noteId ?: return) ?: continue
            val layout = grid.layoutInfo
            val bottom = (layout.viewportEndOffset - layout.afterContentPadding).toFloat()
            val top = layout.viewportStartOffset.toFloat()
            val way = edgeSpeed(Rect(place, slot.size.toSize()), top, bottom, edge) * fastest * seconds
            val hasRoom =
                if (way > 0f) slot.offset.y - way > top - slot.size.height / 2f else slot.offset.y - way < bottom - slot.size.height / 2f
            if (way != 0f && hasRoom && grid.scrollBy(way) != 0f) swapIfOver()
        }
    }
}

@Composable
internal fun rememberBoardDrag(grid: LazyStaggeredGridState): BoardDrag {
    val scope = rememberCoroutineScope()
    val drag = remember(grid) { BoardDrag(grid, scope) }
    val density = LocalDensity.current
    LaunchedEffect(drag.isCarried) {
        if (drag.isCarried) with(density) { drag.followEdges(EDGE.toPx(), FASTEST.toPx()) }
    }
    return drag
}

@Composable
internal fun BoardDrag.handleFor(noteId: Long, asksFirst: Boolean, onBinned: () -> Unit, onLifted: () -> Unit): Modifier {
    val bin by rememberUpdatedState(onBinned)
    val asks by rememberUpdatedState(asksFirst)
    val coords = remember(noteId) { arrayOfNulls<LayoutCoordinates>(1) }
    return Modifier
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(noteId) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!hold(noteId)) return@awaitEachGesture
                var speed = Offset.Zero
                var isLifted = false
                var isReleased = false
                try {
                    val held = awaitHold(down) ?: return@awaitEachGesture
                    val handle = coords[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
                    if (!start(noteId)) return@awaitEachGesture
                    isLifted = true
                    DragBin.lift(cardBinId(noteId))
                    onLifted()
                    val tracker = VelocityTracker()
                    var last = handle.localToRoot(held)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!handle.isAttached) break
                        val now = handle.localToRoot(change.position)
                        tracker.addPosition(change.uptimeMillis, now)
                        if (!change.pressed) {
                            isReleased = true
                            speed = tracker.calculateVelocity().let { Offset(it.x, it.y) }
                            break
                        }
                        moveBy(now - last, DragBin.move(now))
                        last = now
                    }
                } finally {
                    if (isLifted && asks && isReleased && DragBin.isOver) {
                        DragBin.clear()
                        putBack()
                        bin()
                    } else if (isLifted && DragBin.drop(isReleased) { bin() }) {
                        binned()
                    } else if (isLifted) {
                        drop(speed)
                    }
                    letGo(noteId)
                }
            }
        }
}
