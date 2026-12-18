// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notes",
    indices = [Index(value = ["folderId"])]
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String = "",
    val colorHex: String = "#CBE1F5",
    val sortOrder: Int = 0,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val folderId: Long? = null,
    val deletedAt: Long? = null,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
