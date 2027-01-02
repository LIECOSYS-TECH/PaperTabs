// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

data class NoteWithLines(
    val note: NoteEntity,
    val lines: List<NoteLineEntity>
) {
    var hasDecryptError: Boolean = false

    var isSealed: Boolean = false

    var isDamaged: Boolean = false

    var hasLostText: Boolean = false

    var isPreview: Boolean = false

    var goneFolder: String? = null

    fun sortedLines(): List<NoteLineEntity> = lines.sortedBy { it.lineOrder }
}
