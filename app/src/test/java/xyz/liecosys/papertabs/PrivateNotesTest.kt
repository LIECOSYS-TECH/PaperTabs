package xyz.liecosys.papertabs

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.security.BackupSettingsDto
import xyz.liecosys.papertabs.reminder.DestructWarning
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.board.byTitle
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivateNotesTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    @Test
    fun aBackupCannotLowerProtection() {
        FontStyleStore.init(app)
        assertTrue(FontStyleStore.hideLockedTitles.value)
        assertFalse(FontStyleStore.hasCustomSettings())
        FontStyleStore.applyBackupSettings(app, BackupSettingsDto(hideLockedTitles = false, trashRetentionDays = 1))
        assertTrue(FontStyleStore.hideLockedTitles.value)
        assertEquals(30, FontStyleStore.trashRetentionDays.value)
        FontStyleStore.applyBackupSettings(app, BackupSettingsDto(trashRetentionDays = 60))
        assertEquals(60, FontStyleStore.trashRetentionDays.value)
    }

    @Test
    fun hiddenTitlesSortAfterTheOthers() {
        fun note(id: Long, title: String, locked: Boolean, updatedAt: Long) =
            NoteWithLines(NoteEntity(id = id, title = title, isLocked = locked, updatedAt = updatedAt), emptyList())
        val notes = listOf(note(1, "Bank", true, 1), note(2, "zoo", false, 2), note(3, "Ant", false, 3), note(4, "Aa", true, 4))
        assertEquals(listOf(3L, 2L, 4L, 1L), notes.sortedWith(byTitle(true)).map { it.note.id })
        assertEquals(listOf(4L, 3L, 1L, 2L), notes.sortedWith(byTitle(false)).map { it.note.id })
    }

    @Test
    fun keepNoteAsksToUnlockAndLockedNotesOpenTheApp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        fun shown(id: Long): Notification {
            val notificationId = NoteReminderScheduler.destructWarnNotificationIdFor(id)
            return manager.activeNotifications.single { it.id == notificationId }.notification
        }
        DestructWarning.show(app, NoteEntity(id = 1, title = "Plan", destructAt = Long.MAX_VALUE))
        DestructWarning.show(app, NoteEntity(id = 2, title = "Bank", isLocked = true, destructAt = Long.MAX_VALUE))
        listOf(1L, 2L).forEach { id ->
            assertTrue(shown(id).actions.single().isAuthenticationRequired)
            assertTrue(shown(id).flags and Notification.FLAG_LOCAL_ONLY != 0)
        }
        assertTrue(shown(1).actions.single().actionIntent.isBroadcast)
        assertTrue(shown(2).actions.single().actionIntent.isActivity)
        assertFalse(shown(2).extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("Bank"))
    }

    @Test
    fun copiesFromALockedNoteAreMarkedSensitive() {
        var copied: ClipEntry? = null
        val plain = object : Clipboard {
            override val nativeClipboard: NativeClipboard get() = error("unused")
            override suspend fun getClipEntry() = copied
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry
            }
        }
        runBlocking { SensitiveClipboard(plain, app.getSystemService(ClipboardManager::class.java)).setClipEntry(ClipEntry(ClipData.newPlainText("", "secret"))) }
        assertTrue(copied!!.clipData.description.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
    }
}
