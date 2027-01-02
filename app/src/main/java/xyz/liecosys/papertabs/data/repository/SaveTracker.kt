// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

class SaveTracker {
    private val inFlight = MutableStateFlow(0)

    fun begin() {
        inFlight.update { it + 1 }
    }

    fun end() {
        inFlight.update { it - 1 }
    }

    suspend fun awaitIdle(timeoutMs: Long = 2_000): Boolean =
        withTimeoutOrNull(timeoutMs) { inFlight.first { it == 0 } } != null
}
