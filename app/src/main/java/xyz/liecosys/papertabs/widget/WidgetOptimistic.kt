// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.data.local.NoteLineEntity

private const val SETTLE_MS = 2_000L

internal object WidgetOptimistic {
    private val _ticks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val ticks: StateFlow<Map<Long, Boolean>> = _ticks.asStateFlow()

    fun set(lineId: Long, isChecked: Boolean) = _ticks.update { it + (lineId to isChecked) }

    fun clear(lineId: Long) = _ticks.update { it - lineId }

    fun shown(lines: List<NoteLineEntity>) = _ticks.update { ticks ->
        val settled = lines.filter { ticks[it.id] == it.isChecked }
        if (settled.isEmpty()) ticks else ticks - settled.map { it.id }.toSet()
    }

    suspend fun awaitShown(lineId: Long, isChecked: Boolean) {
        withTimeoutOrNull(SETTLE_MS) { ticks.first { it[lineId] != isChecked } }
            ?: _ticks.update { if (it[lineId] == isChecked) it - lineId else it }
    }
}
