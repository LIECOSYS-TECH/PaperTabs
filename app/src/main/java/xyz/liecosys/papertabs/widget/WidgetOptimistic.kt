// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OptimisticLine(val checked: Boolean, val morphing: Boolean)

object WidgetOptimistic {
    private val _lines = MutableStateFlow<Map<Long, OptimisticLine>>(emptyMap())
    val lines: StateFlow<Map<Long, OptimisticLine>> = _lines.asStateFlow()

    fun set(lineId: Long, value: OptimisticLine) = _lines.update { it + (lineId to value) }

    fun clear(lineId: Long) = _lines.update { it - lineId }

    fun clearIfSettled(lineId: Long, checked: Boolean) = _lines.update {
        if (it[lineId]?.checked == checked) it - lineId else it
    }
}
