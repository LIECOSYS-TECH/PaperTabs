// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.BoardColors
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Fill
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Opening
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Poured
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.Turn
import xyz.liecosys.papertabs.data.sketch.WHITE_INK
import xyz.liecosys.papertabs.data.sketch.Words

private fun prepared(stored: StoredSketch): StoredSketch {
    if (stored.isPartial) return stored
    val sketch = SketchEdits.cutApart(stored.sketch)
    return if (sketch === stored.sketch) stored else StoredSketch(sketch, stored.isDraft, stored.saved, null)
}

internal class SketchSession(var key: Long?, stored: StoredSketch, val origin: String?, val at: Long? = null, place: SketchView? = null) {
    internal val start = prepared(stored).let { made ->
        if (place == null || made.sketch.spots.count { !it.isLast } >= SketchFile.MOST_SPOTS) made else made.sketch.with(
            spots = listOf(Spot(place.x, place.y, place.scale, Spot.LAST)) + made.sketch.spots.filterNot { it.isLast }
        ).let { StoredSketch(it, made.isDraft, made.saved, made.original) }
    }

    internal var firstView: SketchView? = null
    var sketch by mutableStateOf(start.sketch)
    val saved: Sketch? = if (start.isDraft) start.saved else start.sketch
    val isNew = key == null || (start.isDraft && start.saved == null)
    var hasSnapshot = false
    var drafted: Sketch? = if (start.isDraft) start.sketch else null
    var isSaving by mutableStateOf(false)
    val isViewOnly = start.isPartial
    val isChanged get() = !isViewOnly && sketch !== saved
    private val opened = start
    val shared get() = if (isViewOnly) opened else StoredSketch(sketch, false, null)
    private val past = ArrayDeque<Step>()
    private val future = ArrayDeque<Step>()
    var said by mutableStateOf<Said?>(null)

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    var tool by mutableStateOf(SketchTools.last)
        private set

    var home: SketchTool? = null
    private var before = SketchTools.last
    var isAdding by mutableStateOf(false)
    var offer by mutableStateOf<Offer?>(null)
    var under by mutableIntStateOf(0)
    var guides by mutableStateOf<List<GuideLine>>(emptyList())
    var degrees by mutableStateOf<Int?>(null)
    var isDragging by mutableStateOf(false)
    var edgePush by mutableStateOf<Pair<Float, Float>?>(null)
    var glide by mutableStateOf<Pair<Float, Float>?>(null)
    var markerAt by mutableStateOf<Int?>(null)
    var wayBack by mutableStateOf<SketchView?>(null)
    var say: (Int) -> Unit = {}
    private val told = HashSet<Int>()

    fun sayOnce(what: Int) {
        if (told.add(what)) say(what)
    }

    var chosen by mutableStateOf<Set<Long>>(emptySet())
    var view by mutableStateOf<SketchView?>(null)
    var width = 0.0
    var height = 0.0
    var flight by mutableStateOf<Flight?>(null)
    var firstLook: Kept? = null
    var glideTo by mutableStateOf<SketchView?>(null)
    var pinchAt: Pair<Double, Double>? = null
    var lookedAt by mutableStateOf<List<SketchView>>(emptyList())
    var coveredTop = 0.0
    var coveredBottom = 0.0
    var live by mutableStateOf<LivePen?>(null)
    var liveSteps by mutableIntStateOf(0)
    var trail by mutableStateOf<Trail?>(null)
    var trails by mutableStateOf<List<Trail>>(emptyList())
    var trailSteps by mutableIntStateOf(0)
    var wiped by mutableStateOf<Set<Long>>(emptySet())
    var isZooming by mutableStateOf(false)
    var dropped by mutableStateOf<Dropped?>(null)
    var pours by mutableStateOf<List<Pour>>(emptyList())
    var opening by mutableStateOf<Opening?>(null)
    var running: SketchTouch? = null
    var film: () -> Shown? = { null }
    var crossing by mutableStateOf<Crossing?>(null)
    var chipAt: Pair<Float, Float>? = null
    val isBusy get() = pours.isNotEmpty() || live != null || trail != null || carried != null || wiped.isNotEmpty()
    var spreading by mutableStateOf<Spreading?>(null)
    var dropper by mutableStateOf<Dropper?>(null)
    var colorAt: (Float, Float) -> Int = { _, _ -> BLACK_INK }

    var revision by mutableLongStateOf(0L)
        private set

