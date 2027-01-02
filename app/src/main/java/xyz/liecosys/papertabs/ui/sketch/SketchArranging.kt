// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.max
import kotlin.math.min
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchClipboard
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Turn

private const val STEP = 48.0

internal fun SketchSession.deleteChosen() = commit(SketchEdits.without(sketch.items, chosen))

internal fun SketchSession.cutChosen() {
    copyChosen()
    deleteChosen()
}

internal fun SketchSession.clear() {
    val kept = sketch.items.filter { it.isLocked }
    if (kept.size != sketch.items.size) commit(SketchEdits.settled(kept))
}

internal fun SketchSession.chooseAll() {
    chosen = sketch.items.filterNot { it.isLocked }.mapTo(HashSet()) { it.id }
}

internal fun SketchSession.addInk(ink: Ink) {
    val items = sketch.items
    val at = if (ink.isMarker) SketchEdits.markerPlace(items, ink) else items.size
    commit(items.take(at) + ink + items.drop(at))
}

internal fun SketchSession.orderedAs(edit: (List<SketchItem>, Set<Long>) -> List<SketchItem>): List<SketchItem>? {
    val next = edit(sketch.items, chosen)
    return next.takeIf { it.size == sketch.items.size && it.indices.any { i -> it[i] !== sketch.items[i] } }
}

internal fun SketchSession.turnChosen(angle: Double) {
    val box = Bounds.of(picked) ?: return
    val turn = Turn(box.centerX, box.centerY, angle)
    roomy { commit(SketchEdits.arranged(sketch.items, { it.turned(turn) }, chosen)) }
}

internal fun SketchSession.flipChosen(isAcross: Boolean) {
    val box = Bounds.of(picked) ?: return
    roomy { commit(SketchEdits.arranged(sketch.items, { it.flipped(if (isAcross) box.centerX else box.centerY, isAcross) }, chosen)) }
}

internal fun SketchSession.groupChosen() {
    val group = if (picked.map { it.extra.group }.distinct().singleOrNull()?.let { it != 0L } == true) 0L else sketch.nextGroup
    commit(sketch.items.map { if (it.id in chosen) it.with(it.extra.copy(group = group)) else it })
}

internal fun SketchSession.lockChosen(isAtBack: Boolean = false) {
    val ids = chosen
    val items = if (isAtBack) SketchEdits.toBack(sketch.items, ids) else sketch.items
    commit(items.map { if (it.id in ids) it.with(it.extra.copy(isLocked = true)) else it })
}

internal fun SketchSession.unlock(id: Long) {
    commit(sketch.items.map { if (it.id == id) it.with(it.extra.copy(isLocked = false)) else it })
    chosen = setOf(id)
}

internal fun SketchSession.nudge(dx: Double, dy: Double) = roomy { commit(SketchEdits.changed(sketch.items, chosen, Change.move(dx, dy))) }

internal fun SketchSession.strengthChosen(strength: Int) {
    draft = sketch.items.map { if (it.id in chosen && it is Photo) it.with(it.extra.copy(strength = strength)) else it }
}

internal fun SketchSession.replacePhoto(photo: Photo, image: SketchImage) {
    val now = sketch.items.firstOrNull { it.id == photo.id } as? Photo ?: return
    val dot = now.wide / now.image.width
    val wide = image.width * dot
    val tall = image.height * dot
    commit(
        sketch.items.map {
            if (it.id == now.id) now.copy(
                x = now.middleX - wide / 2,
                y = now.middleY - tall / 2,
                wide = wide,
                tall = tall,
                image = image
            ) else it
        }
    )
}

internal fun SketchSession.pasteAt(x: Double, y: Double): Boolean {
    val used = Bounds.of(SketchClipboard.items) ?: return true
    return place(SketchClipboard.items, x - used.centerX, y - used.centerY)
}

internal fun SketchSession.copyChosen() {
    SketchClipboard.items = picked
}

internal fun SketchSession.duplicateChosen() = place(picked, STEP / (view?.scale ?: 1.0), STEP / (view?.scale ?: 1.0))

internal fun SketchSession.paste(): Boolean {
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

internal fun SketchSession.place(added: List<SketchItem>, dx: Double, dy: Double): Boolean {
    if (added.isEmpty()) return true
    if (!hasRoom(added)) return false
    roomy {
        val copies = SketchEdits.copies(added, sketch.nextId, dx, dy, sketch.nextGroup)
        use(SketchTool.Pick)
        commit(SketchEdits.settled(sketch.items + copies))
        chosen = copies.mapTo(HashSet()) { it.id }
    }
    return true
}

private fun SketchSession.hasRoom(added: List<SketchItem>): Boolean {
    val images = (sketch.items + added).filterIsInstance<Photo>().map { it.image }.distinct()
    return images.sumOf { it.bytes.size.toLong() } <= SketchFile.MOST_IMAGE_BYTES &&
        sketch.items.size + added.size <= SketchFile.MOST_ITEMS &&
            pointsOf(sketch.items) + added.sumOf { it.pointCount } <= SketchFile.MOST_POINTS
}

internal fun SketchSession.addPhoto(image: SketchImage): Boolean {
    val now = view ?: return false
    val shown = now.shown(width, height)
    val scale = min(shown.width / image.width, shown.height / image.height) * 0.6
    val photo = Photo(
        1,
        now.x - image.width * scale / 2,
        now.y - image.height * scale / 2,
        image.width * scale,
        image.height * scale,
        image
    )
    return place(listOf(photo), 0.0, 0.0)
}

internal fun SketchSession.change(edit: (SketchItem) -> SketchItem) {
    if (chosen.isEmpty()) return
    roomy { commit(SketchEdits.settled(sketch.items.map { if (it.id in chosen) edit(it) else it })) }
}

private fun SketchSession.shownChange(edit: (SketchItem) -> SketchItem) {
    val box = Bounds.of(picked) ?: return
    reveal(box.centerX, box.centerY, box) { change(edit) }
}

internal fun SketchSession.colorChosen(color: Int) = shownChange { it.colored(color) }

internal fun SketchSession.fillChosen(fill: Int, isSolid: Boolean) = shownChange { if (it is Shape) it.filled(fill, isSolid) else it }

internal fun SketchSession.dashChosen(dash: Dash) = change { item -> item.lineWidth?.let { item.lined(it, dash) } ?: item }

internal fun SketchSession.previewWidth(dp: Float, density: Float) {
    val scale = view?.scale ?: return
    val width = dp * density / scale
    draft = SketchEdits.settled(
        sketch.items.map { if (it.id in chosen && it.lineWidth != null) it.lined(width, it.lineDash ?: Dash.Solid) else it }
    )
}

internal fun SketchSession.keepDraft() {
    val next = draft ?: return
    draft = null
    commit(next)
}
