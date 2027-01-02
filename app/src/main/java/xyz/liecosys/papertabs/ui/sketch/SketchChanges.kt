// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.min
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchItem

internal fun reach(item: SketchItem): Bounds = (item as? Shape)?.words?.let {
    item.bounds.joined((it as SketchItem).bounds)
} ?: item.bounds

internal fun changed(before: List<SketchItem>, after: List<SketchItem>): Bounds? =
    parts(before, after).let { (old, new) -> changedPart(old, new) }

internal fun parts(before: List<SketchItem>, after: List<SketchItem>): Pair<List<SketchItem>, List<SketchItem>> {
    var start = 0
    while (start < min(before.size, after.size) && before[start] === after[start]) start++
    var end = 0
    while (end < min(before.size, after.size) - start && before[before.size - 1 - end] === after[after.size - 1 - end]) end++
    return before.subList(start, before.size - end) to after.subList(start, after.size - end)
}

internal fun same(items: List<SketchItem>) =
    Collections.newSetFromMap(IdentityHashMap<SketchItem, Boolean>(items.size * 2)).also { it.addAll(items) }

private fun changedPart(before: List<SketchItem>, after: List<SketchItem>): Bounds? {
    val old = same(before)
    val new = same(after)
    val left = before.filter { it in new }
    val right = after.filter { it in old }
    if (left.size != right.size || left.indices.any { left[it] !== right[it] }) return null
    val gone = before.filter { it !in new } + after.filter { it !in old }
    return gone.map(::reach).reduceOrNull(Bounds::joined) ?: Bounds(0.0, 0.0, 0.0, 0.0)
}
