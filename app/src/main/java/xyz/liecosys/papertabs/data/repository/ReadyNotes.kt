// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.repository

import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

internal class ReadyNote(val stored: NoteWithLines, val shown: NoteWithLines) {
    val texts: Map<Long, Pair<String, String>> by lazy {
        val shownById = shown.lines.associateBy(NoteLineEntity::id)
        stored.lines.mapNotNull { line -> shownById[line.id]?.let { line.id to (line.text to it.text) } }.toMap()
    }

    fun textOf(line: NoteLineEntity): String? = texts[line.id]?.takeIf { it.first == line.text }?.second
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