    val isMoving get() = isZooming || glide != null || (flight != null && crossing == null)
    var draft by mutableStateOf<List<SketchItem>?>(null)
    var carried by mutableStateOf<Carried?>(null)
    var lasso by mutableStateOf<DoubleArray?>(null)
    var rubbing by mutableStateOf<Pair<Float, Float>?>(null)
    var morphing by mutableStateOf<Morphing?>(null)
    var typing by mutableStateOf<Typing?>(null)
    val items: List<SketchItem> get() = draft ?: sketch.items
    val picked: List<SketchItem> by derivedStateOf {
        chosen.let { ids -> if (ids.isEmpty()) emptyList() else items.filter { it.id in ids } }
    }

    val liftedIds: Set<Long> by derivedStateOf {
        buildSet {
            carried?.let { held ->
                addAll(held.ids)
                held.arrows.forEach { add(it.id) }
            }
            draft?.let { next ->
                val known = sketch.items
                next.forEachIndexed { index, item -> if (known.getOrNull(index) !== item) add(item.id) }
            }
            typing?.id?.let { add(it) }
            addAll(wiped)
        }
    }

    fun poured(done: Poured, x: Double, y: Double, sweep: Sweep? = null) {
        if (done.items === sketch.items) return
        val isMore = sweep != null && sweep.isBegun && sketch === sweep.made
        reveal(x, y, done.changed) { if (isMore) extend(done.items) else commit(done.items) }
        sweep?.isBegun = true
        sweep?.made = sketch
    }

    internal inline fun reveal(x: Double, y: Double, reach: Bounds?, change: () -> Unit) {
        val old = sketch
        val from = film()?.takeIf { it.items === old.items && it.lifted.isEmpty() }
        change()
        if (from != null && sketch !== old) spreading = Spreading(x, y, reach, old, from, revision)
    }

    private fun stopsWork(): Boolean {
        val touch = running?.takeIf { it.isMarking }
        if (touch != null) {
            running = null
            touch.cancel()
            return true
        }
        if (pours.isEmpty()) return false
        pours = emptyList()
        return true
    }

    fun isOver(items: List<SketchItem>, fill: SketchItem): Boolean = items.takeWhile { it.id != fill.id }
        .any { (it is Fill || it is Photo || (it is Shape && it.fill != 0)) && it.bounds.touches(fill.bounds) }

    fun use(next: SketchTool) {
        home = null
        finishTyping()
        dropper = null
        pours = emptyList()
        offer = null
        if (tool != next) before = tool
        tool = next
        isAdding = false
        if (next == SketchTool.Pen || next == SketchTool.Highlighter) SketchTools.last = next
        if (next != SketchTool.Pick) chosen = emptySet()
    }

    fun useBefore() = use(before)

    var seenBoard = WHITE_INK
    var seeking by mutableStateOf<Seeking?>(null)

    fun choose(item: SketchItem, pixel: Double, kept: Set<Long> = emptySet()) {
        val all = items
        if (all.size <= AT_ONCE) {
            chosen = kept + SketchEdits.chosenBy(all, item, pixel)
            return
        }
        chosen = kept + item.id
        seeking = Seeking(item, all, pixel, chosen)
    }

    fun pickUp(ids: Set<Long>) {
        if (tool != SketchTool.Pick) {
            home = tool
            finishTyping()
            tool = SketchTool.Pick
        }
        isAdding = false
        chosen = ids
    }

    fun letGo() {
        chosen = emptySet()
        settleHome()
    }

    internal fun settleHome() {
        isAdding = false
        val back = home ?: return
        if (typing != null) return
        home = null
        tool = back
    }

    private fun changeOf(old: Sketch, next: Sketch): Pair<Int, Bounds?> {
        if (old.items === next.items || old.board != next.board) return R.string.step_board to null
        val known = old.items.associateBy { it.id }
        val now = next.items.associateBy { it.id }
        val added = next.items.filter { it.id !in known }
        val gone = old.items.filter { it.id !in now }
        val changed = next.items.filter { item -> known[item.id].let { it != null && it !== item } }
        val where = Bounds.of(added + gone + changed)
        val isCut = (gone + changed).any { it is Ink } && added.all { it is Ink } && changed.any { item ->
            item is Ink && (known[item.id] as? Ink)?.let { it.points.size > item.points.size && it.color == item.color } == true
        }
        val what = when {
            isCut || changed.any { item -> item.rubs.size > known.getValue(item.id).rubs.size } -> R.string.step_erase
            added.isNotEmpty() && gone.isEmpty() -> when (added.map { it::class }.distinct().singleOrNull()) {
                Ink::class -> R.string.step_line
                Fill::class -> R.string.step_fill
                Shape::class, Arrow::class -> R.string.step_shape
                Words::class -> R.string.step_text
                Photo::class -> R.string.step_photo
                else -> R.string.step_copy
            }
            gone.isNotEmpty() -> R.string.step_delete
            changed.isEmpty() -> R.string.step_order
            changed.any { item -> textOf(item) != textOf(known.getValue(item.id)) } -> R.string.step_text
            changed.any { it.isLocked != known.getValue(it.id).isLocked } -> R.string.step_lock
            changed.any { it.extra.group != known.getValue(it.id).extra.group } -> R.string.step_group
            changed.all { isAtSamePlace(it, known.getValue(it.id)) } -> R.string.step_look
            else -> R.string.step_move
        }
        return what to where?.joined(Bounds.of(changed.map { known.getValue(it.id) }) ?: where)
    }

