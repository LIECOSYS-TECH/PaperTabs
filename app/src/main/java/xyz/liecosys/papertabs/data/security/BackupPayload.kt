// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

data class BackupLine(
    val text: String,
    val isChecklist: Boolean,
    val isChecked: Boolean,
    val lineType: String = "TEXT",
    val uuid: String? = null,
    val picture: String? = null,
    val isIndented: Boolean = false
)

data class BackupBlob(val blob: String, val size: Long, val sha256: String, val isNewSketch: Boolean = false)

data class BackupFolder(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val uuid: String? = null
)

data class BackupSettings(
    val fontStyle: String? = null,
    val themeMode: String? = null,
    val appLockEnabled: Boolean? = null,
    val autoSortChecked: Boolean? = null,
    val appIconColor: String? = null,
    val flagSecureEnabled: Boolean? = null,
    val hideLockedTitles: Boolean? = null,
    val defaultNoteColor: String? = null,
    val trashRetentionDays: Int? = null,
    val isListView: Boolean? = null,
    val boardSort: String? = null,
    val hapticsEnabled: Boolean? = null,
    val tellsAfterDestruct: Boolean? = null,
    val fullPictures: Boolean? = null,
    val boardPictures: Boolean? = null,
    val widgetPictures: Boolean? = null,
    val highQualityVoice: Boolean? = null,
    val voiceJumpSeconds: Int? = null,
    val voiceOnCards: Boolean? = null,
    val boardOptions: List<String>? = null,
    val ticksOnBoard: Boolean? = null
)

data class BackupPayload(
    val folders: List<BackupFolder> = emptyList(),
    val notes: List<BackupNote> = emptyList(),
    val settings: BackupSettings? = null,
    val exportedAt: Long? = null,
    val pictures: List<BackupBlob> = emptyList(),
    val version: Int = 0
)

data class BackupNote(
    val title: String,
    val colorHex: String,
    val isPinned: Boolean,
    val isLocked: Boolean = false,
    val reminderAt: Long? = null,
    val reminderRepeat: String? = null,
    val reminderLocalTime: String? = null,
    val destructAt: Long? = null,
    val destructNotifyMinutes: Int? = null,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lines: List<BackupLine>,
    val placedAt: Long? = null,
    val uuid: String? = null
)

class TooLongForBackup(
    val noteId: Long? = null,
    val folderId: Long? = null,
    val name: String,
    val isLocked: Boolean = false
) : Exception()

class WrongPassphraseException(cause: Throwable) : IllegalArgumentException("The backup did not open", cause)

class NewerBackupException(version: Int) : IllegalArgumentException("Backup version $version")
