// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

internal fun <T> sortCheckedWithinBlocks(
    lines: List<T>,
    isBox: (T) -> Boolean,
    isTicked: (T) -> Boolean,
    isIndented: (T) -> Boolean = { false }
): List<T> = buildList(lines.size) {
    var at = 0
    while (at < lines.size) {
        if (!isBox(lines[at])) {
            add(lines[at++])
            continue
        }
        val start = at
        while (at < lines.size && isBox(lines[at])) at++
        addAll(sortBlock(lines.subList(start, at), isTicked, isIndented))
    }
}

private fun <T> sortBlock(block: List<T>, isTicked: (T) -> Boolean, isIndented: (T) -> Boolean): List<T> {
    fun tickedLast(rows: List<T>) = rows.partition(isTicked).let { (ticked, open) -> open + ticked }
    val groups = ArrayList<MutableList<T>>()
    val orphans = block.takeWhile(isIndented)
    block.drop(orphans.size).forEach { if (isIndented(it)) groups.last() += it else groups += mutableListOf(it) }
    val (ticked, open) = groups.partition { isTicked(it.first()) }
    return tickedLast(orphans) + (open + ticked).flatMap { listOf(it.first()) + tickedLast(it.drop(1)) }
}

internal class CheckedSorter {
    private val orders = ArrayList<List<Long>>()

    fun afterToggle(before: List<EditableLine>, toggled: List<EditableLine>, key: Long): List<EditableLine> {
        val sorted = sort(toggled)
        val line = toggled.firstOrNull { it.clientKey == key } ?: return sorted
        val block = blockOf(before, key)
        val keys = block.map { it.clientKey }
        val inBlock = keys.toHashSet()
        val open = block.filter { !it.isChecked && !it.isIndented }.map { it.clientKey }
        val isOpen = open.toHashSet()
        val known = orders.firstOrNull { order ->
            order.size == keys.size && order.toHashSet() == inBlock && order.filter { it in isOpen } == open
        }
        if (line.isChecked) {
            if (known == null) {
                orders.removeAll { order -> order.any { it in inBlock } }
                orders += keys
            }
            return sorted
        }
        val order = known ?: return sorted
        if (block.any { it.isIndented }) return sort(inOrder(toggled, order))
        val place = order.indexOf(key)
        val next = open.firstOrNull { order.indexOf(it) > place } ?: return sorted
        val rest = sorted.filterNot { it.clientKey == key }.toMutableList()
        rest.add(rest.indexOfFirst { it.clientKey == next }, line)
        return rest
    }

    private fun sort(lines: List<EditableLine>) =
        sortCheckedWithinBlocks(lines, { it.isChecklist }, { it.isChecked }, { it.isIndented })

    private fun inOrder(lines: List<EditableLine>, order: List<Long>): List<EditableLine> {
        val from = lines.indexOfFirst { it.clientKey in order }
        val rows = lines.subList(from, from + order.size).sortedBy { order.indexOf(it.clientKey) }
        return lines.subList(0, from) + rows + lines.subList(from + order.size, lines.size)
    }

    private fun blockOf(lines: List<EditableLine>, key: Long): List<EditableLine> {
        val at = lines.indexOfFirst { it.clientKey == key }
        if (at == -1) return emptyList()
        var from = at
        var to = at
        while (from > 0 && lines[from - 1].isChecklist) from--
        while (to < lines.lastIndex && lines[to + 1].isChecklist) to++
        return lines.subList(from, to + 1)
    }
}
