// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

internal fun <T> sortCheckedWithinBlocks(lines: List<T>, isBox: (T) -> Boolean, isTicked: (T) -> Boolean): List<T> =
    buildList(lines.size) {
        var at = 0
        while (at < lines.size) {
            if (!isBox(lines[at])) {
                add(lines[at++])
                continue
            }
            val start = at
            while (at < lines.size && isBox(lines[at])) at++
            val (ticked, open) = lines.subList(start, at).partition(isTicked)
            addAll(open)
            addAll(ticked)
        }
    }

internal class CheckedSorter {
    private val orders = ArrayList<List<Long>>()

    fun afterToggle(before: List<EditableLine>, toggled: List<EditableLine>, key: Long): List<EditableLine> {
        val sorted = sortCheckedWithinBlocks(toggled, { it.isChecklist }, { it.isChecked })
        val line = toggled.firstOrNull { it.clientKey == key } ?: return sorted
        val block = blockOf(before, key)
        val inBlock = block.toHashSet()
        val open = before.filter { it.clientKey in inBlock && !it.isChecked }.map { it.clientKey }
        val isOpen = open.toHashSet()
        val known = orders.firstOrNull { order ->
            order.size == block.size && order.toHashSet() == inBlock && order.filter { it in isOpen } == open
        }
        if (line.isChecked) {
            if (known == null) {
                orders.removeAll { order -> order.any { it in inBlock } }
                orders += block
            }
            return sorted
        }
        val order = known ?: return sorted
        val place = order.indexOf(key)
        val next = open.firstOrNull { order.indexOf(it) > place } ?: return sorted
        val rest = sorted.filterNot { it.clientKey == key }.toMutableList()
        rest.add(rest.indexOfFirst { it.clientKey == next }, line)
        return rest
    }

    private fun blockOf(lines: List<EditableLine>, key: Long): List<Long> {
        val at = lines.indexOfFirst { it.clientKey == key }
        if (at == -1) return emptyList()
        var from = at
        var to = at
        while (from > 0 && lines[from - 1].isChecklist) from--
        while (to < lines.lastIndex && lines[to + 1].isChecklist) to++
        return lines.subList(from, to + 1).map { it.clientKey }
    }
}
