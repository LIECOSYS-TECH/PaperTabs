// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.RandomAccessFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.repository.tidyUp
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DamagedNotesTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val file get() = app.getDatabasePath("papertabs_local.db")

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        DamagedNotes.forget()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun plant(): File {
        val picture = app.repository.pictures.add(ByteArray(9_000) { it.toByte() }, 10, 10)
        val line = QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = picture.write())
        val long = QuickCaptureLineInput("long text ".repeat(9_000), NoteLineEntity.TYPE_TEXT)
        offMain { app.repository.importNotes(listOf(NewNote("One", listOf(line)), NewNote("Two", listOf(long))), null) }
        return app.repository.pictures.file(picture.blob).also { it.setLastModified(System.currentTimeMillis() - 48 * 3_600_000L) }
    }

    private fun damage(from: (Long) -> Long, length: Int): ByteArray {
        offMain { app.database.emptyTheLog() }
        forgetDatabase()
        RandomAccessFile(file, "rw").use {
            it.seek(from(it.length()))
            it.write(ByteArray(length) { n -> (n * 31 + 7).toByte() })
        }
        return file.readBytes()
    }

    private fun shown(text: String) = rule.waitForIdle().let { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun openDamaged(from: (Long) -> Long, length: Int) {
        introWasSeen(app)
        val picture = plant()
        val damaged = damage(from, length)
        val first = fresh()
        assertTrue(runCatching { offMain { first.getAllNotesOnce() } }.isFailure)
        assertTrue(DamagedNotes.isFound.value)
        assertTrue("nothing is changed", file.readBytes().contentEquals(damaged))
        forgetDatabase()
        assertTrue("still damaged after a restart", DamagedNotes.isStillDamaged(app, PaperTabsDatabase.getInstance(app)))
        app.recheckVaultState()
        waitUntil("told", timeoutMs = 20_000) { app.vaultState.value == VaultInitState.NotesDamaged }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitUntil("the page", timeoutMs = 20_000, runTimers = true) { shown("The file with your notes is damaged") }
            rule.onNodeWithText("Start again and restore a backup").performScrollTo().performClick()
            waitUntil("set aside", timeoutMs = 20_000, runTimers = true) {
                rule.waitForIdle()
                DamagedNotes.isSetAside(app) && !file.isFile
            }
        }
        assertTrue(DamagedNotes.takesRestore(app))
        assertFalse(DamagedNotes.takesRestore(app))
        assertTrue(File(app.filesDir, "damaged_notes").walk().any { it.isFile && it.readBytes().contentEquals(damaged) })
        DamagedNotes.forget()
        val next = fresh()
        assertFalse(DamagedNotes.isStillDamaged(app, PaperTabsDatabase.getInstance(app)))
        assertEquals(0, offMain { next.getActiveNoteCountOnce() })
        offMain { next.importNotes(listOf(NewNote("New", listOf(QuickCaptureLineInput("text", NoteLineEntity.TYPE_TEXT)))), null) }
        offMain { next.tidyUp() }
        assertTrue("kept as long as the damaged file is", picture.isFile)
        DamagedNotes.forgetSetAside(app)
        offMain { next.tidyUp() }
        assertFalse("a normal cleanup still works", picture.isFile)
    }

    private fun fresh(): NoteRepository {
        forgetDatabase()
        val database = PaperTabsDatabase.getInstance(app)
        return NoteRepository(database, database.noteDao(), app)
    }

    @Test
    fun aDamagedHeaderDeletesNothing() = openDamaged({ 0 }, 100)

    @Test
    fun aDamagedMiddleDeletesNothing() = openDamaged({ it / 4096 / 3 * 4096 }, 4096 * 6)

    @Test
    fun aFileThatIsFineAgainOpens() {
        plant()
        DamagedNotes.wasFound(app)
        assertTrue(runCatching { offMain { app.repository.getAllNotesOnce() } }.isFailure)
        app.recheckVaultState()
        waitUntil("ready", timeoutMs = 20_000) { app.vaultState.value == VaultInitState.Ready && !DamagedNotes.isFound.value }
        assertEquals(2, offMain { app.repository.getActiveNoteCountOnce() })
    }

    @Test
    fun everySaveIsWrittenThroughToTheStorage() {
        val db = app.database.openHelper.writableDatabase
        db.beginTransaction()
        try {
            assertEquals(2, db.query("PRAGMA synchronous").use { it.moveToFirst(); it.getInt(0) })
        } finally {
            db.endTransaction()
        }
    }
}
