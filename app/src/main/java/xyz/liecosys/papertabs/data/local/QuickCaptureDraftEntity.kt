// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quick_capture_draft")
data class QuickCaptureDraftEntity(
    @PrimaryKey
    val id: Int = 1,
    val text: String,
    val colorHex: String,
    val savedAt: Long
)
