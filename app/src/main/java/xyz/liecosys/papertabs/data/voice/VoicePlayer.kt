// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone

internal val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
internal val SLEEP_MINUTES = listOf(0, 5, 15, 30, 60)
private const val QUIET = 300.0
private const val QUIET_FRAMES_KEPT = 12
private const val LOUDER_GAIN = 2.6f
private const val LONGEST_AT_EAR_MS = 60 * 60 * 1000L
internal const val VOICE_PLACES = "papertabs_voice_places"

data class Playing(
    val blob: String,
    val noteId: Long,
    val isLocked: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val bars: String,
    val isPlaying: Boolean = false,
    val speed: Float = 1f,
    val skipsSilence: Boolean = false,
    val isLouder: Boolean = false,
    val isLooping: Boolean = false,
    val sleepMinutes: Int = 0,
    val isAtEar: Boolean = false
)

internal fun louder(pcm: ShortArray) {
    for (i in pcm.indices) {
        val x = pcm[i] * LOUDER_GAIN / 32_768f
        pcm[i] = (x / (1f + abs(x)) * (1f + 1f / LOUDER_GAIN) * 32_767f).toInt().coerceIn(-32_768, 32_767).toShort()
    }
}

private fun isQuiet(pcm: ShortArray): Boolean {
    if (pcm.isEmpty()) return false
    var sum = 0.0
    for (sample in pcm) sum += sample.toDouble() * sample
    return sqrt(sum / pcm.size) < QUIET
}

object VoicePlayer {
    private val state = MutableStateFlow<Playing?>(null)
    val now = state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var app: PaperTabsApp? = null
    private var key: ByteArray? = null

    @Volatile
    private var run = 0
    private var worker: Thread? = null
    private var sleepAt = 0L
    private var focus: AudioFocusRequest? = null
    private var noisy: BroadcastReceiver? = null
    private var ear: SensorEventListener? = null
    private var dark: PowerManager.WakeLock? = null
    private val sleeper = Runnable {
        pause()
        state.update { it?.copy(sleepMinutes = 0) }
    }

    fun place(context: Context, blob: String): Long = context.getSharedPreferences(VOICE_PLACES, Context.MODE_PRIVATE).getLong(blob, 0L)

    private fun rememberPlace(at: Playing) {
        val prefs = app?.getSharedPreferences(VOICE_PLACES, Context.MODE_PRIVATE) ?: return
        val isDone = at.positionMs >= at.durationMs - 500L
        prefs.edit().putLong(at.blob, if (isDone) 0L else at.positionMs).apply()
    }

    @Synchronized
    fun load(context: Context, picture: Picture, noteId: Long, isLocked: Boolean) {
        val info = picture.voice ?: return
        val current = state.value
        if (current?.blob == picture.blob) {
            state.value = current.copy(durationMs = info.durationMs, bars = info.bars, isLocked = isLocked)
            return
        }
        stop()
        app = context.applicationContext as PaperTabsApp
        key = Base64.decode(picture.key, Base64.NO_WRAP)
        val at = place(context, picture.blob).coerceIn(0L, info.durationMs)
        state.value = Playing(picture.blob, noteId, isLocked, info.durationMs, at, info.bars)
    }

    fun toggle(context: Context, picture: Picture, noteId: Long, isLocked: Boolean) {
        load(context, picture, noteId, isLocked)
        toggle()
    }

    fun toggle() {
        if (state.value?.isPlaying == true) pause() else play()
    }

    @Synchronized
    fun play() {
        val app = app ?: return
        val current = state.value ?: return
        if (VoiceRecorder.live.value != null) {
            PaperSonarController.show(app.getString(R.string.voice_busy), key = "voice-busy")
            return
        }
        if (current.isPlaying || !takeFocus(app)) return
        val from = if (current.positionMs >= current.durationMs - 100L) 0L else current.positionMs
        state.value = current.copy(isPlaying = true, positionMs = from)
        listen(app)
        VoiceService.start(app)
        begin()
    }

