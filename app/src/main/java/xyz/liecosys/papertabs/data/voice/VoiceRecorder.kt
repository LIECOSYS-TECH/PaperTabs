// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.media.AudioManager
import android.media.AudioFocusRequest
import android.media.AudioAttributes
import android.content.Context
import android.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.VoiceInfo
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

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
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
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

    fun momentFor(lineUuid: String) {
        val current = session?.takeUnless { it.isStopping } ?: return
        if (current.moments.size < 500) current.moments.putIfAbsent(lineUuid, (current.elapsedMs - 1_500L).coerceAtLeast(0L))
    }

    internal fun awaitEnd() {
        worker?.join(10_000L)
    }

    private fun record(app: PaperTabsApp, current: Session) {
        val machine = VoiceHardware.machine
        val store = app.repository.pictures
        val file = VoiceFile(store, current.blob, current.key)
        val levels = ArrayList<Int>()
        var input: VoiceInput? = null
        var encoder: VoiceEncoder? = null
        var startFrames = 0L
        var frames = 0L
        var failed = false
        val waiting = ArrayList<ByteArray>()
        val quiet = Quiet(app)

        fun written(): String {
            val before = current.before?.voice
            val addedMs = millisOf(frames - startFrames)
            val info = VoiceInfo(
                durationMs = millisOf(frames),
                bars = joinedBars(before?.bars.orEmpty(), before?.durationMs ?: 0L, barsOf(levels), addedMs),
                marks = before?.marks.orEmpty(),
                joins = before?.joins.orEmpty() + listOfNotNull(before?.durationMs),
                moments = before?.moments.orEmpty() + current.moments
            )
            return Picture(current.blob, Base64.encodeToString(current.key, Base64.NO_WRAP), 1, 1, file.length(), voice = info).write()
        }

        fun flush() {
            if (waiting.isEmpty()) return
            file.append(waiting)
            waiting.clear()
            VoiceInbox.keep(app, current.noteId, written(), current.before?.blob)
        }

        try {
            current.before?.let { before ->
                val oldKey = Base64.decode(before.key, Base64.NO_WRAP)
                val length = checkNotNull(before.voice).durationMs
                startFrames = VoiceFile(store, before.blob, oldKey).copyTo(file, framesAt(length + FRAME_SAMPLES * 1000L / SAMPLE_RATE))
                oldKey.fill(0)
            }
            frames = startFrames
            val rate = if (FontStyleStore.highQualityVoice.value) HIGH_BIT_RATE else CLEAR_BIT_RATE
            encoder = machine.encoder(rate)
            val buffer = ShortArray(SAMPLES_A_LEVEL)
            while (!current.isStopping && frames < LONGEST_FRAMES) {
                if (current.isPaused) {
                    if (input != null) {
                        input.release()
                        input = null
                        quiet.letGo()
                        state.update { it?.copy(isWaiting = false) }
                    }
                    flush()
                    Thread.sleep(40)
                    continue
                }
                val mic = input ?: machine.input().also {
                    input = it
                    quiet.ask()
                }
                val count = mic.read(buffer)
                if (count < 0) throw java.io.IOException("The microphone stopped.")
                if (count == 0) {
                    Thread.sleep(5)
                    continue
                }
                if (mic.isSilenced != (state.value?.isWaiting == true)) {
                    val isWaiting = !(state.value?.isWaiting ?: false)
                    state.update { it?.copy(isWaiting = isWaiting) }
                    if (isWaiting) {
                        flush()
                        PaperSonarController.show(app.getString(R.string.voice_mic_taken), key = "voice-mic")
                    }
                }
                if (mic.isSilenced) continue
                val level = loudness(buffer, count)
                levels += level
                for (frame in encoder.encode(buffer, count)) {
                    waiting += frame
                    frames++
                    if (waiting.size >= CHUNK_FRAMES) flush()
                }
                current.elapsedMs = millisOf(frames)
                val shown = levels.takeLast(LIVE_LEVELS)
                state.update { it?.copy(elapsedMs = current.elapsedMs, levels = shown) }
            }
            encoder.finish().forEach {
                waiting += it
                frames++
            }
            flush()
        } catch (problem: Exception) {
            failed = true
            runCatching { flush() }
        } finally {
            input?.release()
            quiet.letGo()
            encoder?.release()
        }
        if (current.isThrownAway || frames == startFrames) {
            VoiceInbox.drop(app, current.blob)
            store.delete(listOf(current.blob))
        } else {
            runCatching { VoiceInbox.keep(app, current.noteId, written(), current.before?.blob) }
        }
        current.key.fill(0)
        synchronized(this) {
            session = null
            state.value = null
        }
        if (failed) PaperSonarController.show(app.getString(R.string.voice_record_failed), tone = SonarTone.DESTRUCTIVE)
        VoiceInbox.deliver(app, saysWaiting = true)
    }
}
