package xyz.liecosys.papertabs.support

import android.content.Context
import android.net.Uri
import java.util.concurrent.atomic.AtomicInteger
import xyz.liecosys.papertabs.data.voice.FRAME_SAMPLES
import xyz.liecosys.papertabs.data.voice.VoiceDecoder
import xyz.liecosys.papertabs.data.voice.VoiceEncoder
import xyz.liecosys.papertabs.data.voice.VoiceHardware
import xyz.liecosys.papertabs.data.voice.VoiceInput
import xyz.liecosys.papertabs.data.voice.VoiceMachine
import xyz.liecosys.papertabs.data.voice.VoiceOutput

class FakeVoiceMachine : VoiceMachine {
    @Volatile
    var toHear = 0

    @Volatile
    var isMicBusy = false

    @Volatile
    var isSpeakerHeld = false

    @Volatile
    var isFileHeld = false

    @Volatile
    var isMicTaken = false
    private var heard = 0L
    val micsOpen = AtomicInteger()
    val played = AtomicInteger()
    val speeds = java.util.concurrent.CopyOnWriteArrayList<Float>()
    val isFinishedWell = java.util.concurrent.CopyOnWriteArrayList<Boolean>()

    fun hear(frames: Int) = synchronized(this) { toHear += frames * FRAME_SAMPLES }

    override fun input(): VoiceInput {
        if (isMicBusy) throw java.io.IOException("busy")
        micsOpen.incrementAndGet()
        return object : VoiceInput {
            override val isSilenced get() = isMicTaken

            override fun read(into: ShortArray): Int = synchronized(this@FakeVoiceMachine) {
                val count = minOf(into.size, toHear)
                toHear -= count
                heard += count
                val loud = (1_000 + 8_000 * kotlin.math.abs(kotlin.math.sin(heard / 7_000.0) * kotlin.math.sin(heard / 31_000.0))).toInt()
                for (i in 0 until count) into[i] = (if (i % 20 < 10) loud else -loud).toShort()
                count
            }

            override fun release() {
                micsOpen.decrementAndGet()
            }
        }
    }

    override fun output(atEar: Boolean) = object : VoiceOutput {
        override fun write(pcm: ShortArray, count: Int) {
            while (isSpeakerHeld && !Thread.interrupted()) Thread.sleep(5)
            played.addAndGet(count)
        }

        override fun waiting() = 0L

        override fun speed(times: Float) {
            speeds += times
        }

        override fun release(isFinished: Boolean) {
            isFinishedWell += isFinished
        }
    }

    override fun encoder(bitRate: Int) = object : VoiceEncoder {
        private var held = 0
        private var number = 0

        override fun encode(pcm: ShortArray, count: Int): List<ByteArray> {
            held += count
            return buildList {
                while (held >= FRAME_SAMPLES) {
                    held -= FRAME_SAMPLES
                    add(byteArrayOf(1, 2, 3, (number++ and 0x7F).toByte()))
                }
            }
        }

        override fun finish(): List<ByteArray> = if (held > 0) listOf(byteArrayOf(9)) else emptyList()
        override fun release() = Unit
    }

    override fun decoder() = object : VoiceDecoder {
        override fun decode(frame: ByteArray) = ShortArray(FRAME_SAMPLES) { if (it % 20 < 10) 9_000 else -9_000 }
        override fun release() = Unit
    }

    override fun readFile(context: Context, uri: Uri, onSound: (ShortArray, Int) -> Unit) {
        if (uri.toString().contains("broken")) throw java.io.IOException("no sound")
        while (isFileHeld) Thread.sleep(5)
        repeat(100) { onSound(ShortArray(FRAME_SAMPLES) { 5_000 }, FRAME_SAMPLES) }
    }

    companion object {
        fun install() = FakeVoiceMachine().also { VoiceHardware.machine = it }
    }
}
