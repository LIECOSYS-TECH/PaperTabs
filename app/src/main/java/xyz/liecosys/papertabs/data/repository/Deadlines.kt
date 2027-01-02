// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest
import xyz.liecosys.papertabs.data.local.NoteWithLines

private const val LONGEST_WAIT_MS = 5_000L

suspend fun waitUntilTime(atMs: Long) {
    while (true) {
        val left = atMs - System.currentTimeMillis()
        if (left <= 0L) return
        delay(left.coerceAtMost(LONGEST_WAIT_MS))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<List<NoteWithLines>>.withoutExpired(): Flow<List<NoteWithLines>> = transformLatest { notes ->
    while (true) {
        val now = System.currentTimeMillis()
        val live = notes.filterNot { it.note.hasExpired(now) }
        emit(live)
        waitUntilTime(live.mapNotNull { it.note.destructAt }.minOrNull() ?: return@transformLatest)
    }
}

class NoteGoneException : IllegalStateException("This note no longer exists.")
