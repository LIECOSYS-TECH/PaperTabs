// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Embedded
import androidx.room.Ignore
import androidx.room.Relation

data class NoteWithLines(
    @Embedded
    val note: NoteEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "noteId"
    )
    val lines: List<NoteLineEntity>
) {
    @Ignore
    var hasDecryptError: Boolean = false

    @Ignore
    var isSealed: Boolean = false

    @Ignore
    var isPreview: Boolean = false

    @Ignore
    var goneFolder: String? = null

    fun sortedLines(): List<NoteLineEntity> = lines.sortedBy { it.lineOrder }
}
