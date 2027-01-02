// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Base64
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone

internal const val CLEAR_BIT_RATE = 32_000
internal const val HIGH_BIT_RATE = 128_000
internal const val LIVE_LEVELS = 80
private const val SAMPLES_A_LEVEL = SAMPLE_RATE / 20
private const val LONGEST_FRAMES = 6L * 60L * 60L * SAMPLE_RATE / FRAME_SAMPLES

data class Recording(
    val blob: String,
    val noteId: Long,
    val elapsedMs: Long = 0L,
    val levels: List<Int> = emptyList(),
    val isPaused: Boolean = false,
    val isStopping: Boolean = false,
    val isWaiting: Boolean = false,
    val continues: String? = null
)

private class Quiet(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        )
        .build()

    fun ask() {
        runCatching { audio?.requestAudioFocus(request) }
    }

    fun letGo() {
        runCatching { audio?.abandonAudioFocusRequest(request) }
    }
}

object VoiceRecorder {
    private val state = MutableStateFlow<Recording?>(null)
    val live = state.asStateFlow()

    private class Session(val blob: String, val key: ByteArray, val noteId: Long, val before: Picture?) {
        @Volatile
        var isPaused = false

        @Volatile
        var isStopping = false

        @Volatile
        var isThrownAway = false
        val moments = ConcurrentHashMap<String, Long>()

        @Volatile
        var elapsedMs = 0L
    }

    @Volatile
    private var session: Session? = null
    private var worker: Thread? = null

    internal var longestFrames = LONGEST_FRAMES

    @Synchronized
    fun start(context: Context, noteId: Long, continuing: Picture? = null): Boolean {
        if (session != null) return false
        val app = context.applicationContext as PaperTabsApp
        val store = app.repository.pictures
        VoicePlayer.stop()
        val blob = store.newName()
        val key = store.newKey()
        val next = Session(blob, key, noteId, continuing)
        next.elapsedMs = continuing?.voice?.durationMs ?: 0L
        session = next
        state.value = Recording(blob, noteId, next.elapsedMs, continues = continuing?.blob)
        VoiceService.start(app)
        worker = Thread({ record(app, next) }, "voice-recorder").also { it.start() }
        return true
    }

    fun pause() = setPaused(true)

    fun resume() = setPaused(false)

    private fun setPaused(isPaused: Boolean) {
        val current = session?.takeUnless { it.isStopping } ?: return
        current.isPaused = isPaused
        state.update { it?.copy(isPaused = isPaused) }
    }

    @Synchronized
    fun stop() {
        val current = session ?: return
        current.isStopping = true
        state.update { it?.copy(isStopping = true) }
    }

    @Synchronized
    fun discard() {
        session?.isThrownAway = true
        stop()
    }

    @Synchronized
    fun discardFor(noteId: Long) {
        if (session?.noteId == noteId) discard()
    }

    fun momentFor(lineUuid: String) {
        val current = session?.takeUnless { it.isStopping } ?: return
        if (current.moments.size < 500) current.moments.putIfAbsent(lineUuid, (current.elapsedMs - 1_500L).coerceAtLeast(0L))
    }

    internal fun awaitEnd() {
        worker?.join(10_000L)
    }

    private class Take(val app: PaperTabsApp, val session: Session) {
        val store = app.repository.pictures
        val file = VoiceFile(store, session.blob, session.key)
        val levels = ArrayList<Int>()
        val loudness = Loudness()
        val waiting = ArrayList<ByteArray>()
        val quiet = Quiet(app)
        var input: VoiceInput? = null
        var startFrames = 0L
        var frames = 0L
        private var before = session.before
        private var copy: FutureTask<Long>? = null
        val isEmpty get() = frames == startFrames

        fun written(): String {
            val before = before?.voice
            val info = VoiceInfo(
                durationMs = millisOf(frames),
                bars = joinedBars(before?.bars.orEmpty(), before?.durationMs ?: 0L, loudness.bars(), millisOf(frames - startFrames)),
                marks = before?.marks.orEmpty(),
                joins = before?.joins.orEmpty() + listOfNotNull(before?.durationMs),
                moments = before?.moments.orEmpty() + session.moments
            )
            return Picture(session.blob, Base64.encodeToString(session.key, Base64.NO_WRAP), 1, 1, file.length(), voice = info).write()
        }

        fun keep() = VoiceInbox.keep(app, session.noteId, written(), before?.blob)

        fun flush(isLast: Boolean = false) {
            if (session.isThrownAway) waiting.clear()
            if (waiting.isEmpty() || !isOldPartReady(isLast)) return
            file.append(waiting)
            waiting.clear()
            keep()
        }

        fun add(frame: ByteArray) {
            waiting += frame
            frames++
        }

