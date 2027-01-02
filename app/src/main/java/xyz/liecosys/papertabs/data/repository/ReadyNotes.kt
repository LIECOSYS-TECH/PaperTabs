// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

internal class ReadyNote(val stored: NoteWithLines, val shown: NoteWithLines) {
    private val read: Map<Long, Pair<String, NoteLineEntity>> by lazy {
        val shownById = shown.lines.associateBy(NoteLineEntity::id)
        stored.lines.mapNotNull { line -> shownById[line.id]?.let { line.id to (line.text to it) } }.toMap()
    }

    fun shownAs(line: NoteLineEntity): NoteLineEntity? =
        read[line.id]?.takeIf { it.first == line.text }?.second?.let { line.copy(text = it.text, picture = it.picture) }
}

internal class ReadyNotes {
    class Snapshot(val notes: Map<Long, ReadyNote>, val clears: Int)

    private var notes = emptyMap<Long, ReadyNote>()
    private var clears = 0

    @Synchronized
    fun now() = Snapshot(notes, clears)

    @Synchronized
    fun keep(since: Snapshot, read: List<ReadyNote>) {
        if (since.clears != clears) return
        notes = read.filter { !it.shown.hasDecryptError || it.shown.isSealed }.associateBy { it.stored.note.id }
    }

    @Synchronized
    fun clear() {
        clears++
        notes = emptyMap()
    }
}
