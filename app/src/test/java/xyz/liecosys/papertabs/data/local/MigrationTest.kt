package xyz.liecosys.papertabs.data.local

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), PaperTabsDatabase::class.java)

    @Test
    fun versionOneNotesAreStillThere() {
        helper.createDatabase("old.db", 1).use { db ->
            db.execSQL("INSERT INTO folders (id, name, sortOrder, createdAt) VALUES (3, 'PTV3:folder', 0, 1)")
            db.execSQL(
                "INSERT INTO notes (id, title, colorHex, sortOrder, isPinned, isLocked, folderId, reminderAt, createdAt, updatedAt)" +
                    " VALUES (7, 'PTV3:title', '#CBE1F5', 2, 1, 0, 3, 99, 5, 6)"
            )
            db.execSQL(
                "INSERT INTO note_lines (id, noteId, text, isChecklist, isChecked, lineOrder, lineType)" +
                    " VALUES (11, 7, 'PTV3:line', 1, 1, 0, 'CHECKBOX')"
            )
        }
        helper.runMigrationsAndValidate("old.db", 4, true).use { db ->
            db.query(
                "SELECT title, folderId, reminderAt, uuid, snoozeUntil, trashedFolderName, placedAt, updatedAt FROM notes WHERE id = 7"
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("PTV3:title", it.getString(0))
                assertEquals(3L, it.getLong(1))
                assertEquals(99L, it.getLong(2))
                assertNull(it.getString(3))
                assertTrue(it.isNull(4))
                assertTrue(it.isNull(5))
                assertTrue(it.isNull(6))
                assertEquals(6L, it.getLong(7))
            }
            db.query("SELECT text, isChecked, uuid FROM note_lines WHERE noteId = 7").use {
                assertTrue(it.moveToFirst())
                assertEquals("PTV3:line", it.getString(0))
                assertEquals(1, it.getInt(1))
                assertTrue(it.isNull(2))
            }
            db.query("SELECT name, uuid FROM folders WHERE id = 3").use {
                assertTrue(it.moveToFirst())
                assertEquals("PTV3:folder", it.getString(0))
                assertTrue(it.isNull(1))
            }
            db.query("SELECT (SELECT COUNT(*) FROM vault_canary) + (SELECT COUNT(*) FROM quick_capture_draft)").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }
}
