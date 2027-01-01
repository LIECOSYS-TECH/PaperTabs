package xyz.liecosys.papertabs.data.voice

import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureLine
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.data.repository.cleanupExpiredDestructNotes
import xyz.liecosys.papertabs.data.repository.createFolder
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.getAllNotesOnce
import xyz.liecosys.papertabs.data.repository.getNoteWithLines
import xyz.liecosys.papertabs.data.repository.permanentlyDelete
import xyz.liecosys.papertabs.data.repository.setDestruct
import xyz.liecosys.papertabs.data.repository.setLocked
import xyz.liecosys.papertabs.data.repository.tidyUp
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.FakeVoiceMachine
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.voice.noteFromAudio

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val repo get() = app.repository
    private lateinit var machine: FakeVoiceMachine

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun setUp() {
        waitForVault(app)
        shadowOf(app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).setIsDeviceSecure(true)
        machine = FakeVoiceMachine.install()
    }

    @After
    fun forget() {
        VoicePlayer.stop()
        VoiceRecorder.discard()
        waitUntil("recorder ended") { VoiceRecorder.live.value == null }
        LockedNoteVault.wipe(app)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun note(vararg lines: String, locked: Boolean = false): Long = offMain {
        repo.createNewNote().also { id ->
            repo.saveNote(id, "Title", "#CBE1F5", lines.mapIndexed { at, text -> NoteLineEntity(noteId = id, text = text, lineOrder = at) })
            if (locked) repo.setLocked(id, true)
        }
    }

    private fun lines(id: Long) = offMain { repo.getNoteWithLines(id) }!!.sortedLines()

    private fun voices(id: Long) = lines(id).mapNotNull { it.picture?.let(Picture::read) }

    private fun record(id: Long, frames: Int, continuing: Picture? = null) {
        assertTrue(VoiceRecorder.start(app, id, continuing))
        machine.hear(frames)
        waitUntil("heard") { machine.toHear == 0 }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
    }

    private fun fileOf(voice: Picture) = VoiceFile(repo.pictures, voice.blob, Base64.decode(voice.key, Base64.NO_WRAP))

    @Test
    fun aFileKeepsEveryFrameAndRepairsACutEnd() {
        val store = repo.pictures
        val name = store.newName()
        val key = store.newKey()
        val file = VoiceFile(store, name, key)
        val first = List(86) { byteArrayOf(it.toByte(), 7) }
        val second = List(3) { byteArrayOf(it.toByte()) }
        file.append(first)
        val whole = store.file(name).length()
        file.append(second)
        store.file(name).setWritable(true)
        java.io.RandomAccessFile(store.file(name), "rw").use { it.setLength(it.length() - 5) }
        assertEquals(86L, file.frameCount())
        file.append(second)
        assertEquals(89L, file.frameCount())
        assertTrue(store.file(name).length() > whole)
        val read = file.chunks().flatMap(file::read)
        (first + second).zip(read).forEach { (a, b) -> assertArrayEquals(a, b) }
        val stored = store.file(name).readBytes()
        store.file(name).writeBytes(stored.also { it[40] = (it[40] + 1).toByte() })
        assertThrows(Exception::class.java) { file.read(file.chunks().first()) }
    }

    @Test
    fun aVoiceNoteSurvivesBeingWritten() {
        val info = VoiceInfo(61_000L, "0123", listOf(5L, 900L), listOf(30_000L), mapOf("a-b" to 1_200L))
        val picture = Picture(
            repo.pictures.newName(),
            Base64.encodeToString(repo.pictures.newKey(), Base64.NO_WRAP),
            1,
            1,
            99L,
            voice = info
        )
        assertEquals(picture, Picture.read(picture.write()))
        assertTrue(Picture.read(picture.write())!!.isVoice)
    }

    @Test
    fun aRecordingBecomesALineAndTheSoundIsNotReadable() {
        val id = note("before", "")
        record(id, 200)
        val all = lines(id)
        assertEquals(listOf("before", "", ""), all.map { it.text })
        val voice = voices(id).single()
        assertEquals(millisOf(200), voice.voice!!.durationMs)
        assertEquals(200L, fileOf(voice).frameCount())
        assertFalse(String(repo.pictures.file(voice.blob).readBytes(), Charsets.ISO_8859_1).contains("\u0001\u0002\u0003"))
        assertTrue(VoiceInbox.blobs(app).isEmpty())
        assertEquals(0, machine.micsOpen.get())
    }

    @Test
    fun recordingMoreGoesToTheEndOfTheSameNote() {
        val id = note("")
        record(id, 100)
        record(id, 50, voices(id).single())
        val voice = voices(id).single()
        assertEquals(millisOf(150), voice.voice!!.durationMs)
        assertEquals(listOf(millisOf(100)), voice.voice!!.joins)
        assertEquals(150L, fileOf(voice).frameCount())
    }

    @Test
    fun theMicrophoneListensWhileTheOldPartIsCopied() {
        val id = note("")
        record(id, 200)
        val old = voices(id).single()
        assertTrue(VoiceRecorder.start(app, id, old))
        machine.hear(3)
        waitUntil("heard") { machine.toHear == 0 }
        assertEquals(millisOf(203), VoiceRecorder.live.value!!.elapsedMs)
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertEquals(203L, fileOf(voices(id).single()).frameCount())
    }

    @Test
    fun anOldPartThatCannotBeReadLosesNothingNew() {
        val id = note("")
        record(id, 100)
        val old = voices(id).single()
        val stored = repo.pictures.file(old.blob)
        stored.setWritable(true)
        java.io.RandomAccessFile(stored, "rw").use {
            it.seek(40)
            it.write(ByteArray(8))
        }
        record(id, 90, old)
        val both = voices(id)
        assertEquals(2, both.size)
        assertTrue(both.any { it.blob == old.blob })
        val new = both.single { it.blob != old.blob }
        assertEquals(90L, fileOf(new).frameCount())
        assertEquals(millisOf(90), new.voice!!.durationMs)
        assertFalse(VoiceExport.isWhole(repo.pictures, old))
    }

    private fun framesOf(voice: Picture) = fileOf(voice).let { file -> file.chunks().flatMap(file::read) }

    @Test
    fun aCutKeepsExactlyTheChosenFrames() {
        val id = note("")
        record(id, 400)
        val old = voices(id).single()
        val all = framesOf(old)
        val from = millisOf(100) + 1
        val to = millisOf(250) + 1
        val info = old.voice!!.copy(marks = listOf(millisOf(50), millisOf(120), millisOf(300)), moments = mapOf("a" to millisOf(40), "b" to millisOf(200)))
        val inside = cutVoice(repo.pictures, old.copy(voice = info), from, to, keepsInside = true)
        assertEquals(all.subList(100, 250).map { it.toList() }, framesOf(inside).map { it.toList() })
        assertEquals(millisOf(150), inside.voice!!.durationMs)
        assertEquals(1, inside.voice.marks.size)
        assertEquals(setOf("b"), inside.voice.moments.keys)
        val outside = cutVoice(repo.pictures, old.copy(voice = info), from, to, keepsInside = false)
        assertEquals((all.take(100) + all.drop(250)).map { it.toList() }, framesOf(outside).map { it.toList() })
        assertEquals(listOf(millisOf(50), millisOf(150)), outside.voice!!.marks)
        assertEquals(listOf(millisOf(100)), outside.voice.joins)
        assertEquals(old.voice.bars.length, outside.voice.bars.length)
        assertNotEquals(old.key, outside.key)
        assertTrue(repo.pictures.file(old.blob).isFile)
    }

    @Test
    fun aCutThatCannotBeReadLeavesNothingBehind() {
        val id = note("")
        record(id, 200)
        val old = voices(id).single()
        val before = repo.pictures.file(old.blob).parentFile!!.list()!!.size
        val wrongKey = old.copy(key = Base64.encodeToString(ByteArray(64), Base64.NO_WRAP))
        assertThrows(Exception::class.java) { cutVoice(repo.pictures, wrongKey, 0L, millisOf(100), keepsInside = true) }
        assertEquals(before, repo.pictures.file(old.blob).parentFile!!.list()!!.size)
    }

    @Test
    fun aMissingOldPartIsNotReplacedByTheNewOne() {
        val id = note("")
        record(id, 100)
        val old = voices(id).single()
        repo.pictures.file(old.blob).delete()
        record(id, 90, old)
        assertEquals(2, voices(id).size)
        assertEquals(millisOf(90), voices(id).single { it.blob != old.blob }.voice!!.durationMs)
    }

    @Test
    fun theHeadsetPausesAndPlaysWithoutTheTitle() {
        val id = note("")
        record(id, 90)
        VoicePlayer.load(app, voices(id).single(), id, false)
        val control = org.robolectric.Robolectric.buildService(VoiceService::class.java).create()
        VoicePlayer.play()
        control.startCommand(0, 1)
        val session = VoiceService::class.java.getDeclaredField("buttons").apply { isAccessible = true }
            .get(control.get()) as android.media.session.MediaSession
        assertTrue(session.isActive)
        val title = session.controller.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
        if (title != null) assertEquals(app.getString(R.string.voice_note), title)
        control.destroy()
        VoicePlayer.stop()
    }

    @Test
    fun recordingMoreLeavesACopyOfTheNoteAlone() {
        val id = note("")
        record(id, 100)
        val first = voices(id).single()
        record(id, 50, first)
        assertEquals(100L, fileOf(first).frameCount())
        VoiceRecorder.start(app, id, voices(id).single())
        machine.hear(20)
        waitUntil("heard") { machine.toHear == 0 }
        VoiceRecorder.discard()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertEquals(millisOf(150), voices(id).single().voice!!.durationMs)
        assertEquals(150L, fileOf(voices(id).single()).frameCount())
    }

    @Test
    fun aPauseLetsTheMicrophoneGo() {
        val id = note("")
        VoiceRecorder.start(app, id)
        machine.hear(20)
        waitUntil("heard") { machine.toHear == 0 && machine.micsOpen.get() == 1 }
        VoiceRecorder.pause()
        waitUntil("mic let go") { machine.micsOpen.get() == 0 }
        assertTrue(VoiceRecorder.live.value!!.isPaused)
        machine.hear(10)
        Thread.sleep(120)
        assertEquals(10 * FRAME_SAMPLES, machine.toHear)
        VoiceRecorder.resume()
        waitUntil("goes on") { machine.toHear == 0 }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertEquals(millisOf(30), voices(id).single().voice!!.durationMs)
    }

    @Test
    fun recordingAsksOtherSoundsToPauseAndLetsThemGoOn() {
        val audio = org.robolectric.Shadows.shadowOf(app.getSystemService(android.media.AudioManager::class.java))
        val id = note("one")
        assertTrue(VoiceRecorder.start(app, id))
        waitUntil("asked") { audio.lastAudioFocusRequest?.durationHint == android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE }
        val first = audio.lastAudioFocusRequest.audioFocusRequest
        machine.hear(20)
        waitUntil("heard") { machine.toHear == 0 }
        VoiceRecorder.pause()
        waitUntil("let go") { audio.lastAbandonedAudioFocusRequest === first }
        VoiceRecorder.resume()
        waitUntil("open again") { machine.micsOpen.get() == 1 }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertEquals(1, voices(id).size)
    }

    @Test
    fun aTakenMicrophoneAddsNoSilenceAndTheRecordingGoesOnAfterwards() {
        val id = note("one")
        assertTrue(VoiceRecorder.start(app, id))
        machine.hear(40)
        waitUntil("heard") { machine.toHear == 0 }
        machine.isMicTaken = true
        machine.hear(60)
        waitUntil("waits") { machine.toHear == 0 && VoiceRecorder.live.value?.isWaiting == true }
        val before = VoiceRecorder.live.value!!.elapsedMs
        machine.isMicTaken = false
        machine.hear(20)
        waitUntil("goes on") {
            machine.toHear == 0 && VoiceRecorder.live.value?.isWaiting == false && VoiceRecorder.live.value!!.elapsedMs > before
        }
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertTrue("${voices(id).single().voice!!.durationMs}", voices(id).single().voice!!.durationMs in millisOf(50)..millisOf(66))
    }

    @Test
    fun aDiscardedRecordingLeavesNothing() {
        val id = note("")
        VoiceRecorder.start(app, id)
        machine.hear(200)
        waitUntil("heard") { machine.toHear == 0 }
        val blob = VoiceRecorder.live.value!!.blob
        VoiceRecorder.discard()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        assertTrue(voices(id).isEmpty())
        assertFalse(repo.pictures.file(blob).exists())
        assertTrue(VoiceInbox.blobs(app).isEmpty())
    }

    @Test
    fun aBusyMicrophoneFailsWithoutLeavingAnything() {
        val id = note("")
        machine.isMicBusy = true
        VoiceRecorder.start(app, id)
        waitUntil("ended") { VoiceRecorder.live.value == null }
        assertTrue(voices(id).isEmpty())
        assertTrue(VoiceInbox.blobs(app).isEmpty())
    }

    @Test
    fun aLockedNoteWaitsForItsKeyAndIsWrapped() {
        LockedNoteVault.unseal(app)
        val id = note("secret", locked = true)
        VoiceRecorder.start(app, id)
        machine.hear(100)
        waitUntil("heard") { machine.toHear == 0 }
        LockedNoteVault.seal()
        VoiceRecorder.stop()
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        assertEquals(1, VoiceInbox.blobs(app).size)
        assertTrue(VoiceInbox.isWaitingFor(app, id))
        offMain { repo.tidyUp() }
        assertTrue(repo.pictures.file(VoiceInbox.blobs(app).single()).isFile)
        LockedNoteVault.unseal(app)
        offMain { VoiceInbox.deliverNow(app) }
        assertTrue(VoiceInbox.blobs(app).isEmpty())
        assertEquals(1, voices(id).size)
        assertTrue(
            offMain { app.database.noteDao().getLinesForNote(id) }.filter { it.text.isNotEmpty() }.all {
                LockedNoteVault.isWrapped(PictureLine.body(it.text))
            }
        )
    }

    @Test
    fun aRecordingCutOffByACrashComesBack() {
        val id = note("")
        val store = repo.pictures
        val key = store.newKey()
        val name = store.newName()
        VoiceFile(store, name, key).append(List(86) { byteArrayOf(4) })
        VoiceInbox.keep(app, id, Picture(name, Base64.encodeToString(key, Base64.NO_WRAP), 1, 1, 1L, voice = VoiceInfo(0L, "0")).write())
        offMain { VoiceInbox.deliverNow(app) }
        assertEquals(millisOf(86), voices(id).single().voice!!.durationMs)
    }

    @Test
    fun aDeletedNoteDoesNotTakeTheRecordingWithIt() {
        record(987_654L, 90)
        val notes = offMain { repo.getAllNotesOnce() }
        assertEquals(1, notes.flatMap { it.lines }.count { it.picture != null })
    }

    @Test
    fun playingRunsToTheEndAndStartsOver() {
        val id = note("")
        record(id, 100)
        val voice = voices(id).single()
        VoicePlayer.toggle(app, voice, id, false)
        waitUntil("played") { VoicePlayer.now.value?.isPlaying == false }
        assertEquals(100 * FRAME_SAMPLES, machine.played.get())
        assertEquals(voice.voice!!.durationMs, VoicePlayer.now.value!!.positionMs)
        assertEquals(listOf(true), machine.isFinishedWell)
        assertEquals(0L, VoicePlayer.place(app, voice.blob))
        VoicePlayer.toggle()
        waitUntil("played again") { machine.played.get() == 200 * FRAME_SAMPLES }
    }

    @Test
    fun jumpingSpeedAndPlaceWork() {
        val id = note("")
        record(id, 1_000)
        val voice = voices(id).single()
        VoicePlayer.load(app, voice, id, false)
        VoicePlayer.seek(10_000L)
        VoicePlayer.jump(-5_000L)
        assertEquals(5_000L, VoicePlayer.now.value!!.positionMs)
        VoicePlayer.nextSpeed()
        machine.isSpeakerHeld = true
        VoicePlayer.play()
        waitUntil("speed set") { machine.speeds.isNotEmpty() }
        assertEquals(1.25f, machine.speeds.first())
        VoicePlayer.stop()
        machine.isSpeakerHeld = false
        VoicePlayer.awaitEnd()
        assertNull(VoicePlayer.now.value)
        assertTrue(VoicePlayer.place(app, voice.blob) in 4_000L..5_100L)
    }

    @Test
    fun leavingStopsOnlyLockedNotes() {
        val id = note("")
        record(id, 100)
        val voice = voices(id).single()
        machine.isSpeakerHeld = true
        VoicePlayer.toggle(app, voice, id, false)
        VoicePlayer.forgetIfLocked()
        assertNotNull(VoicePlayer.now.value)
        VoicePlayer.stop()
        VoicePlayer.toggle(app, voice, id, true)
        VoicePlayer.forgetIfLocked()
        assertNull(VoicePlayer.now.value)
        machine.isSpeakerHeld = false
    }

    @Test
    fun anAudioFileIsReadAndABrokenOneLeavesNothing() {
        val before = folderSize()
        assertThrows(Exception::class.java) {
            offMain { VoiceImport.read(app, repo.pictures, Uri.parse("content://x/broken"), CLEAR_BIT_RATE) }
        }
        assertEquals(before, folderSize())
        val voice = Picture.read(offMain { VoiceImport.read(app, repo.pictures, Uri.parse("content://x/song"), CLEAR_BIT_RATE) })!!
        assertEquals(millisOf(100), voice.voice!!.durationMs)
    }

    private fun folderSize() = File(repo.pictures.file(repo.pictures.newName()).parent!!).listFiles().orEmpty().size

    @Test
    fun aSharedCopyIsARealAudioFile() {
        val id = note("")
        record(id, 90)
        val bytes = java.io.ByteArrayOutputStream().also { VoiceExport.write(repo.pictures, voices(id).single(), it) }.toByteArray()
        assertTrue(VoiceExport.isWhole(repo.pictures, voices(id).single()))
        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xF1.toByte(), bytes[1])
        var at = 0
        var frames = 0
        while (at < bytes.size) {
            val size = ((bytes[at + 3].toInt() and 3) shl 11) or ((bytes[at + 4].toInt() and 0xFF) shl 3) or ((bytes[at + 5].toInt() and 0xE0) shr 5)
            at += size
            frames++
        }
        assertEquals(90, frames)
        assertEquals(bytes.size, at)
    }

    @Test
    fun theServiceStopsOnlyForTheLastStart() {
        val control = org.robolectric.Robolectric.buildService(VoiceService::class.java).create()
        control.get().onStartCommand(null, 0, 7)
        assertEquals(7, shadowOf(control.get()).stopSelfId)
    }

    private fun startRecording(id: Long) {
        assertTrue(VoiceRecorder.start(app, id))
        machine.hear(200)
        waitUntil("heard") { machine.toHear == 0 && VoiceInbox.isWaitingFor(app, id) }
    }

    private fun allPictures() = offMain { repo.getAllNotesOnce() }.flatMap { it.lines }.count { it.picture != null }

    private fun assertNothingLeft() {
        waitUntil("ended") { VoiceRecorder.live.value == null }
        offMain { repo.saves.awaitIdle(10_000) }
        offMain { VoiceInbox.deliverNow(app) }
        assertEquals(0, allPictures())
        assertTrue(VoiceInbox.blobs(app).isEmpty())
        assertEquals(0, folderSize())
    }

    @Test
    fun aBurnedNoteTakesItsRunningRecordingWithIt() {
        for (locked in listOf(false, true)) {
            LockedNoteVault.unseal(app)
            val id = note("secret", locked = locked)
            startRecording(id)
            offMain { repo.setDestruct(id, System.currentTimeMillis() - 1, null) }
            offMain { repo.cleanupExpiredDestructNotes() }
            assertNothingLeft()
        }
    }

    @Test
    fun aRecordingOfALockedNoteNeverComesBackUnlocked() {
        LockedNoteVault.unseal(app)
        val id = note("secret", locked = true)
        startRecording(id)
        offMain { repo.permanentlyDelete(id) }
        assertNothingLeft()
        val gone = note("secret", locked = true)
        startRecording(gone)
        offMain { app.database.noteDao().permanentlyDeleteById(gone) }
        VoiceRecorder.stop()
        assertNothingLeft()
    }

    @Test
    fun lockingANoteWhilePlayingStopsItOnLeaving() {
        val id = note("")
        record(id, 100)
        machine.isSpeakerHeld = true
        VoicePlayer.toggle(app, voices(id).single(), id, false)
        LockedNoteVault.unseal(app)
        offMain { repo.setLocked(id, true) }
        VoicePlayer.forgetIfLocked()
        assertNull(VoicePlayer.now.value)
        offMain { repo.setLocked(id, false) }
        VoicePlayer.toggle(app, voices(id).single(), id, true)
        offMain { repo.setLocked(id, true) }
        offMain { repo.setLocked(id, false) }
        VoicePlayer.forgetIfLocked()
        assertNotNull(VoicePlayer.now.value)
        machine.isSpeakerHeld = false
    }

    @Test
    fun erasingEverythingWhileRecordingLeavesNothing() {
        val id = note("one")
        startRecording(id)
        machine.hear(5_000)
        offMain { app.performFullWipe(app) }
        assertNull(VoiceRecorder.live.value)
        assertTrue(VoiceInbox.blobs(app).isEmpty())
        Thread.sleep(100)
        assertFalse(app.filesDir.walk().any { it.isFile && it.length() > 0 && it.path.contains("pictures") })
    }

    @Test
    fun impossibleSoundIsRefused() {
        for (rate in listOf(-1, 0, 1, Int.MAX_VALUE)) assertThrows(java.io.IOException::class.java) { Resampler.of(rate, 1) }
        for (channels in listOf(-1, 0, 200)) assertThrows(java.io.IOException::class.java) { Resampler.of(48_000, channels) }
        for (rate in listOf(8_000, 44_100, 48_000, 192_000)) Resampler.of(rate, 2)
    }

    @Test
    fun aFileThatNeedsTooMuchMemoryLeavesNothing() {
        VoiceHardware.machine = object : VoiceMachine by machine {
            override fun readFile(context: Context, uri: Uri, onSound: (ShortArray, Int) -> Unit) {
                repeat(200) { onSound(ShortArray(FRAME_SAMPLES), FRAME_SAMPLES) }
                throw OutOfMemoryError()
            }
        }
        val before = folderSize()
        assertThrows(Throwable::class.java) {
            offMain { VoiceImport.read(app, repo.pictures, Uri.parse("content://x/song"), CLEAR_BIT_RATE) }
        }
        assertEquals(before, folderSize())
    }

    private fun playLooped(change: () -> Unit = {}): Picture {
        val id = note("one")
        record(id, 200)
        val voice = voices(id).single()
        machine.played.set(0)
        VoicePlayer.load(app, voice, id, false)
        VoicePlayer.switchLoop()
        change()
        VoicePlayer.play()
        return voice
    }

    @Test
    fun aLoopPlaysAgainWithoutStoppingAndEndsWhenSwitchedOff() {
        val voice = playLooped()
        val once = 200 * FRAME_SAMPLES
        waitUntil("three times") { machine.played.get() > 3 * once }
        assertTrue(VoicePlayer.now.value!!.isPlaying)
        assertTrue("${machine.isFinishedWell}", machine.isFinishedWell.isEmpty())
        assertTrue("${VoicePlayer.now.value}", VoicePlayer.now.value!!.positionMs in 0..voice.voice!!.durationMs)
        VoicePlayer.pause()
        assertTrue(VoicePlayer.now.value!!.isLooping)
        VoicePlayer.play()
        VoicePlayer.switchLoop()
        waitUntil("ended", runTimers = true) { VoicePlayer.now.value?.isPlaying == false }
        assertEquals(voice.voice.durationMs, VoicePlayer.now.value!!.positionMs)
    }

    @Test
    fun aLoopOfOnlySilenceEndsWhenSilenceIsSkipped() {
        machine.voiceLoudness = { 0 }
        playLooped { VoicePlayer.switchSkipping() }
        waitUntil("ended", runTimers = true) { VoicePlayer.now.value?.isPlaying == false }
    }

    @Test
    fun anotherVoiceNoteStartsWithoutTheLoop() {
        playLooped()
        val id = note("two")
        VoicePlayer.stop()
        record(id, 100)
        VoicePlayer.load(app, voices(id).single(), id, false)
        assertFalse(VoicePlayer.now.value!!.isLooping)
    }

    @Test
    fun aRecordingThatReachesItsLengthSaysSoAndIsKept() {
        val usual = VoiceRecorder.longestFrames
        VoiceRecorder.longestFrames = 40
        try {
            val id = note("one")
            assertTrue(VoiceRecorder.start(app, id))
            machine.hear(90)
            waitUntil("ended") { VoiceRecorder.live.value == null }
            offMain { repo.saves.awaitIdle(10_000) }
            assertEquals(1, voices(id).size)
            assertTrue(PaperSonarController.toasts.value.any { it.message == "Recording stopped at 6 hours. What was recorded is kept." })
        } finally {
            VoiceRecorder.longestFrames = usual
        }
    }

    @Test
    fun sharedAudioGoesToTheLastFolder() {
        val folder = offMain { repo.createFolder("Work") }
        AppSettings.quickFolder.set(app, folder)
        val (id, failed) = offMain { noteFromAudio(app, repo, listOf(Uri.parse("content://somewhere/sound"))) }
        AppSettings.quickFolder.set(app, null)
        assertEquals(0, failed)
        assertEquals(folder, offMain { repo.getNoteRow(checkNotNull(id)) }?.folderId)
    }
}
