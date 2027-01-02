// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import xyz.liecosys.papertabs.data.sketch.Arrow
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Change
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Turn
import xyz.liecosys.papertabs.data.sketch.Words

internal const val PICK_ROOM = 72

internal enum class Handle { TopLeft, TopRight, BottomLeft, BottomRight, Start, End, Bend, Turn, Wide }

internal fun pickBox(items: List<SketchItem>, least: Double): Bounds? {
    val box = Bounds.of(items) ?: return null
    val x = max((least - box.width) / 2, 0.0)
    val y = max((least - box.height) / 2, 0.0)
    return Bounds(box.left - x, box.top - y, box.right + x, box.bottom + y)
}

internal class PickFrame(val left: Double, val top: Double, val right: Double, val bottom: Double, val handles: List<Pair<Handle, Offset>>)

private const val FRAME_MARGIN = 24
private const val TURN_AWAY = 36

internal fun frameOf(session: SketchSession, items: List<SketchItem>, density: Float, by: Change? = null): PickFrame? {
    val view = session.view ?: return null
    fun at(x: Double, y: Double) = Offset(
        view.screenX(by?.x(x) ?: x, session.width).toFloat().coerceIn(-1e6f, 1e6f), view.screenY(
            by?.y(y) ?: y,
            session.height
        ).toFloat().coerceIn(-1e6f, 1e6f)
    )
    val only = items.singleOrNull()
    if (only is Arrow) {
        val handles = listOf(
            Handle.Start to at(only.x1, only.y1),
            Handle.End to at(only.x2, only.y2),
            Handle.Bend to at(only.middleX, only.middleY)
        )
        return PickFrame(0.0, 0.0, 0.0, 0.0, handles)
    }
    val box = pickBox(items, PICK_ROOM * density / view.scale) ?: return null
    val margin = (FRAME_MARGIN * density).toDouble()
    val from = at(box.left, box.top)
    val to = at(box.right, box.bottom)
    val roof = max(margin, session.coveredTop - 16 * density)
    val floor = session.height - max(margin, session.coveredBottom - 16 * density)
    val left = from.x.toDouble().let { if (it < 0 && to.x > margin * 2) margin else it }
    val right = to.x.toDouble().let { if (it > session.width && from.x < session.width - margin * 2) session.width - margin else it }
    val top = from.y.toDouble().let { if (it < 0 && to.y > roof + margin) roof else it }
    val bottom = to.y.toDouble().let { if (it > session.height && from.y < floor - margin) floor else it }
    val away = TURN_AWAY * density
    val middle = (left + right) / 2
    val turnY = if (top - away >= roof - margin / 2) top - away else if (bottom + away <= floor) bottom + away else top + away
    fun spot(x: Double, y: Double) = Offset(x.toFloat(), y.toFloat())
    val handles = arrayListOf(
        Handle.TopLeft to spot(left, top), Handle.TopRight to spot(right, top), Handle.BottomLeft to spot(left, bottom),
        Handle.BottomRight to spot(right, bottom),
        Handle.Turn to spot(middle, turnY)
    )
    if (only is Words && only.extra.angle == 0.0) handles += Handle.Wide to spot(right, (top + bottom) / 2)
    return PickFrame(left, top, right, bottom, handles)
}
