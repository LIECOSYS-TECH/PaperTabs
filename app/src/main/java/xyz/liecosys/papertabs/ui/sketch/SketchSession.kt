// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import xyz.liecosys.papertabs.data.sketch.Poured
import xyz.liecosys.papertabs.data.sketch.Fill
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.max
import kotlin.math.min
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Paper
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchClipboard
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.sketch.Words

internal enum class SketchTool { Pen, Highlighter, Bucket, Rubber, Pick, Type }

internal object SketchTools {
    const val THINNEST = 1f
    const val THICKEST = 40f
    const val SMALLEST_RUBBER = 4f
    const val LARGEST_RUBBER = 60f
    const val SMALLEST_TEXT = 10f
    const val LARGEST_TEXT = 90f

    var color by mutableIntStateOf(BLACK_INK)
    var markerColor by mutableIntStateOf(0xFFFBBC04.toInt())
    var bucket by mutableIntStateOf(0xFFD93025.toInt())
    var pen by mutableFloatStateOf(3.5f)
    var marker by mutableFloatStateOf(16f)
    var rubber by mutableFloatStateOf(14f)
    var text by mutableFloatStateOf(20f)
    var dash by mutableStateOf(Dash.Solid)
}

internal class Typing(val id: Long?, val isLabel: Boolean, val x: Double, val y: Double, val size: Double, val color: Int, val before: String) {
    var text by mutableStateOf(before)
}

internal class Carried(val ids: Set<Long>, val change: Change, val arrows: List<SketchItem>)

internal class Trail(val radius: Double) {
    val points = Points()
    var revision by mutableLongStateOf(Long.MAX_VALUE)
}

internal class Spreading(val fill: Fill, val x: Double, val y: Double, val isOver: Boolean)

internal class Dropped(val carried: Carried, val revision: Long)

internal class Points {
    private var store = DoubleArray(256)
    var size = 0
        private set

    fun add(x: Double, y: Double) {
        if (size * 2 == store.size) store = store.copyOf(store.size * 2)
        store[size * 2] = x
        store[size * 2 + 1] = y
        size++
    }

    fun clear() {
        size = 0
    }

    fun x(i: Int) = store[i * 2]
    fun y(i: Int) = store[i * 2 + 1]
    fun part(from: Int, to: Int): DoubleArray = store.copyOfRange(from * 2, to * 2)
    fun all(): DoubleArray = part(0, size)
}

internal interface LivePen {
    val isMarker: Boolean
    fun inks(): List<SketchItem>
}

internal class Morphing(val from: DoubleArray, val to: DoubleArray, val isClosed: Boolean, val hidden: Long, val color: Int, val width: Double)

internal class SketchSession(var key: Long?, start: StoredSketch, val origin: String?, val at: Long? = null) {
    var sketch by mutableStateOf(start.sketch)
        private set
    val saved: Sketch? = if (start.isDraft) start.saved else start.sketch
    val isNew = key == null || (start.isDraft && start.saved == null)
    var hasSnapshot = false
    var drafted: Sketch? = if (start.isDraft) start.sketch else null
    var isSaving by mutableStateOf(false)
    val isViewOnly = start.isPartial
    val isChanged get() = !isViewOnly && sketch !== saved
    private val opened = start
    val shared get() = if (isViewOnly) opened else StoredSketch(sketch, false, null)

    private val past = ArrayDeque<Sketch>()
    private val future = ArrayDeque<Sketch>()
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    var tool by mutableStateOf(SketchTool.Pen)
        private set
    var chosen by mutableStateOf<Set<Long>>(emptySet())
    var view by mutableStateOf<SketchView?>(null)
    var width = 0.0
        private set
    var height = 0.0
        private set
    var flight by mutableStateOf<SketchView?>(null)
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
    var pouring by mutableStateOf<Pair<Double, Double>?>(null)
    var spreading by mutableStateOf<Spreading?>(null)
    var dropper by mutableStateOf<Dropper?>(null)
    var colorAt: (Float, Float) -> Int = { _, _ -> BLACK_INK }
    var revision by mutableLongStateOf(0L)
        private set
    val isMoving get() = isZooming || flight != null
    var draft by mutableStateOf<List<SketchItem>?>(null)
    var carried by mutableStateOf<Carried?>(null)
    var lasso by mutableStateOf<DoubleArray?>(null)
    var rubbing by mutableStateOf<Pair<Float, Float>?>(null)
    var morphing by mutableStateOf<Morphing?>(null)
    var typing by mutableStateOf<Typing?>(null)

