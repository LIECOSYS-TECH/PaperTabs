// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vault_canary")
data class VaultCanaryEntity(
    @PrimaryKey
    val id: Int = 1,
    val canary: String
)
