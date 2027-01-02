// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.net.Uri
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val SAMPLE_RATE = 44_100
internal const val FRAME_SAMPLES = 1024

internal fun millisOf(frames: Long): Long = frames * FRAME_SAMPLES * 1000L / SAMPLE_RATE
internal fun framesAt(ms: Long): Long = ms * SAMPLE_RATE / 1000L / FRAME_SAMPLES

interface VoiceInput {
    val isSilenced: Boolean get() = false
    fun read(into: ShortArray): Int
    fun release()
}

interface VoiceOutput {
    fun write(pcm: ShortArray, count: Int)
    fun speed(times: Float)
    fun waiting(): Long
    fun release(isFinished: Boolean)
}

interface VoiceEncoder {
    fun encode(pcm: ShortArray, count: Int): List<ByteArray>
    fun finish(): List<ByteArray>
    fun release()
}

interface VoiceDecoder {
    fun decode(frame: ByteArray): ShortArray
    fun release()
}

interface VoiceMachine {
    fun input(): VoiceInput
    fun output(atEar: Boolean): VoiceOutput
    fun encoder(bitRate: Int): VoiceEncoder
    fun decoder(): VoiceDecoder
    fun readFile(context: Context, uri: Uri, onSound: (ShortArray, Int) -> Unit)
}

internal object VoiceHardware {
    @Volatile
    var machine: VoiceMachine = AndroidVoiceMachine
}

private const val MIME = MediaFormat.MIMETYPE_AUDIO_AAC
private const val WAIT_US = 10_000L
private val AAC_SETUP = byteArrayOf(0x12, 0x08)