    val items: List<SketchItem> get() = draft ?: sketch.items
    val picked: List<SketchItem> by derivedStateOf { chosen.let { ids -> if (ids.isEmpty()) emptyList() else items.filter { it.id in ids } } }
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
            spreading?.let { add(it.fill.id) }
            addAll(wiped)
        }
    }

    fun resize(width: Double, height: Double, density: Float) {
        if (width <= 0.0 || height <= 0.0) return
        this.width = width
        this.height = height
        if (view == null) view = wholeView(density)
    }

    private fun wholeView(density: Float): SketchView {
        val used = sketch.used ?: return SketchView(0.0, 0.0, density.toDouble())
        val fitted = SketchView.fitting(used, width, height - coveredTop - coveredBottom, 24.0 * density, most = density * 2.5 * nearness(used))
        return SketchView(fitted.x, fitted.y - (coveredTop - coveredBottom) / 2 / fitted.scale, fitted.scale)
    }

    private fun nearness(used: Bounds) = max(1.0, 40.0 / max(used.width, used.height))

    fun showAll(density: Float) {
        flight = wholeView(density)
    }

    fun showNormal(density: Float) {
        val now = view ?: return
        flight = SketchView(now.x, now.y, density.toDouble())
    }

    fun poured(done: Poured, x: Double, y: Double) {
        val made = done.made
        if (made != null) spreading = Spreading(made, x, y, isOver(done.items, made))
        commit(done.items)
    }

    fun isOver(items: List<SketchItem>, fill: SketchItem): Boolean = items.takeWhile { it.id != fill.id }
        .any { (it is Fill || it is Photo || (it is Shape && it.fill != 0)) && it.bounds.touches(fill.bounds) }

    fun lookAtTyping(density: Float) {
        val now = typing ?: return
        val from = view ?: return
        val size = now.size * from.scale / density
        val scale = if (size in 12.0..56.0) from.scale else (22.0 * density / now.size).coerceIn(SketchView.FARTHEST, SketchView.CLOSEST)
        val left = from.screenX(now.x, width)
        val top = from.screenY(now.y, height)
        if (scale == from.scale && left in width * 0.05..width * 0.75 && top in height * 0.12..height * 0.42) return
        val atX = if (now.isLabel) width / 2 else left.coerceIn(width * 0.12, width * 0.5)
        flight = SketchView(now.x - (atX - width / 2) / scale, now.y - (height * 0.28 - height / 2) / scale, scale)
    }

    fun use(next: SketchTool) {
        finishTyping()
        dropper = null
        tool = next
        if (next != SketchTool.Pick) chosen = emptySet()
    }

    fun commit(next: Sketch) {
        if (next === sketch || isViewOnly) return
        past.addLast(sketch)
        if (past.size > MOST_STEPS) past.removeFirst()
        future.clear()
        show(next)
    }

    fun commit(items: List<SketchItem>) = commit(sketch.with(items = items))

    fun extend(items: List<SketchItem>) {
        if (!isViewOnly) show(sketch.with(items = items))
    }

    private fun show(next: Sketch) {
        sketch = next
        revision++
        canUndo = past.isNotEmpty()
        canRedo = future.isNotEmpty()
        if (chosen.isNotEmpty()) {
            val ids = next.items.mapTo(HashSet()) { it.id }
            chosen = chosen.filterTo(HashSet()) { it in ids }
        }
    }

    fun undo() {
        pouring = null
        dropLive()
        if (typing != null) finishTyping()
        val last = past.removeLastOrNull() ?: return
        future.addLast(sketch)
        show(last)
    }

    fun redo() {
        pouring = null
        dropLive()
        val next = future.removeLastOrNull() ?: return
        past.addLast(sketch)
        show(next)
    }

    fun dropLive() {
        live = null
        draft = null
        carried = null
        lasso = null
        rubbing = null
        morphing = null
        trail = null
        wiped = emptySet()
        spreading = null
    }

    val isFull: Boolean get() = pointsOf(sketch.items) >= SketchFile.MOST_POINTS || sketch.items.size >= SketchFile.MOST_ITEMS

    private var counted: List<SketchItem>? = null
    private var count = 0

    private fun pointsOf(items: List<SketchItem>): Int {
        if (counted === items) return count
        counted = items
        count = items.sumOf { item -> item.pointCount + item.rubs.sumOf { it.points.size / 2 } }
        return count
    }

    fun deleteChosen() = commit(SketchEdits.without(sketch.items, chosen))

    fun copyChosen() {
        SketchClipboard.items = picked
    }

    fun duplicateChosen() = place(picked, STEP / (view?.scale ?: 1.0), STEP / (view?.scale ?: 1.0))

    fun paste(): Boolean {
        val clip = SketchClipboard.items
        val used = Bounds.of(clip) ?: return true
        val now = view ?: return true
        val shown = now.shown(width, height)
        val fits = used.touches(shown) && max(used.width / shown.width, used.height / shown.height) in 0.02..1.0
        val off = STEP / now.scale
        if (fits) return place(clip, off, off)
        val shrink = min(shown.width / used.width.coerceAtLeast(1e-12), shown.height / used.height.coerceAtLeast(1e-12)) * 0.5
        val size = if (max(used.width / shown.width, used.height / shown.height) in 0.02..1.0) 1.0 else shrink
        val change = Change(used.centerX, used.centerY, now.x, now.y, size, size)
        return place(clip.map { it.changed(change) }, 0.0, 0.0)
    }

    private fun place(added: List<SketchItem>, dx: Double, dy: Double): Boolean {
        if (added.isEmpty()) return true
        if (!hasRoom(added)) return false
        val copies = SketchEdits.copies(added, sketch.nextId, dx, dy)
        use(SketchTool.Pick)
        commit(SketchEdits.settled(sketch.items + copies))
        chosen = copies.mapTo(HashSet()) { it.id }
        return true
    }

    private fun hasRoom(added: List<SketchItem>): Boolean {
        val images = (sketch.items + added).filterIsInstance<Photo>().map { it.image }.distinct()
        return images.sumOf { it.bytes.size.toLong() } <= SketchFile.MOST_IMAGE_BYTES &&
            sketch.items.size + added.size <= SketchFile.MOST_ITEMS && pointsOf(sketch.items) + added.sumOf { it.pointCount } <= SketchFile.MOST_POINTS
    }

    fun addPhoto(image: SketchImage): Boolean {
        val now = view ?: return false
        val shown = now.shown(width, height)
        val scale = min(shown.width / image.width, shown.height / image.height) * 0.6
        val photo = Photo(1, now.x - image.width * scale / 2, now.y - image.height * scale / 2, image.width * scale, image.height * scale, image)
        return place(listOf(photo), 0.0, 0.0)
    }

    private fun change(edit: (SketchItem) -> SketchItem) {
        if (chosen.isEmpty()) return
        commit(SketchEdits.settled(sketch.items.map { if (it.id in chosen) edit(it) else it }))
    }

    fun colorChosen(color: Int) = change { it.colored(color) }

    fun fillChosen(fill: Int, isSolid: Boolean) = change { if (it is Shape) it.filled(fill, isSolid) else it }

    fun dashChosen(dash: Dash) = change { item -> item.lineWidth?.let { item.lined(it, dash) } ?: item }

    fun previewWidth(dp: Float, density: Float) {
        val scale = view?.scale ?: return
        val width = dp * density / scale
        draft = SketchEdits.settled(sketch.items.map { if (it.id in chosen && it.lineWidth != null) it.lined(width, it.lineDash ?: Dash.Solid) else it })
    }

    fun keepDraft() {
        val next = draft ?: return
        draft = null
        commit(next)
    }

    fun usePaper(paper: Paper) {
        if (paper != sketch.paper) commit(sketch.with(paper = paper))
    }

    fun useBoard(color: Int) {
        if (color != sketch.board) commit(sketch.with(board = color))
    }

    fun keepSpot() {
        val now = view ?: return
        if (sketch.spots.size >= SketchFile.MOST_SPOTS) return
        val number = (sketch.spots.maxOfOrNull { it.number } ?: 0) + 1
        commit(sketch.with(spots = sketch.spots + Spot(now.x, now.y, now.scale, number)))
    }

    fun forgetSpot(spot: Spot) = commit(sketch.with(spots = sketch.spots - spot))

    fun fly(spot: Spot) {
        flight = SketchView(spot.x, spot.y, spot.scale)
    }

    fun edit(item: SketchItem) {
        when (item) {
            is Words -> typing = Typing(item.id, false, item.x, item.y, item.size, item.color, item.text)
            is Shape -> {
                val size = if (item.label.isNotBlank() && item.labelSize > 0) item.labelSize else min(item.bounds.height * 0.3, item.bounds.width * 0.14)
                typing = Typing(item.id, true, item.x, item.y, size, item.color, item.label)
            }
            else -> Unit
        }
        chosen = emptySet()
    }

    fun typeAt(x: Double, y: Double, density: Float) {
        val scale = view?.scale ?: return
        val size = SketchTools.text * density / scale
        typing = Typing(null, false, x, y - size * 0.6, size, SketchTools.color, "")
    }

    var measure: (Words, Double) -> Words = { words, _ -> words }

    private fun typed(now: Typing, id: Long): SketchItem? {
        if (now.isLabel) return (sketch.items.firstOrNull { it.id == now.id } as? Shape)?.labelled(now.text.trimEnd(), now.size)
        if (now.text.isBlank()) return null
        val known = sketch.items.firstOrNull { it.id == now.id } as? Words
        val scale = view?.scale ?: 1.0
        val widest = max(known?.wide ?: 0.0, max((width * 0.8) / scale, now.size * 6))
        return measure(Words(id, now.x, now.y, now.text.trimEnd(), now.size, known?.color ?: now.color, widest, 0.0), widest)
    }

    val typedItem: SketchItem? get() = typing?.let { typed(it, it.id ?: TYPED_ID) }

    fun finishTyping() {
        val now = typing ?: return
        typing = null
        if (now.text == now.before) return
        val next = typed(now, now.id ?: sketch.nextId)
        val items = when {
            now.id == null -> if (next == null) return else sketch.items + next
            next == null -> sketch.items.filter { it.id != now.id }
            else -> sketch.items.map { if (it.id == now.id) next else it }
        }
        commit(SketchEdits.settled(items))
    }

    fun carry(change: Change) {
        val ids = chosen
        val all = sketch.items
        val tied = all.filter { it is Arrow && it.id !in ids && (it.from in ids || it.to in ids) }
        val arrows = if (tied.isEmpty()) emptyList() else {
            val needed = tied.flatMapTo(HashSet()) { arrow -> (arrow as Arrow).let { listOf(it.id, it.from, it.to) } }
            SketchEdits.changed(all.filter { it.id in needed }, ids, change).filter { it is Arrow && it.id !in ids }
        }
        carried = Carried(ids, change, arrows)
    }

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
        commit(SketchEdits.changed(sketch.items, done.ids, done.change))
        dropped = Dropped(done, revision)
        carried = null
    }

    companion object {
        const val MOST_STEPS = 200
        const val TYPED_ID = -2L
        private const val STEP = 48.0
    }
}
