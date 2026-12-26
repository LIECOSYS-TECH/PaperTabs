// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

data class NoteLineEntity(
    val id: Long = 0L,
    val noteId: Long,
    val text: String = "",
    val isChecklist: Boolean = false,
    val isChecked: Boolean = false,
    val lineOrder: Int = 0,
    val lineType: String = TYPE_TEXT,
    val uuid: String? = null,
    val picture: String? = null
) {
    companion object {
        const val TYPE_TEXT = "TEXT"
        const val TYPE_CHECKBOX = "CHECKBOX"
        const val TYPE_BULLET = "BULLET"
        const val TYPE_NUMBER = "NUMBER"
        const val TYPE_PICTURE = "PICTURE"
    }
}
