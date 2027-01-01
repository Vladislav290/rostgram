package io.github.rostgram.call

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The microphone and the speaker of a call. The engine can open them itself, but it asks for a stereo microphone with the
 * shortest buffer there is: many phones then record silence, and the other side is heard with cracks. Here the microphone
 * is mono, as phones expect it for a conversation, and another way to it is tried when nothing but silence comes.
 */
class Wire(private val send: (ByteArray) -> Unit) {
    /** How loud the person speaks, 0 to 1, and whether the phone gives only silence. */
    val level = MutableStateFlow(0f)
    val deaf = MutableStateFlow(false)

    @Volatile
    var muted = false

    @Volatile
    private var alive = true
    private val queue = ArrayBlockingQueue<ShortArray>(MOST)
    private val ear = Thread(::listen, "call-ear")
    private val mouth = Thread(::speak, "call-mouth")

    fun start() {
        ear.start()
        mouth.start()
    }

    /** Sound of the other side, 10 ms. Comes from a thread of the engine that must not wait. */
    fun hear(frame: ShortArray) {
        while (!queue.offer(frame)) queue.poll()
    }

    /** After this nothing is sent any more, so the engine can be closed. */
    fun stop() {
        alive = false
        ear.interrupt()
        mouth.interrupt()
        ear.join(700)
        mouth.join(700)
        level.value = 0f
    }

    @SuppressLint("MissingPermission") // Calls begin only after the microphone was allowed.
    private fun open(source: Int): AudioRecord? = runCatching {
        val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(least * 2, FRAME * 2 * 8))
        if (record.state != AudioRecord.STATE_INITIALIZED) return@runCatching null.also { record.release() }
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@runCatching null.also { record.release() }
        record
    }.onFailure { Log.w("Calls", "microphone $source", it) }.getOrNull()

    private fun effects(session: Int): List<AudioEffect> = listOfNotNull(
        runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(session) else null }.getOrNull(),
        runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(session) else null }.getOrNull(),
        runCatching { if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(session) else null }.getOrNull(),
    ).onEach { runCatching { it.enabled = true } }

    private fun listen() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var way = 0
        while (alive) {
            val record = open(WAYS[way % WAYS.size])
            if (record == null) {
                deaf.value = way >= WAYS.size - 1
                way++
                if (!rest(250)) return
                continue
            }
            val effects = effects(record.audioSessionId)
            val quiet = Silence()
            val gain = Gain()
            val samples = ShortArray(FRAME)
            val bytes = ByteArray(FRAME * 2)
            var count = 0
            try {
                while (alive) {
                    var got = 0
                    while (alive && got < FRAME) {
                        val part = record.read(samples, got, FRAME - got)
                        if (part < 0) break
                        got += part
                    }
                    if (got < FRAME) break
                    val dead = quiet.next(samples)
                    if (!quiet.now) deaf.value = false
                    if (dead) {
                        // All the ways were tried: the person has to know, and the search goes on.
                        if (way >= WAYS.size - 1) deaf.value = true
                        break
                    }
                    if (muted) samples.fill(0) else gain.apply(samples)
                    if (++count % 5 == 0) level.value = loudness(samples)
                    for (i in samples.indices) {
                        bytes[i * 2] = samples[i].toByte()
                        bytes[i * 2 + 1] = (samples[i].toInt() shr 8).toByte()
                    }
                    send(bytes)
                }
            } catch (error: Exception) {
                if (alive) Log.w("Calls", "ear", error)
            } finally {
                effects.forEach { runCatching { it.release() } }
                runCatching { record.stop() }
                record.release()
            }
            way++
            if (alive && !rest(60)) return
        }
    }

    private fun rest(time: Long) = try {
        Thread.sleep(time)
        true
    } catch (_: InterruptedException) {
        false
    }

    private fun speak() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(least, FRAME * 2 * 6))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build().apply { play() }
        }.onFailure { Log.e("Calls", "no speaker", it) }.getOrNull() ?: return
        try {
            var waiting = true
            while (alive) {
                // A little is collected first, so that a late frame is not heard as a crack.
                if (waiting && queue.size < AHEAD) {
                    Thread.sleep(5)
                    continue
                }
                waiting = false
                // After a long break the sound must not stay late for the rest of the call.
                if (queue.size > LATE) while (queue.size > AHEAD) queue.poll()
                val frame = queue.poll(30, TimeUnit.MILLISECONDS)
                if (frame == null) waiting = true else if (track.write(frame, 0, frame.size) < 0) break
            }
        } catch (_: InterruptedException) {
            // The call is over.
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    /** Counts frames in which the phone gave nothing. Even a quiet room is never exactly zero. */
    internal class Silence(private val patience: Int = 150) {
        private var run = 0
        val now get() = run > 0

        fun next(frame: ShortArray): Boolean {
            run = if (frame.all { abs(it.toInt()) <= 1 }) run + 1 else 0
            return run >= patience
        }
    }

    /** Quiet speech becomes louder, slowly and never over the edge. Noise of the room is left as it is. */
    internal class Gain {
        var now = 1f
            private set

        fun apply(frame: ShortArray) {
            val loud = rms(frame)
            if (loud > SPEECH) {
                val wanted = (TARGET / loud).coerceIn(1f, 4f)
                now += (wanted - now) * if (wanted < now) 0.2f else 0.02f
            }
            val peak = frame.maxOf { abs(it.toInt()) }
            val safe = if (peak * now > EDGE) EDGE / peak else now
            if (safe == 1f) return
            for (i in frame.indices) frame[i] = (frame[i] * safe).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    companion object {
        const val RATE = 48_000
        /** 10 ms, the engine takes no other length. */
        const val FRAME = RATE / 100
        private const val AHEAD = 4
        private const val LATE = 18
        private const val MOST = 40
        private const val SPEECH = 260f
        private const val TARGET = 4200f
        private const val EDGE = 30_000f
        private val WAYS = intArrayOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)

        internal fun rms(frame: ShortArray): Float {
            var sum = 0.0
            for (one in frame) sum += one.toDouble() * one
            return sqrt(sum / frame.size).toFloat()
        }

        internal fun loudness(frame: ShortArray): Float = sqrt(rms(frame) / 9000f).coerceIn(0f, 1f)

        /** Sound of several sources in one, as 16 bit numbers. */
        internal fun mix(parts: List<ByteArray>): ShortArray? {
            if (parts.isEmpty()) return null
            return ShortArray(parts.minOf { it.size } / 2) { i ->
                parts.sumOf { (it[i * 2].toInt() and 0xFF) or (it[i * 2 + 1].toInt() shl 8) }.coerceIn(-32768, 32767).toShort()
            }
        }
    }
}