    private fun textOf(item: SketchItem) = if (item is Words) item.text else (item as? Shape)?.label.orEmpty()

    private fun isAtSamePlace(one: SketchItem, other: SketchItem): Boolean {
        val a = one.bounds
        val b = other.bounds
        val near = (a.width + a.height) * 1e-6
        val isStill = abs(a.left - b.left) + abs(a.top - b.top) + abs(a.right - b.right) + abs(a.bottom - b.bottom) <= near &&
            one.extra.angle == other.extra.angle
        return isStill && (
            one !is Ink || other !is Ink || abs(one.points[0] - other.points[0]) + abs(one.points[1] - other.points[1]) <= near
        )
    }

    fun commit(next: Sketch) {
        if (next === sketch || isViewOnly) return
        val (what, where) = changeOf(sketch, next)
        past.addLast(stepTo(next, what, where))
        future.clear()
        fitSteps()
        show(next)
        if (!isNearlyFull && pointsOf(next.items) > SketchFile.MOST_POINTS * NEARLY || next.items.size > SketchFile.MOST_ITEMS * NEARLY) {
            isNearlyFull = true
            sayOnce(R.string.board_nearly_full)
        }
    }

    private var isNearlyFull = false

    fun commit(items: List<SketchItem>) = commit(sketch.with(items = items))

    fun extend(items: List<SketchItem>) {
        if (!isViewOnly) show(sketch.with(items = items))
    }

    private fun leftBehind(from: List<SketchItem>, to: List<SketchItem>): List<SketchItem> {
        if (from === to) return emptyList()
        val stay = Collections.newSetFromMap(IdentityHashMap<SketchItem, Boolean>(to.size * 2)).also { it.addAll(to) }
        return from.filter { it !in stay }
    }

    private fun stepTo(next: Sketch, what: Int, where: Bounds?) =
        Step(
            sketch,
            what,
            where,
            leftBehind(sketch.items, next.items).sumOf { item -> item.pointCount + item.rubs.sumOf { it.points.size / 2 }.toLong() }
        )

    private fun fitSteps() {
        val most = Runtime.getRuntime().maxMemory() / STEPS_PART / POINT_BYTES / if (isShort) 4 else 1
        while (past.size > MOST_STEPS || (past.size > LEAST_STEPS && past.sumOf { it.cost } > most)) past.removeFirst()
    }

    internal fun roomy(act: () -> Unit) {
        try {
            act()
        } catch (_: OutOfMemoryError) {
            past.clear()
            future.clear()
            carried = null
            draft = null
            canUndo = false
            canRedo = false
            PhoneMemory.giveBack()
            try {
                act()
            } catch (_: OutOfMemoryError) {
                say(R.string.drawing_low_memory)
            }
        }
    }

    @Volatile
    var isShort = false

    private fun show(next: Sketch) {
        leftBehind(sketch.items, next.items).forEach(SketchItem::forget)
        sketch = next
        spreading = null
        revision++
        canUndo = past.isNotEmpty()
        canRedo = future.isNotEmpty()
        if (chosen.isNotEmpty()) {
            val ids = next.items.mapNotNullTo(HashSet()) { item -> item.id.takeUnless { item.isLocked } }
            chosen = chosen.filterTo(HashSet()) { it in ids }
            if (chosen.isEmpty()) settleHome()
        }
    }

    private fun withSpots(old: Sketch) = if (old.spots === sketch.spots) old else old.with(spots = sketch.spots)

    fun placeOf(isRedo: Boolean): Bounds? =
        if (pours.isNotEmpty() || running?.isMarking == true || typing != null) null else (if (isRedo) future else past).lastOrNull()?.where