    @Synchronized
    fun pause() {
        val current = state.value ?: return
        if (!current.isPlaying) return
        run++
        val heard = current.copy(isPlaying = false, isAtEar = false)
        state.value = heard
        rememberPlace(heard)
        quiet()
    }

    @Synchronized
    fun stop() {
        pause()
        state.value?.let(::rememberPlace)
        state.value = null
        key?.fill(0)
        key = null
        main.removeCallbacks(sleeper)
    }

    @Synchronized
    fun noteLocked(noteId: Long, isLocked: Boolean) = state.update { if (it?.noteId == noteId) it.copy(isLocked = isLocked) else it }

    @Synchronized
    fun stopFor(noteId: Long) {
        if (state.value?.noteId == noteId) stop()
    }

    fun forgetIfLocked() {
        if (state.value?.isLocked == true) stop()
    }

    @Synchronized
    fun seek(ms: Long) {
        val current = state.value ?: return
        val to = ms.coerceIn(0L, current.durationMs)
        state.value = current.copy(positionMs = to)
        if (current.isPlaying) begin() else rememberPlace(current.copy(positionMs = to))
    }

    fun jump(byMs: Long) {
        state.value?.let { seek(it.positionMs + byMs) }
    }

    fun nextSpeed() {
        state.update { it?.copy(speed = SPEEDS[(SPEEDS.indexOf(it.speed) + 1) % SPEEDS.size]) }
    }

    fun switchSkipping() {
        state.update { it?.copy(skipsSilence = !it.skipsSilence) }
    }

    fun switchLoop() {
        state.update { it?.copy(isLooping = !it.isLooping) }
    }

    fun switchLouder() {
        state.update { it?.copy(isLouder = !it.isLouder) }
    }

    @Synchronized
    fun nextSleep() {
        val current = state.value ?: return
        val minutes = SLEEP_MINUTES[(SLEEP_MINUTES.indexOf(current.sleepMinutes) + 1) % SLEEP_MINUTES.size]
        state.value = current.copy(sleepMinutes = minutes)
        main.removeCallbacks(sleeper)
        sleepAt = if (minutes == 0) 0L else SystemClock.elapsedRealtime() + minutes * 60_000L
        if (minutes != 0) main.postDelayed(sleeper, minutes * 60_000L)
    }

    private fun begin() {
        val mine = ++run
        val secret = key?.copyOf() ?: return
        val store = app?.repository?.pictures ?: return
        worker = Thread({ sound(mine, store, secret) }, "voice-player").also { it.start() }
    }

    internal fun awaitEnd() {
        worker?.join(10_000L)
    }

    private fun sound(mine: Int, store: PictureStore, secret: ByteArray) {
        val start = state.value ?: return
        val machine = VoiceHardware.machine
        var output: VoiceOutput? = null
        var decoder: VoiceDecoder? = null
        var finished = false
        var hasSounded = false
        try {
            val file = VoiceFile(store, start.blob, secret)
            val chunks = file.chunks()
            var frame = framesAt(start.positionMs)
            decoder = machine.decoder()
            var atEar = start.isAtEar
            var speed = 1f
            var quietRun = 0
            var isAgain = false
            var index = chunks.indexOfLast { it.firstFrame <= frame }.coerceAtLeast(0)
            while (run == mine && index < chunks.size) {
                val chunk = chunks[index++]
                val frames = file.read(chunk)
                var at = (frame - chunk.firstFrame).toInt().coerceAtLeast(0)
                while (run == mine && at < frames.size) {
                    val wanted = state.value ?: break
                    if (output != null && wanted.isAtEar != atEar) {
                        output.release(false)
                        output = null
                    }
                    atEar = wanted.isAtEar
                    val speaker = output ?: machine.output(atEar).also {
                        output = it
                        speed = 1f
                    }
                    if (wanted.speed != speed) {
                        speed = wanted.speed
                        speaker.speed(speed)
                    }
                    val pcm = decoder.decode(frames[at++])
                    frame = chunk.firstFrame + at
                    quietRun = if (isQuiet(pcm)) quietRun + 1 else 0
                    if (pcm.isNotEmpty() && !(wanted.skipsSilence && quietRun > QUIET_FRAMES_KEPT)) {
                        if (wanted.isLouder) louder(pcm)
                        speaker.write(pcm, pcm.size)
                        hasSounded = true
                    }
                    synchronized(this) {
                        val played = millisOf(frame) - speaker.waiting() * 1000L / SAMPLE_RATE
                        val heard = if (isAgain) {
                            Math.floorMod(played, start.durationMs.coerceAtLeast(1L))
                        } else {
                            played.coerceIn(start.positionMs.coerceAtMost(start.durationMs), start.durationMs)
                        }
                        if (run == mine) state.update { it?.copy(positionMs = heard) }
                    }
                }
                if (index == chunks.size && hasSounded && state.value?.isLooping == true) {
                    index = 0
                    frame = 0L
                    isAgain = true
                    hasSounded = false
                }
            }
            finished = run == mine
        } catch (problem: Exception) {
            if (run == mine) main.post { failed(mine) }
        } finally {
            output?.release(finished)
            decoder?.release()
            secret.fill(0)
        }
        if (finished) main.post { ended(mine, hasSounded) }
    }

