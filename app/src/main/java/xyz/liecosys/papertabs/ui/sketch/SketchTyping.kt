// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import kotlin.math.max
import kotlin.math.min
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BoardColors
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Extra
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.Side
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.SketchText
import xyz.liecosys.papertabs.data.sketch.SketchView
import xyz.liecosys.papertabs.data.sketch.Words

private const val LABEL_LEAST = 1.0
private const val LABEL_TALL = 0.82
private const val MOST_SHRINKS = 40

internal fun SketchSession.lookAtTyping(density: Float) {
    val now = typing ?: return
    val from = view ?: return
    val size = now.size * from.scale / density
    val scale = if (size in 12.0..56.0) from.scale else (22.0 * density / now.size).coerceIn(SketchView.FARTHEST, SketchView.CLOSEST)
    val left = from.screenX(now.x, width)
    val top = from.screenY(now.y, height)
    if (scale == from.scale && left in width * 0.05..width * 0.75 && top in height * 0.12..height * 0.42) return
    val atX = if (now.isLabel) width / 2 else left.coerceIn(width * 0.12, width * 0.5)
    flight = Flight(SketchView(now.x - (atX - width / 2) / scale, now.y - (height * 0.28 - height / 2) / scale, scale))
}

internal fun SketchSession.edit(item: SketchItem) {
    when (item) {
        is Words -> typing = Typing(item.id, false, item.x, item.y, item.size, item.color, item.text, item.extra.isBold, item.extra.side)
        is Shape -> {
            val size = if (item.label.isNotBlank() && item.labelSize > 0) item.labelSize else min(
                item.bounds.height * 0.3,
                item.bounds.width * 0.14
            )
            typing = Typing(item.id, true, item.x, item.y, size, item.color, item.label, item.extra.isBold, item.extra.side)
        }
        else -> Unit
    }
    chosen = emptySet()
}

internal fun SketchSession.typeAt(x: Double, y: Double, density: Float) {
    val scale = view?.scale ?: return
    val size = SketchTools.text * density / scale
    typing = Typing(null, false, x, y - size * 0.6, size, BoardColors.onBoard(SketchTools.textColor, sketch.board), "", SketchTools.isBold)
}

private fun SketchSession.labelled(shape: Shape, now: Typing): Shape {
    val text = now.text.trimEnd()
    val next = shape.labelled(text, now.size).with(shape.extra.copy(isBold = now.isBold, side = now.side)) as Shape
    val room = Bounds.of(shape.body)
    var size = now.size
    repeat(MOST_SHRINKS) {
        val words = next.labelled(text, size).words ?: return next
        val fitted = measure(words.copy(extra = words.extra.copy(isWrapped = false)), words.wide)
        if (
            (fitted.tall <= room.height * LABEL_TALL && fitted.wide <= words.wide * 1.02 && size * 1.2 <= room.width) ||
            size * LABEL_LEAST < room.height * 1e-3
        ) return next.labelled(text, size)
        size *= 0.88
    }
    return next.labelled(text, size)
}

internal fun SketchSession.typed(now: Typing, id: Long): SketchItem? {
    if (now.isLabel) return (sketch.items.firstOrNull { it.id == now.id } as? Shape)?.let { labelled(it, now) }
    if (now.text.isBlank()) return null
    val known = sketch.items.firstOrNull { it.id == now.id } as? Words
    val scale = view?.scale ?: 1.0
    val isWrapped = known?.extra?.isWrapped == true
    val widest = if (isWrapped) known.wide else max(known?.wide ?: 0.0, max((width * 0.8) / scale, now.size * 6))
    val extra = (known?.extra ?: Extra(font = AppSettings.currentStyle.value.key)).copy(isBold = now.isBold, side = now.side)
    val text = now.text.trimEnd()
    val made = measure(Words(id, now.x, now.y, text, now.size, now.color, widest, 0.0, extra = extra), widest)
    if (isWrapped) return made
    val side = if (now.side == Side.Start && SketchText.isRightToLeft(text)) Side.End else now.side
    val anchor = if (known == null) now.x else when (side) {
        Side.Start -> known.x
        Side.Middle -> known.middleX
        Side.End -> known.x + known.wide
    }
    return made.copy(x = when (side) {
        Side.Start -> anchor
        Side.Middle -> anchor - made.wide / 2
        Side.End -> anchor - made.wide
    })
}

internal fun SketchSession.finishTyping() {
    val now = typing ?: return
    val written = if (now.isSame) null else typed(now, now.id ?: sketch.nextId)
    typing = null
    settleHome()
    if (now.isSame) return
    val next = written
    val items = when {
        now.id == null -> if (next == null) return else sketch.items + next
        next == null -> sketch.items.filter { it.id != now.id }
        else -> sketch.items.map { if (it.id == now.id) next else it }
    }
    commit(SketchEdits.settled(items))
}
