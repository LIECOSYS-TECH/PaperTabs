// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.bulkMoveToTrash
import xyz.liecosys.papertabs.data.repository.bulkSetNoteFolder
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.migrateLockedNotes
import xyz.liecosys.papertabs.data.repository.moveToTrash
import xyz.liecosys.papertabs.data.repository.observeAllNotes
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.repository.tidyUp
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault

private const val NOTES = 40

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SealedDetailsTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), PaperTabsDatabase::class.java)

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val vault get() = NoteCryptoVault.getInstance(app)
    private val file get() = app.getDatabasePath(AppStorage.DATABASE_NAME)
    private val copy get() = File(app.filesDir, "before_sealed_details")
    private val database get() = PaperTabsDatabase.getInstance(app)
    private val dao get() = database.noteDao()
    private val repo get() = NoteRepository(database, dao, app)

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        Thread.sleep(300)
        restart()
        app.deleteDatabase(AppStorage.DATABASE_NAME)
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
        copy.deleteRecursively()
    }

    private fun restart() {
        forgetDatabase()
        DecryptCache.clear()
    }

    private fun old(id: Long) = NoteEntity(
        id = id,
        title = "Title $id",
        colorHex = listOf("#CBE1F5", "#FFF3B0")[(id % 2).toInt()],
        sortOrder = (id * 3 - 50).toInt(),
        isPinned = id % 5 == 0L,
        isLocked = false,
        folderId = if (id % 3 == 0L) 8L else null,
        deletedAt = if (id % 7 == 0L) 7_000L + id else null,
        reminderAt = if (id % 4 == 0L) 4_102_444_800_000L else null,
        reminderRepeat = if (id % 4 == 0L) "WEEKLY" else null,
        destructAt = if (id % 11 == 0L) 4_102_444_900_000L else null,
        destructNotifyMinutes = if (id % 11 == 0L) 15 else null,
        createdAt = 1_000L + id,
        updatedAt = 2_000L + id,
        reminderShownAt = if (id % 8 == 0L) 9L else null,
        snoozeUntil = if (id % 8 == 0L) 4_102_444_700_000L else null,
        reminderLocalTime = if (id % 4 == 0L) "2100-01-01T00:00" else null,
        reminderZone = if (id % 4 == 0L) "Europe/Vienna" else null,
        uuid = "uuid-$id",
        placedAt = if (id % 6 == 0L) 3_000L + id else null
    )

    private fun oldLines(id: Long) = List((id % 6).toInt()) { n ->
        val type = listOf("TEXT", "CHECKBOX", "BULLET", "NUMBER")[n % 4]
        NoteLineEntity(id * 100 - n, id, "line $n", type == "CHECKBOX", n % 2 == 1, n * 2, type, "line-$id-$n")
    }

    private fun SupportSQLiteDatabase.insert(table: String, values: Map<String, Any?>) = execSQL(
        "INSERT INTO $table (${values.keys.joinToString()}) VALUES (${values.keys.joinToString { "?" }})",
        values.values.map { if (it is Boolean) (if (it) 1L else 0L) else it }.toTypedArray()
    )

    private fun versionFour() {
        helper.createDatabase(AppStorage.DATABASE_NAME, 4).use { db ->
            db.insert(
                "folders",
                mapOf(
                    "id" to 7L,
                    "name" to vault.encrypt("Home", "folder:7:name"),
                    "parentId" to null,
                    "sortOrder" to 4L,
                    "createdAt" to 11L,
                    "uuid" to "f7"
                )
            )
            db.insert(
                "folders",
                mapOf(
                    "id" to 8L,
                    "name" to vault.encrypt("Bills", "folder:8:name"),
                    "parentId" to 7L,
                    "sortOrder" to 2L,
                    "createdAt" to 12L,
                    "uuid" to "f8"
                )
            )
            for (id in 1L..NOTES) {
                val n = old(id)
                db.insert(
                    "notes",
                    mapOf(
                        "id" to id, "title" to vault.encrypt(
                            n.title,
                            "note:$id:title"
                        ), "colorHex" to n.colorHex, "sortOrder" to n.sortOrder.toLong(),
                        "isPinned" to n.isPinned, "isLocked" to n.isLocked, "folderId" to n.folderId, "deletedAt" to n.deletedAt,
                        "reminderAt" to n.reminderAt, "reminderRepeat" to n.reminderRepeat, "destructAt" to n.destructAt,
                        "destructNotifyMinutes" to n.destructNotifyMinutes?.toLong(), "createdAt" to n.createdAt,
                        "updatedAt" to n.updatedAt,
                        "reminderShownAt" to n.reminderShownAt, "snoozeUntil" to n.snoozeUntil, "reminderLocalTime" to n.reminderLocalTime,
                        "reminderZone" to n.reminderZone, "uuid" to n.uuid, "placedAt" to n.placedAt
                    )
                )
                oldLines(id).forEach {
                    db.insert(
                        "note_lines",
                        mapOf(
                            "id" to it.id, "noteId" to id, "text" to vault.encrypt(
                                it.text,
                                "note:$id:line"
                            ), "isChecklist" to it.isChecklist,
                            "isChecked" to it.isChecked, "lineOrder" to it.lineOrder.toLong(), "lineType" to it.lineType, "uuid" to it.uuid
                        )
                    )
                }
            }
            db.execSQL("UPDATE sqlite_sequence SET seq = 5000 WHERE name = 'notes'")
        }
    }

    private fun everythingIsThere() {
        for (id in 1L..NOTES) {
            val now = offMain { repo.getNoteWithLines(id) }!!
            assertEquals(old(id), now.note)
            assertEquals(oldLines(id).mapIndexed { index, line -> line.copy(lineOrder = index) }, now.sortedLines())
            assertFalse(now.hasDecryptError)
        }
        val folders = offMain { repo.getAllFoldersOnce() }
        assertEquals(listOf(FolderEntity(8, "Bills", 7, 2, 12, "f8"), FolderEntity(7, "Home", null, 4, 11, "f7")), folders)
    }

    private fun readable(): List<String> {
        val files = listOf(file, File(file.path + "-wal")).filter { it.isFile }.map { it.readBytes().toString(Charsets.ISO_8859_1) }
        return listOf("#CBE1F5", "#FFF3B0", "WEEKLY", "Europe/Vienna", "2100-01-01", "CHECKBOX", "BULLET", "old_notes").filter { word ->
            files.any { word in it }
        }
    }

    @Test
    fun everyDetailSurvivesAndNothingStaysReadable() {
        versionFour()
        assertNotEquals(emptyList<String>(), readable())
        everythingIsThere()
        assertEquals(emptyList<String>(), readable())
        restart()
        everythingIsThere()
        assertEquals(5_001L, offMain { dao.insertNote(NoteEntity()) })
    }

    @Test
    fun theCopyStaysUntilTheNextStart() {
        versionFour()
        everythingIsThere()
        OldDetails.forgetCopy(app)
        assertTrue(File(copy, file.name).length() > 0L)
        val before = File(copy, file.name).readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("#CBE1F5" in before)
        OldDetails.forgetCopy(app, evenNow = true)
        assertFalse(copy.exists())
        restart()
        everythingIsThere()
        assertFalse(copy.exists())
    }

    @Test
    fun aStoppedChangeLeavesEverythingAndIsFinishedLater() {
        versionFour()
        val db = database.openHelper.writableDatabase
        db.execSQL("CREATE TRIGGER stop BEFORE UPDATE ON notes WHEN NEW.id = 30 BEGIN SELECT RAISE(ABORT, 'full'); END")
        assertThrows(SQLiteConstraintException::class.java) { offMain { database.sealOldDetails() } }
        db.query("SELECT (SELECT COUNT(*) FROM old_notes), (SELECT COUNT(*) FROM notes WHERE meta != '')").use {
            it.moveToFirst()
            assertEquals(NOTES, it.getInt(0))
            assertEquals(0, it.getInt(1))
        }
        restart()
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER stop")
        everythingIsThere()
        assertEquals(emptyList<String>(), readable())
    }

    @Test
    fun damagedDetailsNeverCostText() {
        versionFour()
        everythingIsThere()
        database.openHelper.writableDatabase.execSQL("UPDATE notes SET meta = 'PTV3:broken' WHERE id = 5")
        DecryptCache.clear()
        val note = offMain { repo.getNoteWithLines(5) }!!
        assertEquals("Title 5", note.note.title)
        assertEquals(oldLines(5).map { it.text }.toSet(), note.lines.map { it.text }.toSet())
        assertTrue(note.isDamaged && note.hasDecryptError)
        offMain { repo.tidyUp() }
        val after = offMain { repo.getNoteWithLines(5) }!!
        assertEquals(note.lines.map { it.text }, after.sortedLines().map { it.text })
        val shown = offMain { repo.observeAllNotes().first() }.single { it.note.id == 5L }
        assertTrue(shown.hasDecryptError && !shown.isSealed)
    }

    private fun stored(): String = database.openHelper.readableDatabase.query(
        "SELECT meta || title || (SELECT group_concat(id || text || uuid) FROM note_lines WHERE noteId = 5) FROM notes WHERE id = 5"
    ).use {
        it.moveToFirst()
        it.getString(0)
    }

    @Test
    fun everyWriteToADamagedNoteIsRefused() {
        versionFour()
        everythingIsThere()
        database.openHelper.writableDatabase.execSQL("UPDATE notes SET meta = 'PTV3:broken' WHERE id = 5")
        DecryptCache.clear()
        val before = stored()
        val line = offMain { dao.getLinesForNote(5) }.first()
        val some = listOf(4L, 5L)
        val writes = mapOf<String, suspend () -> Any?>(
            "pin" to { dao.setPinned(5, true) },
            "pin some" to { repo.bulkSetPinned(some, true) },
            "color" to { repo.bulkUpdateColor(some, "#CBE1F5") },
            "lock" to { dao.setLocked(5, true) },
            "reminder" to { dao.setReminder(5, 4_102_444_800_000L, null, null, null, null, null) },
            "reminder time" to { dao.setReminderMoment(5, 4_102_444_800_000L) },
            "reminder moved" to { dao.moveReminder(5, 4_102_444_800_000L, "2100-01-01T00:00", "Europe/Vienna") },
            "reminder shown" to { dao.setReminderShown(5, 9L) },
            "snooze" to { dao.setSnooze(5, 4_102_444_800_000L, null) },
            "destruct" to { dao.setDestruct(5, 4_102_444_800_000L, 5) },
            "trash" to { repo.moveToTrash(5) },
            "trash some" to { repo.bulkMoveToTrash(some) },
            "restore" to { dao.restoreFromTrash(5) },
            "folder" to { repo.bulkSetNoteFolder(some, 7L) },
            "file" to { dao.fileUnfiled(some, 7L) },
            "gone folder" to { dao.setTrashedFolderName(5, "x") },
            "touch" to { dao.touchNoteUpdated(5, 9_000L) },
            "save" to { repo.saveNote(5, "New", "#CBE1F5", listOf(line.copy(text = "New"))) },
            "lines" to { dao.insertLines(listOf(line.copy(id = 0L))) },
            "texts" to { dao.updateLineTexts(listOf(line.copy(text = "x"))) },
            "split" to { dao.replaceLineWithParts(line, listOf("a", "b")) }
        )
        for ((name, write) in writes) {
            assertThrows(name, DamagedNoteException::class.java) { offMain { write() } }
            assertEquals(name, before, stored())
        }
        assertFalse(offMain { dao.setLineChecked(5, line.id, true, false, 9L, false) })
        offMain { dao.forgetMissingFolders() }
        offMain { repo.migrateLockedNotes() }
        assertEquals(before, stored())
        assertEquals("the others stay as they were", old(4), offMain { repo.getNoteWithLines(4) }!!.note)
        offMain { repo.permanentlyDelete(5) }
        assertNull(offMain { repo.getNoteWithLines(5) })
    }

    @Test
    fun detailsOfOneNoteDoNotFitAnother() {
        versionFour()
        everythingIsThere()
        val meta = vault.sealNote(1, old(1), emptyList())
        assertNull(vault.openNote(2, meta))
        assertEquals(old(1).copy(id = 0, title = "", uuid = null), vault.openNote(1, meta)!!.note)
    }

    @Test
    fun theSizeOfTheDetailsSaysLittle() {
        val plain = NoteEntity(createdAt = 1, updatedAt = 1)
        val full = old(8).copy(isPinned = true)
        val sizes = listOf(plain, full).map { DetailCodec.write(it, oldLines(5).map { line -> line.detail() }).toByteArray().size }
        assertEquals(listOf(256, 256), sizes)
    }

    @Test
    fun sortingTheBoardLeavesDamagedDetailsAlone() {
        versionFour()
        everythingIsThere()
        val db = database.openHelper.writableDatabase
        db.execSQL("UPDATE notes SET meta = 'PTV3:broken' WHERE id = 5")
        DecryptCache.clear()
        offMain { dao.updateSortOrders(listOf(5L to 40, 10L to 41)) }
        offMain { dao.makeRoomAfter(-100) }
        offMain { dao.setPlacedAt(5, 9_000L) }
        db.query("SELECT meta FROM notes WHERE id = 5").use {
            it.moveToFirst()
            assertEquals("PTV3:broken", it.getString(0))
        }
        assertEquals(42, offMain { dao.getNote(10) }!!.sortOrder)
    }
}