    @Synchronized
    private fun failed(mine: Int) {
        if (run != mine) return
        val current = state.value ?: return
        state.value = current.copy(isPlaying = false, isAtEar = false)
        quiet()
        app?.let { PaperSonarController.show(it.getString(R.string.voice_play_failed), tone = SonarTone.DESTRUCTIVE, key = "voice-play") }
    }

    @Synchronized
    private fun ended(mine: Int, canLoop: Boolean) {
        if (run != mine) return
        val current = state.value ?: return
        if (canLoop && current.isLooping) {
            state.value = current.copy(positionMs = 0L)
            return begin()
        }
        state.value = current.copy(isPlaying = false, positionMs = current.durationMs, isAtEar = false)
        rememberPlace(current.copy(positionMs = current.durationMs))
        quiet()
    }

    private fun takeFocus(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            .setOnAudioFocusChangeListener({ change -> if (change < 0) pause() }, main)
            .build()
        focus = request
        return audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_FAILED
    }

    private fun listen(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = pause()
        }
        noisy = receiver
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val sensors = context.getSystemService(SensorManager::class.java) ?: return
        val proximity = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return
        val watcher = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val near = event.values[0] < minOf(proximity.maximumRange, 5f)
                holdToEar(context, near)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        ear = watcher
        sensors.registerListener(watcher, proximity, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun holdToEar(context: Context, near: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val outside = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val wasAtEar = state.value?.isAtEar == true
        val atEar = near && !outside && (wasAtEar || isInFront())
        if (state.value?.isAtEar == atEar || state.value?.isPlaying != true) return
        route(audio, atEar)
        darken(context, atEar)
        state.update { it?.copy(isAtEar = atEar) }
    }

    private fun isInFront(): Boolean {
        val mine = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(mine)
        return mine.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun darken(context: Context, isDark: Boolean) {
        dark?.takeIf { it.isHeld }?.release()
        dark = null
        val power = context.getSystemService(PowerManager::class.java) ?: return
        if (!isDark || !power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        dark = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "papertabs:ear").also { it.acquire(LONGEST_AT_EAR_MS) }
    }

    private fun route(audio: AudioManager, atEar: Boolean) {
        runCatching {
            if (atEar) {
                audio.mode = AudioManager.MODE_IN_COMMUNICATION
                audio.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }?.let(audio::setCommunicationDevice)
            } else {
                audio.clearCommunicationDevice()
                audio.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    private fun quiet() {
        val context = app ?: return
        val audio = context.getSystemService(AudioManager::class.java)
        focus?.let { audio?.abandonAudioFocusRequest(it) }
        focus = null
        if (audio != null && audio.mode == AudioManager.MODE_IN_COMMUNICATION) route(audio, false)
        darken(context, false)
        noisy?.let { runCatching { context.unregisterReceiver(it) } }
        noisy = null
        ear?.let { context.getSystemService(SensorManager::class.java)?.unregisterListener(it) }
        ear = null
    }
}
