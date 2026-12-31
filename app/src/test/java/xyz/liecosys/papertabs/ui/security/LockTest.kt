package xyz.liecosys.papertabs.ui.security

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.board.BackupWork
import xyz.liecosys.papertabs.ui.editor.NoteEditorViewModel
import xyz.liecosys.papertabs.ui.editor.discardSketch
import xyz.liecosys.papertabs.ui.editor.openSketch
import xyz.liecosys.papertabs.ui.editor.reveal
import xyz.liecosys.papertabs.widget.PaperNoteWidgetPrefs
import xyz.liecosys.papertabs.widget.WidgetLock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LockTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val looper get() = shadowOf(Looper.getMainLooper())

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
        AppSettings.setAppLockEnabled(app, true)
        AppLockSession.endBriefExit()
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        AppSettings.lockAgain.set(app, LockAgain.NOW)
        LockedNoteVault.seal()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    @Test
    fun leavingLocksAtOnce() {
        AppLockSession.onBackground()
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun sharingKeepsItOpenForTenSecondsOnly() {
        AppLockSession.beginBriefExit()
        AppLockSession.onBackground()
        looper.idleFor(Duration.ofSeconds(9))
        assertTrue(AppLockSession.isUnlocked.value)
        looper.idleFor(Duration.ofSeconds(2))
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun afterOneMinuteAsksOnlyWhenTheMinuteIsOver() {
        AppSettings.lockAgain.set(app, LockAgain.ONE_MINUTE)
        AppLockSession.onBackground()
        looper.idleFor(Duration.ofSeconds(20))
        AppLockSession.onForeground()
        assertTrue(AppLockSession.isUnlocked.value)
        AppLockSession.onBackground()
        looper.idleFor(Duration.ofSeconds(61))
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun aFrozenAppStillLocksWhenItComesBackLate() {
        AppSettings.lockAgain.set(app, LockAgain.FIVE_MINUTES)
        AppLockSession.onBackground()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(6))
        AppLockSession.onForeground()
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun turningTheScreenOffLocksWhateverIsChosen() {
        AppSettings.lockAgain.set(app, LockAgain.SCREEN_OFF)
        AppLockSession.onBackground()
        looper.idleFor(Duration.ofHours(3))
        assertTrue(AppLockSession.isUnlocked.value)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        looper.idle()
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun aLockedNoteClosesAtOnceEvenWhenTheAppStaysOpen() {
        AppSettings.lockAgain.set(app, LockAgain.FIVE_MINUTES)
        var closed = 0
        val holder = { closed++; true }
        AppLockSession.addNoteHolder(holder)
        AppLockSession.onBackground()
        AppLockSession.removeNoteHolder(holder)
        assertEquals(1, closed)
        assertTrue(AppLockSession.isUnlocked.value)
    }

    @Test
    fun comingBackInTimeStopsTheTimer() {
        AppLockSession.beginBriefExit()
        AppLockSession.onBackground()
        looper.idleFor(Duration.ofSeconds(5))
        AppLockSession.onForeground()
        looper.idleFor(Duration.ofSeconds(90))
        assertTrue(AppLockSession.isUnlocked.value)
        AppLockSession.onBackground()
        assertFalse(AppLockSession.isUnlocked.value)
    }

    @Test
    fun anOpenLockedNoteIsKeptOutOfRecentsWithoutAppLock() {
        AppSettings.setAppLockEnabled(app, false)
        assertFalse(AppLockSession.hidesFromRecents)
        AppLockSession.lockedNoteOpened()
        assertTrue(AppLockSession.hidesFromRecents)
        AppLockSession.lockedNoteClosed()
        assertFalse(AppLockSession.hidesFromRecents)
    }

    @Test
    fun backupKeepsLockedNotesReadableUntilItIsDone() {
        LockedNoteVault.unseal(app)
        BackupWork.running.begin()
        AppLockSession.hide()
        Thread.sleep(300)
        assertTrue(LockedNoteVault.isUnsealed())
        BackupWork.running.end()
        waitUntil("sealed after the backup") { !LockedNoteVault.isUnsealed() }
    }

    @Test
    fun onlyAWidgetPickedAfterVerifyingShowsItsNoteWithAppLockOn() {
        PaperNoteWidgetPrefs.setShownWithAppLock(app, 7, true)
        assertFalse(WidgetLock.isLockedFor(app, 7))
        assertTrue(WidgetLock.isLockedFor(app, 8))
        PaperNoteWidgetPrefs.clearWidget(app, 7)
        assertTrue(WidgetLock.isLockedFor(app, 7))
    }

    @Test
    fun pickedFileWaitsForTheUnlock() {
        var ran = 0
        AppLockSession.hide()
        AppLockSession.whenUnlocked { ran++ }
        assertEquals(0, ran)
        AppLockSession.unlock()
        assertEquals(1, ran)
    }

    @Test
    fun aDrawingInALockedNoteSurvivesBeingHidden() {
        AppSettings.setAppLockEnabled(app, false)
        val repo = app.repository
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val first = Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))
        val board = repo.pictures.add(Sketch(listOf(first))).write()
        val id = offMain {
            repo.createNewNote().also {
                repo.saveNote(
                    it,
                    "Title",
                    "#CBE1F5",
                    listOf(NoteLineEntity(noteId = it, lineType = NoteLineEntity.TYPE_PICTURE, picture = board))
                )
                repo.setLocked(it, true)
            }
        }
        fun opened() = stopAtEnd(NoteEditorViewModel(id, repo)).also { editor ->
            waitUntil("loaded") { editor.uiState.value.isLoaded }
            editor.openSketch(editor.uiState.value.lines.first { it.isSketch }.clientKey)
            waitUntil("board") { editor.sketching != null }
        }
        val editor = opened()
        editor.sketching!!.commit(listOf(first, Ink(2, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 9.0, 80.0, 49.0))))
        AppLockSession.onBackground()
        assertNull("nothing of the drawing stays behind", editor.sketching)
        waitUntil("text dropped") { editor.uiState.value.lines.isEmpty() }
        waitUntil("sealed") { !LockedNoteVault.isUnsealed() }

        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val again = opened()
        val session = again.sketching!!
        assertEquals(2, session.sketch.items.size)
        assertTrue(session.isChanged)
        again.discardSketch(session)
        val back = Picture.read(again.uiState.value.lines.first { it.isSketch }.picture!!)!!
        assertEquals(1, repo.pictures.sketch(back).sketch.items.size)
    }

    @Test
    fun lockedNoteIsSavedHiddenAndComesBack() {
        AppSettings.setAppLockEnabled(app, false)
        val repo = app.repository
        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val id = offMain {
            repo.createNewNote().also {
                repo.saveNote(it, "Title", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "secret")))
                repo.setLocked(it, true)
            }
        }
        val editor = stopAtEnd(NoteEditorViewModel(id, repo))
        waitUntil("loaded") { editor.uiState.value.isLoaded }
        editor.updateLineText(editor.uiState.value.lines.single().clientKey, "secret and the last word")
        AppLockSession.onBackground()
        assertTrue(editor.uiState.value.requiresUnlock)
        waitUntil("text dropped") { editor.uiState.value.lines.isEmpty() }
        assertFalse(editor.uiState.value.canUndo)
        waitUntil("sealed") { !LockedNoteVault.isUnsealed() }
        val stored = offMain { app.database.noteDao().getNoteWithLines(id) }!!.lines.single().text
        assertTrue(LockedNoteVault.isWrapped(stored))
        assertNull(LockedNoteVault.unwrap(stored, "note:$id:line"))

        editor.reveal()
        waitUntil("reads again") { !editor.uiState.value.requiresUnlock }
        assertTrue(editor.uiState.value.decryptionError)

        assertEquals(UnsealResult.Ready, LockedNoteVault.unseal(app))
        val reopened = stopAtEnd(NoteEditorViewModel(id, repo))
        waitUntil("reopened") { reopened.uiState.value.isLoaded }
        assertEquals("secret and the last word", reopened.uiState.value.lines.single().text)
    }

    @Test
    fun unlockingAgainCancelsAWaitingSeal() {
        LockedNoteVault.unseal(app)
        val ticket = LockedNoteVault.requestSeal()
        LockedNoteVault.unseal(app)
        LockedNoteVault.sealIfStillRequested(ticket)
        assertTrue(LockedNoteVault.isUnsealed())
    }

    @Test
    fun noCacheAnswersAfterASeal() {
        LockedNoteVault.unseal(app)
        DecryptCache.put("line", "secret")
        LockedNoteVault.seal()
        assertNull(DecryptCache.get("line"))
    }
}
