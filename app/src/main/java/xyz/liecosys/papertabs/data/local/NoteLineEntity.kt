// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "note_lines",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["noteId"])]
)
data class NoteLineEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val noteId: Long,
    val text: String = "",
    val isChecklist: Boolean = false,
    val isChecked: Boolean = false,
    val lineOrder: Int = 0,
    val lineType: String = TYPE_TEXT,
    val uuid: String? = null
) {
    companion object {
        const val TYPE_TEXT = "TEXT"
        const val TYPE_CHECKBOX = "CHECKBOX"
        const val TYPE_BULLET = "BULLET"
        const val TYPE_NUMBER = "NUMBER"
    }
}
