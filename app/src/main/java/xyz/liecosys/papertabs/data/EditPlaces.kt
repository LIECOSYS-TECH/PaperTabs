// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

internal fun placesAfterMove(movedId: Long, order: List<Long>, places: Map<Long, Long>): Map<Long, Long> {
    val at = order.indexOf(movedId)
    if (at < 0 || order.size < 2) return emptyMap()
    val above = order.getOrNull(at - 1)?.let(places::getValue)
    val below = order.getOrNull(at + 1)?.let(places::getValue)
    val changed = LinkedHashMap<Long, Long>()
    var last = when {
        below == null -> above!! - 1
        above == null -> below + 1
        above - below >= 2 -> below + (above - below) / 2
        else -> below + 1
    }
    changed[movedId] = last
    for (index in at - 1 downTo 0) {
        val id = order[index]
        if (places.getValue(id) > last) break
        last++
        changed[id] = last
    }
    return changed
}