private object AndroidVoiceMachine : VoiceMachine {
    @SuppressLint("MissingPermission")
    override fun input(): VoiceInput {
        val least = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(least, SAMPLE_RATE)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IOException("The microphone is busy.")
        }
        val watcher = object : AudioManager.AudioRecordingCallback() {
            @Volatile
            var isSilenced = false

            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                isSilenced = configs.any { it.clientAudioSessionId == record.audioSessionId && it.isClientSilenced }
            }
        }
        record.registerAudioRecordingCallback(Runnable::run, watcher)
        record.startRecording()
        return object : VoiceInput {
            override val isSilenced get() = watcher.isSilenced

            override fun read(into: ShortArray): Int = record.read(into, 0, into.size)

            override fun release() {
                runCatching { record.unregisterAudioRecordingCallback(watcher) }
                runCatching { record.stop() }
                record.release()
            }
        }
    }

    override fun output(atEar: Boolean): VoiceOutput {
        val attributes = AudioAttributes.Builder()
            .setUsage(if (atEar) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val least = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack(attributes, format, maxOf(least * 4, SAMPLE_RATE / 2), AudioTrack.MODE_STREAM, 0)
        track.play()
        return object : VoiceOutput {
            private var written = 0L
            private var times = 1f

            override fun write(pcm: ShortArray, count: Int) {
                if (track.write(pcm, 0, count) < 0) throw IOException("The sound could not be played.")
                written += count
            }

            override fun waiting(): Long = (written - (track.playbackHeadPosition.toLong() and 0xFFFFFFFFL)).coerceAtLeast(0L)

            override fun speed(times: Float) {
                runCatching { track.playbackParams = PlaybackParams().setSpeed(times).setPitch(1f) }.onSuccess { this.times = times }
            }

            override fun release(isFinished: Boolean) {
                runCatching {
                    if (!isFinished) {
                        track.pause()
                        track.flush()
                    } else {
                        val left = waiting().coerceAtMost(SAMPLE_RATE.toLong())
                        track.stop()
                        Thread.sleep((left * 1000L / SAMPLE_RATE / times).toLong() + 40L)
                    }
                }
                track.release()
            }
        }
    }

    private fun drain(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        wait: Long,
        waitsForAll: Boolean = false,
        onBuffer: (ByteBuffer) -> Unit
    ) {
        var patience = wait
        while (true) {
            val at = codec.dequeueOutputBuffer(info, patience)
            if (at == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (at < 0) return
            val buffer = codec.getOutputBuffer(at)
            if (buffer != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                onBuffer(buffer)
            }
            codec.releaseOutputBuffer(at, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            if (!waitsForAll) patience = 0L
        }
    }

    override fun encoder(bitRate: Int): VoiceEncoder {
        val format = MediaFormat.createAudioFormat(MIME, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_SAMPLES * 16)
        }
        val codec = MediaCodec.createEncoderByType(MIME)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        return object : VoiceEncoder {
            private val info = MediaCodec.BufferInfo()
            private var samples = 0L

            private fun feed(pcm: ShortArray, count: Int, flags: Int, out: MutableList<ByteArray>) {
                var sent = 0
                var tries = 0
                do {
                    val at = codec.dequeueInputBuffer(WAIT_US)
                    if (at >= 0) {
                        val buffer = codec.getInputBuffer(at)!!
                        buffer.clear()
                        buffer.order(ByteOrder.nativeOrder())
                        val take = minOf(count - sent, buffer.capacity() / 2)
                        buffer.asShortBuffer().put(pcm, sent, take)
                        codec.queueInputBuffer(at, 0, take * 2, samples * 1_000_000L / SAMPLE_RATE, if (sent + take >= count) flags else 0)
                        samples += take
                        sent += take
                        tries = 0
                    } else if (++tries > 100) {
                        throw IOException("The sound could not be written.")
                    }
                    drain(codec, info, 0L) { out += ByteArray(it.remaining()).also(it::get) }
                } while (sent < count)
            }

            override fun encode(pcm: ShortArray, count: Int): List<ByteArray> = ArrayList<ByteArray>().also { feed(pcm, count, 0, it) }

            override fun finish(): List<ByteArray> {
                val out = ArrayList<ByteArray>()
                feed(ShortArray(0), 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM, out)
                drain(codec, info, WAIT_US * 10, waitsForAll = true) { out += ByteArray(it.remaining()).also(it::get) }
                return out
            }

            override fun release() {
                runCatching { codec.stop() }
                codec.release()
            }
        }
    }

    override fun decoder(): VoiceDecoder {
        val format = MediaFormat.createAudioFormat(MIME, SAMPLE_RATE, 1)
        format.setByteBuffer("csd-0", ByteBuffer.wrap(AAC_SETUP))
        val codec = MediaCodec.createDecoderByType(MIME)
        codec.configure(format, null, null, 0)
        codec.start()
        return object : VoiceDecoder {
            private val info = MediaCodec.BufferInfo()
            private var frames = 0L

            override fun decode(frame: ByteArray): ShortArray {
                val at = codec.dequeueInputBuffer(WAIT_US * 10)
                if (at >= 0) {
                    codec.getInputBuffer(at)!!.apply { clear(); put(frame) }
                    codec.queueInputBuffer(at, 0, frame.size, millisOf(frames++) * 1000L, 0)
                }
                var sound = ShortArray(0)
                drain(codec, info, WAIT_US) { buffer ->
                    val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val more = ShortArray(shorts.remaining()).also(shorts::get)
                    sound = if (sound.isEmpty()) more else sound + more
                }
                return sound
            }

            override fun release() {
                runCatching { codec.stop() }
                codec.release()
            }
        }
    }

    override fun readFile(context: Context, uri: Uri, onSound: (ShortArray, Int) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("There is no sound in this file.")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            decoder.configure(format, null, null, 0)
            decoder.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var resampler = Resampler.of(rate, channels)
            val info = MediaCodec.BufferInfo()
            var isFed = false
            var quiet = 0
            while (quiet < 500) {
                if (!isFed) {
                    val at = decoder.dequeueInputBuffer(WAIT_US)
                    if (at >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(at)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(at, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            isFed = true
                        } else {
                            decoder.queueInputBuffer(at, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val out = decoder.dequeueOutputBuffer(info, WAIT_US)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    resampler = Resampler.of(rate, channels)
                } else if (out >= 0) {
                    quiet = 0
                    val buffer = decoder.getOutputBuffer(out)!!
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val heard = ShortArray(shorts.remaining()).also(shorts::get)
                    decoder.releaseOutputBuffer(out, false)
                    val mono = resampler.mono(heard)
                    if (mono.isNotEmpty()) onSound(mono, mono.size)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (isFed) {
                    quiet++
                }
            }
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }
}

internal class Resampler(private val from: Int, private val channels: Int) {
    private var at = 0.0
    private var last = 0
    private val step = from.toDouble() / SAMPLE_RATE

    fun mono(heard: ShortArray): ShortArray {
        val wide = channels.coerceAtLeast(1)
        val count = heard.size / wide
        if (count == 0) return ShortArray(0)
        val one = IntArray(count) { i -> (0 until wide).sumOf { heard[i * wide + it].toInt() } / wide }
        if (from == SAMPLE_RATE) return ShortArray(count) { one[it].toShort() }
        var out = ShortArray((count / step).toInt() + 2)
        var size = 0
        while (at < count) {
            val i = at.toInt()
            val part = at - i
            val before = if (i == 0) last else one[i - 1]
            out[size++] = (before + (one[i] - before) * part).toInt().toShort()
            at += step
        }
        at -= count
        last = one[count - 1]
        out = out.copyOf(size)
        return out
    }

    companion object {
        private const val LOWEST = 4_000
        private const val HIGHEST = 768_000
        private const val MOST_CHANNELS = 32

        fun of(rate: Int, channels: Int): Resampler {
            if (rate !in LOWEST..HIGHEST || channels !in 1..MOST_CHANNELS) throw IOException("The sound of this file can't be read.")
            return Resampler(rate, channels)
        }
    }
}