    fun undo() {
        if (stopsWork() || typing?.stepBack() == true) return
        dropLive()
        if (typing != null) finishTyping()
        val last = past.removeLastOrNull() ?: return
        future.addLast(stepTo(last.sketch, last.what, last.where))
        show(withSpots(last.sketch))
        said = Said(last.what, isRedo = false)
    }

    fun redo() {
        if (stopsWork()) return
        dropLive()
        val next = future.removeLastOrNull() ?: return
        past.addLast(stepTo(next.sketch, next.what, next.where))
        show(withSpots(next.sketch))
        said = Said(next.what, isRedo = true)
    }

    fun dropLive() {
        live = null
        draft = null
        carried = null
        lasso = null
        rubbing = null
        morphing = null
        guides = emptyList()
        degrees = null
        isDragging = false
        edgePush = null
        markerAt = null
        trail = null
        wiped = emptySet()
        spreading = null
    }

    val isFull: Boolean get() = pointsOf(sketch.items) >= SketchFile.MOST_POINTS || sketch.items.size >= SketchFile.MOST_ITEMS
    private var counted: List<SketchItem>? = null
    private var count = 0

    internal fun pointsOf(items: List<SketchItem>): Int {
        if (counted === items) return count
        counted = items
        count = items.sumOf { item -> item.pointCount + item.rubs.sumOf { it.points.size / 2 } }
        return count
    }

    val isOverfull: Boolean get() = pointsOf(sketch.items) >= SketchFile.MOST_POINTS * OVERFULL

    fun usePaper(paper: Paper) {
        if (paper != sketch.paper) revealBoard(null) { commit(sketch.with(paper = paper)) }
    }

    private inline fun revealBoard(at: Pair<Double, Double>?, change: () -> Unit) {
        val now = view
        val chip = chipAt
        val from = at ?: if (now == null) 0.0 to 0.0 else {
            now.worldX(chip?.first?.toDouble() ?: (width / 2), width) to now.worldY(chip?.second?.toDouble() ?: height, height)
        }
        reveal(from.first, from.second, null, change)
    }

    fun useBoard(color: Int, at: Pair<Double, Double>? = null) {
        if (color != sketch.board) revealBoard(at) { commit(BoardColors.with(sketch, color)) }
    }

    var waitingStep: (() -> Unit)? = null
    var lastTap = 0L
    var lastTapTime = 0L
    var measure: (Words, Double) -> Words = { words, _ -> words }
    val typedItem: SketchItem? get() = typing?.let { typed(it, it.id ?: TYPED_ID) }

    fun carry(change: Change, turn: Turn? = null) {
        val ids = chosen
        val all = sketch.items
        val tied = all.filter { it is Arrow && it.id !in ids && (it.from in ids || it.to in ids) }
        val arrows = if (tied.isEmpty()) emptyList() else {
            val needed = tied.flatMapTo(HashSet()) { arrow -> (arrow as Arrow).let { listOf(it.id, it.from, it.to) } }
            moved(all.filter { it.id in needed }, ids, change, turn).filter { it is Arrow && it.id !in ids }
        }
        carried = Carried(ids, change, arrows, turn)
    }

    private fun moved(items: List<SketchItem>, ids: Set<Long>, change: Change, turn: Turn?) =
        if (turn == null) SketchEdits.changed(items, ids, change) else SketchEdits.arranged(items, { it.turned(turn) }, ids)

    fun endTrail() {
        val done = trail ?: return
        trail = null
        val next = SketchEdits.rubbed(sketch.items, done.points.all(), done.radius)
        if (next === sketch.items) return
        commit(next)
        done.revision = revision
        trails = trails + done
    }

    fun filmed(upTo: Long) {
        if (trails.any { it.revision <= upTo }) trails = trails.filter { it.revision > upTo }
        if ((dropped?.revision ?: Long.MAX_VALUE) <= upTo) dropped = null
    }

    fun dropCarried() {
        val done = carried ?: return
        roomy { commit(moved(sketch.items, done.ids, done.change, done.turn)) }
        dropped = Dropped(done, revision)
        carried = null
    }

    companion object {
        const val MOST_STEPS = 200
        private const val LEAST_STEPS = 3
        private const val STEPS_PART = 6
        private const val POINT_BYTES = 24
        const val TYPED_ID = -2L
        private const val AT_ONCE = 600
        private const val NEARLY = 0.9
        private const val OVERFULL = 1.1
    }
}
