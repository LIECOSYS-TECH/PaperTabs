// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import java.time.LocalDateTime
import java.util.UUID

data class NoteEntity(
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
    val updatedAt: Long = System.currentTimeMillis(),
    val reminderShownAt: Long? = null,
    val snoozeUntil: Long? = null,
    val reminderLocalTime: String? = null,
    val reminderZone: String? = null,
    val trashedFolderName: String? = null,
    val uuid: String? = UUID.randomUUID().toString(),
    val placedAt: Long? = null
) {
    val firstReminder: LocalDateTime?
        get() = reminderLocalTime?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun isSnoozed(nowMs: Long = System.currentTimeMillis()): Boolean = snoozeUntil != null && snoozeUntil > nowMs

    fun isOverdue(nowMs: Long = System.currentTimeMillis()): Boolean =
        reminderAt != null && reminderAt <= nowMs && !isSnoozed(nowMs)

    fun hasExpired(nowMs: Long = System.currentTimeMillis()): Boolean = destructAt != null && destructAt <= nowMs
}
