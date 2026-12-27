package io.github.rostgram.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import io.github.rostgram.core.Send
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Telegram keeps the shape of a voice message as numbers of five bits, one after another. */
object Wave {
    const val COUNT = 100

    fun pack(levels: List<Int>): ByteArray {
        val result = ByteArray((levels.size * 5 + 7) / 8)
        levels.forEachIndexed { i, level ->
            val value = level.coerceIn(0, 31)
            for (bit in 0 until 5) if (value shr bit and 1 == 1) {
                val at = i * 5 + bit
                result[at / 8] = (result[at / 8].toInt() or (1 shl at % 8)).toByte()
            }
        }
        return result
    }

    fun unpack(data: ByteArray): List<Int> = List(data.size * 8 / 5) { i ->
        (0 until 5).sumOf { bit ->
            val at = i * 5 + bit
            (data[at / 8].toInt() shr at % 8 and 1) shl bit
        }
    }

    /** Any number of levels squeezed or stretched into this many. The loudest one in each part stays. */
    fun fit(levels: List<Int>, count: Int): List<Int> = if (levels.isEmpty()) List(count) { 0 } else List(count) { i ->
        val from = i * levels.size / count
        val till = maxOf(from + 1, (i + 1) * levels.size / count)
        levels.subList(from, minOf(till, levels.size)).max()
    }
}

/** Records a voice message in the same format as Telegram: Opus inside Ogg. */
class Recorder(private val context: Context) {
    val seconds = MutableStateFlow(0f)
    val level = MutableStateFlow(0f)
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private val levels = mutableListOf<Int>()
    private var started = 0L
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    class Result(val file: File, val seconds: Int, val wave: ByteArray)

    fun start(): Boolean {
        Player.stop()
        val file = Send.fresh(".ogg")
        val recorder = MediaRecorder(context)
        return try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.OGG)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            recorder.setAudioChannels(1)
            recorder.setAudioSamplingRate(48000)
            recorder.setAudioEncodingBitRate(32000)
            recorder.setOutputFile(file)
            recorder.prepare()
            recorder.start()
            this.recorder = recorder
            this.file = file
            levels.clear()
            started = System.currentTimeMillis()
            job = scope.launch {
                while (isActive) {
                    delay(50)
                    val loud = runCatching { recorder.maxAmplitude }.getOrDefault(0) / 32767f
                    // Quiet speech has to be seen too.
                    val shown = Math.sqrt(loud.toDouble()).toFloat()
                    levels += (shown * 31).toInt()
                    level.value = shown
                    seconds.value = (System.currentTimeMillis() - started) / 1000f
                }
            }
            true
        } catch (_: Exception) {
            recorder.release()
            file.delete()
            false
        }
    }

    /** Null if there was nothing to send. */
    fun stop(keep: Boolean): Result? {
        job?.cancel()
        val recorder = recorder ?: return null
        this.recorder = null
        val length = System.currentTimeMillis() - started
        val good = runCatching { recorder.stop() }.isSuccess
        recorder.release()
        level.value = 0f
        seconds.value = 0f
        val file = file ?: return null
        if (!keep || !good || length < 700) {
            file.delete()
            return null
        }
        return Result(file, Math.round(length / 1000f).coerceAtLeast(1), Wave.pack(Wave.fit(levels.toList(), Wave.COUNT)))
    }
}

/** Plays one voice message or a song at a time. */
object Player {
    data class Now(val id: Long, val playing: Boolean, val part: Float, val seconds: Int, val speed: Float)

    val now = MutableStateFlow<Now?>(null)
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var audio: AudioManager? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun toggle(context: Context, id: Long, path: String, next: () -> Unit = {}) {
        val current = now.value
        val old = player
        if (current?.id == id && old != null) {
            // The speed could be changed while it was silent; setting it starts the player.
            if (current.playing) old.pause() else old.playbackParams = PlaybackParams().setSpeed(current.speed)
            now.value = current.copy(playing = !current.playing)
            return
        }
        stop()
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(attributes)
            player.setDataSource(path)
            player.prepare()
        } catch (_: Exception) {
            player.release()
            return
        }
        audio = context.getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).setOnAudioFocusChangeListener {
            if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
        }.build().also { audio?.requestAudioFocus(it) }
        this.player = player
        player.setOnCompletionListener {
            stop()
            next()
        }
        player.start()
        now.value = Now(id, true, 0f, 0, 1f)
        job = scope.launch {
            while (isActive) {
                delay(33)
                val state = now.value ?: break
                if (state.playing) now.value = state.copy(part = player.currentPosition.toFloat() / maxOf(player.duration, 1), seconds = player.currentPosition / 1000)
            }
        }
    }

    private fun pause() {
        val state = now.value ?: return
        if (state.playing) {
            player?.pause()
            now.value = state.copy(playing = false)
        }
    }

    fun seek(part: Float) {
        val player = player ?: return
        player.seekTo((player.duration * part.coerceIn(0f, 1f)).toInt())
        now.value = now.value?.copy(part = part.coerceIn(0f, 1f))
    }

    fun speed() {
        val state = now.value ?: return
        val next = when (state.speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
        // Setting the speed starts a paused player by itself.
        if (state.playing) player?.playbackParams = PlaybackParams().setSpeed(next)
        now.value = state.copy(speed = next)
    }

    fun stop() {
        job?.cancel()
        player?.release()
        player = null
        focus?.let { audio?.abandonAudioFocusRequest(it) }
        focus = null
        now.value = null
    }
}
