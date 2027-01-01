package xyz.liecosys.papertabs.ui.board

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteDao
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.NewNote
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.QuickCaptureLineInput
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.duplicateNote
import xyz.liecosys.papertabs.data.repository.getAllFoldersOnce
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.importNotes
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.BackupSettings
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.TooLongForBackup
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Ink
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFile
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.SketchParts
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.BackupRecord
import xyz.liecosys.papertabs.ui.security.eraseSummary
import xyz.liecosys.papertabs.ui.security.lastBackupText

private const val PASSPHRASE = "correct horse battery staple"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTransferTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private val uri = Uri.parse("content://files/backup.ptabs")
    private lateinit var board: MainBoardViewModel

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        waitUntil("first check") { repo.reminders.lastCheck() != null }
        AppSettings.init(app)
        board = stopAtEnd(MainBoardViewModel(repo))
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun text(vararg lines: String) = lines.map { QuickCaptureLineInput(it, NoteLineEntity.TYPE_TEXT) }
    private fun add(title: String, vararg lines: String, folder: Long? = null, repository: NoteRepository = repo) =
        offMain { repository.importNotes(listOf(NewNote(title, text(*lines))), folder).single() }

    private fun count() = offMain { repo.getActiveNoteCountOnce() }
    private inline fun <reified T : BackupStage> waitFor(): T {
        waitUntil(T::class.simpleName!!, timeoutMs = 60_000) {
            (board.backup.stage.value as? BackupStage.Failed)?.takeIf { T::class != BackupStage.Failed::class }?.let { throw it.problem }
            board.backup.stage.value is T
        }
        return board.backup.stage.value as T
    }

    private lateinit var said: BackupStage.Saved

    private fun saved(withPictures: Boolean = true, withoutLocked: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        board.backup.prepare(PASSPHRASE, withPictures, withoutLocked)
        waitFor<BackupStage.Ready>()
        val resolver = shadowOf(app.contentResolver)
        resolver.registerOutputStream(uri, out)
        resolver.registerInputStreamSupplier(uri) { ByteArrayInputStream(out.toByteArray()) }
        board.backup.save(app, uri)
        said = waitFor<BackupStage.Saved>()
        board.backup.reset()
        return out.toByteArray()
    }

    private fun open(): BackupPreview {
        board.backup.open(app, uri, PASSPHRASE)
        return waitFor<BackupStage.Opened>().preview
    }

    private fun restore(choice: RestoreChoice = RestoreChoice()) {
        board.backup.restore(app, uri, PASSPHRASE, choice)
        waitFor<BackupStage.Done>()
        board.backup.reset()
    }

    private val pixels = ByteArray(70_000) { (it % 241).toByte() }

    private fun addPicture(): Pair<Long, Picture> {
        val picture = repo.pictures.add(pixels, 100, 80)
        val line = QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = picture.write())
        return offMain { repo.importNotes(listOf(NewNote("Photo", listOf(line))), null).single() } to picture
    }

    private fun picturesShown() = offMain { repo.getAllNotesOnce() }.flatMap { it.lines }.mapNotNull { it.picture?.let(Picture::read) }

    @Test
    fun picturesComeBackFromABackup() {
        val (id, picture) = addPicture()
        val file = saved()
        assertEquals("SNBK3", String(file, 0, 5))
        assertTrue(file.size > pixels.size)
        offMain { repo.permanentlyDelete(id) }
        assertFalse(repo.pictures.file(picture.blob).exists())
        assertEquals(1, open().missing)
        restore()
        assertArrayEquals(pixels, repo.pictures.read(picturesShown().single()))
        assertEquals(0, open().missing)
    }

    private fun noteWith(picture: String): Long {
        val row = QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = picture)
        return offMain { repo.importNotes(listOf(NewNote("Plan", listOf(row))), null).single() }
    }

    private fun versionOf(file: ByteArray) =
        BackupCipher.decrypt(checkNotNull(BackupCipher.readHead(file.inputStream())), PASSPHRASE).version

    @Test
    fun onlyABackupWithANewDrawingAsksForANewerApp() {
        val line = Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))
        noteWith(repo.pictures.add(Sketch(listOf(line))).write())
        assertEquals(6, versionOf(saved()))
        val id = noteWith(repo.pictures.add(Sketch(listOf(line), board = BLACK_INK)).write())
        assertEquals(8, versionOf(saved()))
        assertEquals(4, versionOf(saved(withPictures = false)))
        offMain { repo.permanentlyDelete(id) }
        val before = checkNotNull(javaClass.getResourceAsStream("/formats/drawing-2.ptb")).use { it.readBytes() }
        noteWith(repo.pictures.add(before, 100, 80).copy(isSketch = true).write())
        assertEquals("a drawing saved before the mark", 8, versionOf(saved()))
    }

    @Test
    fun aDrawingWithUnknownPartsGoesThroughABackupAndADuplicateUnchanged() {
        val whole = Sketch(listOf(Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))), board = BLACK_INK)
        val body = SketchParts.add(SketchFile.write(whole), 40, canSkip = true, ByteArray(20) { 7 })
        val id = noteWith(repo.pictures.add(SketchFile.read(body)).write())
        val copy = offMain { repo.duplicateNote(id) }!!.noteId
        assertEquals(2, picturesShown().size)
        picturesShown().forEach { assertArrayEquals(body, repo.pictures.read(it)) }
        val file = saved()
        assertEquals(8, versionOf(file))
        offMain { listOf(id, copy).forEach { repo.permanentlyDelete(it) } }
        restore()
        assertEquals(2, picturesShown().size)
        picturesShown().forEach { assertArrayEquals(body, repo.pictures.read(it)) }
    }

    @Test
    fun aNoteWithDamagedDetailsStopsNoBackupAndTheGoodCopyComesBack() {
        val id = add("Broken", "its text")
        val good = saved()
        app.database.openHelper.writableDatabase.execSQL("UPDATE notes SET meta = 'PTV3:broken' WHERE id = $id")
        val after = BackupCipher.decrypt(saved(), PASSPHRASE).notes.single()
        assertEquals("Broken" to listOf("its text"), after.title to after.lines.map { it.text })
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(good) }
        assertEquals(1, open().missing)
        restore()
        val notes = offMain { repo.getAllNotesOnce() }
        assertEquals(listOf(false, true), notes.map { it.isDamaged }.sorted())
        assertEquals(0, open().missing)
    }

    @Test
    fun drawingsComeBackFromABackup() {
        val line = Ink(1, BLACK_INK, 3.0, false, doubleArrayOf(0.0, 0.0, 80.0, 40.0))
        val drawing = repo.pictures.add(Sketch(listOf(line)))
        val row = QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = drawing.write())
        val id = offMain { repo.importNotes(listOf(NewNote("Plan", listOf(row))), null).single() }
        saved()
        offMain { repo.permanentlyDelete(id) }
        assertEquals(1, open().missing)
        restore()
        val back = picturesShown().single()
        assertTrue(back.isSketch)
        assertEquals(line.bounds.width, repo.pictures.sketch(back).sketch.items.single().bounds.width, 0.0)
    }

    @Test
    fun aTextOnlyBackupLeavesPicturesOutAndKeepsTheOldFormat() {
        val (id, _) = addPicture()
        val file = saved(withPictures = false)
        assertEquals("SNBK2", String(file, 0, 5))
        assertTrue(file.size < pixels.size)
        offMain { repo.permanentlyDelete(id) }
        open()
        restore()
        assertEquals(1, count())
        assertTrue(picturesShown().isEmpty())
    }

    @Test
    fun aDamagedPictureInABackupAddsNothing() {
        val (id, picture) = addPicture()
        val file = saved()
        file[file.size - 10] = (file[file.size - 10] + 1).toByte()
        offMain { repo.permanentlyDelete(id) }
        val resolver = shadowOf(app.contentResolver)
        resolver.registerInputStreamSupplier(uri) { ByteArrayInputStream(file) }
        open()
        board.backup.restore(app, uri, PASSPHRASE, RestoreChoice())
        waitFor<BackupStage.Failed>()
        assertEquals(0, count())
        assertFalse(repo.pictures.file(picture.blob).exists())
    }

    @Test
    fun restoringTwiceAddsNothingTwice() {
        val folder = offMain { repo.createFolder("Work") }
        add("Plan", "one", "two", folder = folder)
        val second = add("Shopping", "milk")
        saved()
        offMain { repo.permanentlyDelete(second) }
        val preview = open()
        assertEquals(listOf(2, 1, 1), listOf(preview.notes, preview.folders, preview.missing))
        assertTrue(preview.exportedAt != null)
        restore()
        assertEquals(2, count())
        assertEquals(0, open().missing)
        restore()
        assertEquals(2, count())
        assertEquals(1, offMain { repo.getAllFoldersOnce() }.size)
        open()
        restore(RestoreChoice(onlyMissing = false))
        assertEquals(4, count())
        assertEquals(2, offMain { repo.getAllFoldersOnce() }.size)
    }

    @Test
    fun settingsComeBackOnlyWhenAsked() {
        add("Plan", "one")
        AppSettings.hapticsEnabled.set(app, false)
        assertTrue(AppSettings.isCustom)
        saved()
        AppSettings.hapticsEnabled.set(app, true)
        open()
        restore()
        assertTrue(AppSettings.hapticsEnabled.value)
        open()
        restore(RestoreChoice(withSettings = true))
        assertFalse(AppSettings.hapticsEnabled.value)
        AppSettings.takeFromBackup(app, BackupSettings())
        assertFalse(AppSettings.hapticsEnabled.value)
        AppSettings.hapticsEnabled.set(app, true)
    }

    @Test
    fun aFileThatDiffersIsNotCalledSaved() {
        add("Plan", "one")
        board.backup.prepare(PASSPHRASE)
        waitFor<BackupStage.Ready>()
        val resolver = shadowOf(app.contentResolver)
        resolver.registerOutputStream(uri, ByteArrayOutputStream())
        resolver.registerInputStreamSupplier(uri) { ByteArrayInputStream(ByteArray(3)) }
        board.backup.save(app, uri)
        waitFor<BackupStage.Failed>()
        board.backup.settle()
        assertEquals(BackupStage.Idle, board.backup.stage.value)
        board.backup.save(app, uri)
        waitFor<BackupStage.Failed>()
    }

    @Test
    fun aNoteThatIsTooLongIsNamed() {
        add("Fine", "one")
        val id = add("x".repeat(2_001), "one")
        board.backup.prepare(PASSPHRASE)
        val problem = waitFor<BackupStage.Failed>().problem as TooLongForBackup
        assertEquals(id, problem.noteId)
    }

    private class NoLines(private val inner: NoteDao) : NoteDao by inner {
        override suspend fun saveNoteWithLines(
            noteId: Long,
            encryptedTitle: String,
            colorHex: String,
            updatedAt: Long,
            lines: List<NoteLineEntity>,
            stored: List<NoteLineEntity>
        ): List<Long> = throw IllegalStateException("full")
    }

    @Test
    fun aFailedImportLeavesNoEmptyNote() {
        val broken = NoteRepository(app.database, NoLines(app.database.noteDao()), app)
        assertTrue(runCatching { add("Plan", "one", repository = broken) }.isFailure)
        assertEquals(0, count())
    }

    @Test
    fun everyFileIsAccountedFor() {
        val files = FileImport(
            repo,
            read = { uri ->
                when (val name = uri.lastPathSegment!!) {
                    "3.txt" -> Result.failure(IllegalStateException("broken"))
                    "4.md" -> Result.success(TextFile(name, "# Title\n\n- [x] done\n1990. Born"))
                    else -> Result.success(TextFile(name, "text of $name"))
                }
            },
            nameOf = { it.lastPathSegment!! }
        )
        val folder = offMain { repo.createFolder("Inbox") }
        val chosen = List(25) { Uri.parse("content://files/$it.${if (it == 4) "md" else "txt"}") }
        val steps = mutableListOf<Int>()
        val report = offMain { board.importFiles(files, chosen, folder) { done, _ -> steps += done } }
        assertEquals(19, report.noteIds.size)
        assertEquals(6, report.problems.size)
        assertEquals("3.txt" to "Couldn't read this file", report.problems.first().let { it.name to it.reason })
        assertEquals((1..20).toList(), steps)
        assertTrue(importMessage(app.resources, report).contains("19 of 25"))
        val notes = offMain { repo.getAllNotesOnce() }
        assertEquals("0", notes.first().note.title)
        assertTrue(notes.all { it.note.folderId == folder })
        assertEquals(listOf("done", "1990. Born"), notes.single { it.note.title == "Title" }.sortedLines().map { it.text })
    }

    @Test
    fun theZipNamesWhatWasLeftOut() {
        val folder = offMain { repo.createFolder("..") }
        add("سلام", "one", folder = folder)
        add("Same", "a")
        add("same", "b")
        val locked = add("Secret", "x")
        offMain { app.database.noteDao().setLocked(locked, true) }
        val out = ByteArrayOutputStream()
        val result = offMain { writeMarkdownZip(repo, out, withLocked = false) { _, _ -> } }
        assertEquals(listOf(3, 1, 0), listOf(result.written, result.lockedLeftOut, result.unreadable))
        val names = ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry?.name }.toList()
        }
        assertEquals(setOf("Folder/سلام.md", "Same_2.md", "same.md"), names.toSet())
    }

    @Test
    fun onlyRealBackupsAreRecognised() {
        fun starts(bytes: ByteArray) = BackupCipher.startsLikeBackup(bytes)
        assertTrue(starts("SNBK1".toByteArray()))
        assertTrue(starts("SNBK2".toByteArray()))
        assertFalse(starts("SNBK".toByteArray()))
        assertFalse(starts("ftypm".toByteArray()))
        assertNull(runCatching { isBackupFile(app, Uri.parse("content://none/x")) }.getOrDefault(true).takeIf { it })
    }

    @Test
    fun oneLostPictureDoesNotStopTheExport() {
        val png = ByteArrayOutputStream().also {
            android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).compress(
                android.graphics.Bitmap.CompressFormat.PNG,
                100,
                it
            )
        }.toByteArray()
        val pictures = List(2) { offMain { repo.pictures.add(png, 8, 8) } }
        offMain {
            repo.importNotes(
                pictures.mapIndexed { n, picture ->
                    NewNote(
                        "Trip $n",
                        listOf(
                            QuickCaptureLineInput("", NoteLineEntity.TYPE_PICTURE, picture = picture.write()),
                            QuickCaptureLineInput("text $n", NoteLineEntity.TYPE_TEXT)
                        )
                    )
                }, null
            )
        }
        repo.pictures.file(pictures[0].blob).delete()
        val out = ByteArrayOutputStream()
        val result = offMain { writeMarkdownZip(repo, out, withLocked = false, withPictures = true) { _, _ -> } }
        assertEquals(listOf(2, 1), listOf(result.written, result.missing))
        val files = ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry?.let { it.name to String(zip.readBytes()) } }.toMap()
        }
        assertEquals(setOf("Trip 0.md", "Trip 1.md", "Trip 1-1.png"), files.keys)
        assertTrue(files.getValue("Trip 0.md").let { "can't be read" in it && "text 0" in it })
    }

    private fun lockable() = shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(true)

    @Test
    fun aBackupTakesWhatWaitsForALockedNoteAndSaysWhatStillWaits() {
        lockable()
        LockedNoteVault.unseal(app)
        val id = add("Locked", "secret")
        offMain { repo.setLocked(id, true) }
        LockedNoteVault.seal()
        val picture = repo.pictures.add(pixels, 100, 80)
        offMain { withContext(Dispatchers.IO) { VoiceInbox.keep(app, id, picture.write()) } }
        LockedNoteVault.unseal(app)
        val file = saved()
        assertTrue(file.size > pixels.size)
        assertEquals(listOf(picture.blob), picturesShown().map { it.blob })
        assertTrue(said.missing.isEmpty())
        val lost = repo.pictures.add(pixels, 100, 80)
        app.getSharedPreferences("papertabs_voice_waiting", 0).edit().putString(lost.blob, "$id,,L|broken").commit()
        saved()
        assertTrue(said.missing.any { "1 recording or picture still waits" in it })
    }

    @Test
    fun aLostKeyStillLetsTheOtherNotesBeBackedUp() {
        lockable()
        LockedNoteVault.unseal(app)
        val id = add("Locked", "secret")
        add("One", "a")
        add("Two", "b")
        offMain { repo.setLocked(id, true) }
        LockedNoteVault.seal()
        assertFalse(LockedNoteVault.isLostForGood(app))
        assertFalse(LockedNoteVault.isUnsealed())
        FakeAndroidKeyStore.keys.keys.filter { it.contains("lock", ignoreCase = true) }.forEach { FakeAndroidKeyStore.keys.remove(it) }
        assertTrue(LockedNoteVault.isLostForGood(app))
        saved(withoutLocked = true)
        assertEquals(2, open().notes)
        assertTrue(said.missing.any { "1 locked note is not in it" in it })
        assertTrue(BackupRecord.wasWithoutLocked(app))
    }

    @Test
    fun aRestoreNeverReplacesAPictureANoteHereUses() {
        val (_, picture) = addPicture()
        saved()
        val key = android.util.Base64.decode(picture.key, android.util.Base64.NO_WRAP)
        val changed = repo.pictures.seal(ByteArray(90) { 7 }, key, picture.blob)
        val file = repo.pictures.file(picture.blob)
        file.writeBytes(changed)
        restore(RestoreChoice(onlyMissing = true))
        assertTrue(file.readBytes().contentEquals(changed))
        file.writeBytes(ByteArray(50))
        restore(RestoreChoice(onlyMissing = true))
        assertTrue("a damaged one is repaired", repo.pictures.read(picture)!!.contentEquals(pixels))
    }

    @Test
    fun aBackupWithoutPicturesSaysSoBesideTheDate() {
        assertEquals("No backup yet", lastBackupText(app))
        add("One", "a")
        saved(withPictures = false)
        assertFalse(said.isTextOnly)
        assertFalse(lastBackupText(app).endsWith("text only"))
        addPicture()
        saved(withPictures = false)
        assertTrue(said.isTextOnly)
        assertTrue(lastBackupText(app).startsWith("Last backup: "))
        assertTrue(lastBackupText(app).endsWith(", text only"))
        assertTrue(eraseSummary(app, 1, 0, BackupRecord.lastAt(app)).endsWith("Pictures, drawings and voice notes were left out."))
        saved()
        assertFalse(lastBackupText(app).endsWith("text only"))
    }
}
