// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.abs
import kotlin.math.max
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Spot

private const val SPOT_NAME = 40

internal fun SketchSession.resize(width: Double, height: Double, density: Float) {
    if (width <= 0.0 || height <= 0.0) return
    this.width = width
    this.height = height
    if (view == null) {
        firstView = wholeView(density)
        view = if (start.isDraft) lastView() ?: firstView else firstView
    }
}

private fun SketchSession.wholeView(density: Float): SketchView {
    val used = sketch.used ?: return SketchView(0.0, 0.0, density.toDouble())
    val fitted = SketchView.fitting(used, width, height - coveredTop - coveredBottom, 24.0 * density, most = density * 2.5 * nearness(used))
    return SketchView(fitted.x, fitted.y - (coveredTop - coveredBottom) / 2 / fitted.scale, fitted.scale)
}

private fun SketchSession.nearness(used: Bounds) = max(1.0, 40.0 / max(used.width, used.height))

private fun SketchSession.lastView() = sketch.spots.firstOrNull { it.isLast }?.let { SketchView(it.x, it.y, it.scale) }

private fun SketchSession.isLike(one: SketchView, other: SketchView) =
    abs(one.scale / other.scale - 1) < 0.01 && max(abs(one.x - other.x), abs(one.y - other.y)) * one.scale < 2

private fun SketchSession.there(to: SketchView) {
    val now = view ?: return
    val back = wayBack
    if (isLike(now, to)) {
        wayBack = null
        if (back != null) flight = Flight(back, isTour = true)
        return
    }
    wayBack = now
    flight = Flight(to, isTour = true)
}

internal fun SketchSession.showAll(density: Float) = there(wholeView(density))

internal fun SketchSession.showNormal(density: Float) {
    val now = view ?: return
    there(SketchView(now.x, now.y, density.toDouble()))
}

private fun SketchSession.useSpots(spots: List<Spot>) {
    if (!isViewOnly) sketch = sketch.with(spots = spots)
}

internal fun SketchSession.keepSpot(): Boolean {
    val now = view ?: return true
    if (sketch.spots.size >= SketchFile.MOST_SPOTS) return false
    val number = (sketch.spots.maxOfOrNull { it.number } ?: 0) + 1
    useSpots(sketch.spots + Spot(now.x, now.y, now.scale, number))
    return true
}

internal fun SketchSession.forgetSpot(spot: Spot): () -> Unit {
    val at = sketch.spots.indexOf(spot)
    useSpots(sketch.spots - spot)
    return { if (spot !in sketch.spots) useSpots(sketch.spots.toMutableList().apply { add(at.coerceIn(0, size), spot) }) }
}

internal fun SketchSession.nameSpot(spot: Spot, name: String) =
    useSpots(sketch.spots.map { if (it === spot) Spot(it.x, it.y, it.scale, it.number, name.trim().take(SPOT_NAME)) else it })

internal fun SketchSession.leavingView(): SketchView? = view?.takeUnless { it == firstView && sketch.spots.any { spot -> spot.isLast } }

internal fun SketchSession.leaveMark() {
    val now = leavingView() ?: return
    val spots = sketch.spots.filterNot { it.isLast }
    if (isViewOnly || sketch.isEmpty || spots.size >= SketchFile.MOST_SPOTS) return
    val known = sketch.spots.firstOrNull { it.isLast }
    if (known != null && known.x == now.x && known.y == now.y && known.scale == now.scale) return
    useSpots(listOf(Spot(now.x, now.y, now.scale, Spot.LAST)) + spots)
}

internal fun SketchSession.fly(spot: Spot) {
    flight = Flight(SketchView(spot.x, spot.y, spot.scale), isTour = true, waitsMs = SHEET_CLOSES_MS)
}

internal fun SketchSession.flyNear(box: Bounds, density: Float) {
    val now = view ?: return
    val shown = now.shown(width, height)
    val fits = box.width <= shown.width * 0.9 && box.height <= shown.height * 0.7
    flight = Flight(
        if (fits) SketchView(box.centerX, box.centerY, now.scale) else SketchView.fitting(
            box,
            width,
            height,
            80.0 * density,
            most = now.scale
        ),
        isQuick = true
    )
}

internal fun SketchSession.flyTo(box: Bounds, density: Float) {
    val fitted = SketchView.fitting(
        box,
        width,
        (height - coveredTop - coveredBottom).coerceAtLeast(height / 4),
        24.0 * density,
        most = max(density * 1.0, view?.scale ?: 1.0)
    )
    flight = Flight(fitted, isTour = true)
}

internal fun SketchSession.zoomBy(factor: Double) {
    view = view?.zoomed(factor, width / 2, height / 2, width, height)
}

internal fun SketchSession.flyTo(x: Double, y: Double) {
    val now = view ?: return
    flight = Flight(SketchView(x, y, now.scale), isTour = true)
}