        fun continueBefore(before: Picture) {
            val key = Base64.decode(before.key, Base64.NO_WRAP)
            val wanted = framesAt(checkNotNull(before.voice).durationMs + FRAME_SAMPLES * 1000L / SAMPLE_RATE)
            val old = VoiceFile(store, before.blob, key)
            startFrames = minOf(old.frameCount(), wanted)
            frames = startFrames
            copy = FutureTask {
                try {
                    old.copyTo(file, wanted)
                } finally {
                    key.fill(0)
                }
            }.also { Thread(it, "voice-copy").start() }
        }

        private fun isOldPartReady(isLast: Boolean): Boolean {
            val running = copy ?: return true
            if (!isLast && !running.isDone) return false
            val isCopied = startFrames > 0L && runCatching { running.get() }.getOrNull() == startFrames
            copy = null
            if (!isCopied) startNewRecording()
            return true
        }

        private fun startNewRecording() {
            val skipped = millisOf(startFrames)
            store.delete(listOf(session.blob))
            before = null
            frames -= startFrames
            startFrames = 0L
            session.elapsedMs = millisOf(frames)
            session.moments.replaceAll { _, at -> (at - skipped).coerceAtLeast(0L) }
            PaperSonarController.show(app.getString(R.string.voice_old_part_unreadable), tone = SonarTone.WARNING)
        }

        fun awaitCopy() {
            copy?.let { runCatching { it.get() } }
            copy = null
        }

        fun letGoOfMicrophone() {
            input?.release()
            input = null
            quiet.letGo()
        }
    }

    private fun record(app: PaperTabsApp, current: Session) {
        val take = Take(app, current)
        var encoder: VoiceEncoder? = null
        var failed = false
        try {
            current.before?.let(take::continueBefore)
            encoder = VoiceHardware.machine.encoder(if (AppSettings.highQualityVoice.value) HIGH_BIT_RATE else CLEAR_BIT_RATE)
            listen(take, encoder)
            encoder.finish().forEach(take::add)
            take.flush(isLast = true)
        } catch (problem: Exception) {
            failed = true
            runCatching { take.flush(isLast = true) }
        } finally {
            take.letGoOfMicrophone()
            encoder?.release()
        }
        finish(take, failed)
    }

    private fun listen(take: Take, encoder: VoiceEncoder) {
        val current = take.session
        val buffer = ShortArray(SAMPLES_A_LEVEL)
        while (!current.isStopping && take.frames < longestFrames) {
            if (current.isPaused) {
                if (take.input != null) {
                    take.letGoOfMicrophone()
                    state.update { it?.copy(isWaiting = false) }
                }
                take.flush()
                Thread.sleep(40)
                continue
            }
            val microphone = take.input ?: VoiceHardware.machine.input().also {
                take.input = it
                take.quiet.ask()
            }
            val count = microphone.read(buffer)
            if (count < 0) throw IOException("The microphone stopped.")
            if (count == 0) {
                Thread.sleep(5)
                continue
            }
            noticeSilence(take, microphone.isSilenced)
            if (!microphone.isSilenced) hear(take, encoder, buffer, count)
        }
    }

    private fun noticeSilence(take: Take, isSilenced: Boolean) {
        if (isSilenced == (state.value?.isWaiting == true)) return
        state.update { it?.copy(isWaiting = isSilenced) }
        if (!isSilenced) return
        take.flush()
        PaperSonarController.show(take.app.getString(R.string.voice_mic_taken), key = "voice-mic")
    }

    private fun hear(take: Take, encoder: VoiceEncoder, buffer: ShortArray, count: Int) {
        val strength = strength(buffer, count)
        take.loudness.add(strength)
        take.levels += loudness(strength)
        for (frame in encoder.encode(buffer, count)) {
            take.add(frame)
            if (take.waiting.size >= CHUNK_FRAMES) take.flush()
        }
        take.session.elapsedMs = millisOf(take.frames)
        val shown = take.levels.takeLast(LIVE_LEVELS)
        state.update { it?.copy(elapsedMs = take.session.elapsedMs, levels = shown) }
    }

    private fun finish(take: Take, failed: Boolean) {
        val current = take.session
        take.awaitCopy()
        if (current.isThrownAway || take.isEmpty) {
            VoiceInbox.drop(take.app, current.blob)
            take.store.delete(listOf(current.blob))
        } else {
            runCatching { take.keep() }
        }
        current.key.fill(0)
        synchronized(this) {
            session = null
            state.value = null
        }
        if (!failed && !current.isStopping && !take.isEmpty) {
            PaperSonarController.show(take.app.getString(R.string.voice_full_length), tone = SonarTone.WARNING)
        }
        if (failed && !current.isThrownAway) {
            val problem = if (take.isEmpty) R.string.voice_record_nothing else R.string.voice_record_failed
            PaperSonarController.show(take.app.getString(problem), tone = SonarTone.DESTRUCTIVE)
        }
        VoiceInbox.deliver(take.app, saysWaiting = true)
    }
}
