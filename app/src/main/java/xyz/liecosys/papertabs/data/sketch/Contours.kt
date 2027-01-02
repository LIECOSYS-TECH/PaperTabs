// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import kotlin.math.hypot

internal object Contours {
    private val stepX = intArrayOf(1, 0, -1, 0)
    private val stepY = intArrayOf(0, 1, 0, -1)

    fun of(labels: ByteArray, wide: Int, tall: Int, wanted: Byte): List<DoubleArray> {
        val across = wide + 1
        val ways = ByteArray(across * (tall + 1))
        fun isIn(x: Int, y: Int) = x in 0 until wide && y in 0 until tall && labels[y * wide + x] == wanted
        fun mark(x: Int, y: Int, way: Int) {
            ways[y * across + x] = (ways[y * across + x].toInt() or (1 shl way)).toByte()
        }
        for (y in 0 until tall) for (x in 0 until wide) {
            if (!isIn(x, y)) continue
            if (!isIn(x, y - 1)) mark(x, y, 0)
            if (!isIn(x + 1, y)) mark(x + 1, y, 1)
            if (!isIn(x, y + 1)) mark(x + 1, y + 1, 2)
            if (!isIn(x - 1, y)) mark(x, y + 1, 3)
        }
        val loops = ArrayList<DoubleArray>()
        for (start in ways.indices) while (ways[start].toInt() != 0) {
            val points = Growing()
            var at = start
            var way = Integer.numberOfTrailingZeros(ways[start].toInt())
            while (true) {
                ways[at] = (ways[at].toInt() and (1 shl way).inv()).toByte()
                points.add(at % across + stepX[way] / 2.0, at / across + stepY[way] / 2.0)
                at += stepX[way] + stepY[way] * across
                if (at == start) break
                val open = ways[at].toInt()
                way = intArrayOf((way + 1) % 4, way, (way + 3) % 4).firstOrNull { open and (1 shl it) != 0 } ?: break
            }
            loops += points.all()
        }
        return loops
    }

    private class Growing {
        private var store = DoubleArray(128)
        private var size = 0

        fun add(x: Double, y: Double) {
            if (size + 2 > store.size) store = store.copyOf(store.size * 2)
            store[size++] = x
            store[size++] = y
        }

        fun all(): DoubleArray = store.copyOf(size)
    }

    fun simple(loop: DoubleArray, tolerance: Double): DoubleArray {
        val count = loop.size / 2
        if (count < 8) return loop
        val opposite = (0 until count).maxBy { hypot(loop[it * 2] - loop[0], loop[it * 2 + 1] - loop[1]) }
        val keeps = BooleanArray(count + 1)
        keeps[0] = true
        keeps[opposite] = true
        val waiting = ArrayDeque(listOf(0 to opposite, opposite to count))
        while (waiting.isNotEmpty()) {
            val (from, to) = waiting.removeLast()
            var most = tolerance
            var at = -1
            val end = to % count
            for (i in from + 1 until to) {
                val away = SketchEdits.distance(
                    loop[i * 2],
                    loop[i * 2 + 1],
                    loop[from * 2],
                    loop[from * 2 + 1],
                    loop[end * 2],
                    loop[end * 2 + 1]
                )
                if (away > most) {
                    most = away
                    at = i
                }
            }
            if (at == -1) continue
            keeps[at] = true
            waiting += from to at
            waiting += at to to
        }
        val kept = (0 until count).filter { keeps[it] }
        return DoubleArray(kept.size * 2) { loop[kept[it / 2] * 2 + it % 2] }
    }
}
