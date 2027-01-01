package io.github.rostgram.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap

/** How far a file has come. */
data class FileState(val id: Int, val path: String?, val part: Float, val moving: Boolean, val size: Long)

/** The size for a bubble: sharp enough there, and half as heavy as the next one, which only the whole screen needs. */
fun TdApi.Photo.forChat(): TdApi.PhotoSize? = size(780)

/** The smallest size with at least so many pixels on the longer side, or the biggest one. */
fun TdApi.Photo.size(side: Int): TdApi.PhotoSize? = sizes.filter { maxOf(it.width, it.height) >= side }.minByOrNull { it.width * it.height } ?: sizes.maxByOrNull { it.width * it.height }

object Files {
    private val states = ConcurrentHashMap<Int, MutableStateFlow<FileState>>()
    /** What was asked for, and how urgently. */
    private val asked = ConcurrentHashMap<Int, Int>()

    fun start() = Td.listen { update ->
        when (update) {
            is TdApi.UpdateFile -> {
                val state = read(update.file)
                if (state.path != null || !state.moving) asked.remove(state.id)
                states[state.id]?.value = state
            }
            is TdApi.UpdateAuthorizationState -> if (update.authorizationState is TdApi.AuthorizationStateClosed) {
                states.clear()
                asked.clear()
            }
        }
    }

    private fun read(file: TdApi.File): FileState {
        val size = maxOf(file.size, file.expectedSize)
        val up = file.remote.isUploadingActive
        val done = if (up) file.remote.uploadedSize else file.local.downloadedSize
        return FileState(
            id = file.id,
            path = file.local.path.takeIf { file.local.isDownloadingCompleted && it.isNotEmpty() },
            part = if (size > 0) (done.toFloat() / size).coerceIn(0f, 1f) else 0f,
            moving = up || file.local.isDownloadingActive,
            size = size,
        )
    }

    fun state(file: TdApi.File): StateFlow<FileState> = states.getOrPut(file.id) { MutableStateFlow(read(file)) }

    /** For a file that is known only by its number, such as the photo of a chat. */
    fun state(id: Int): StateFlow<FileState> = states.getOrPut(id) {
        MutableStateFlow(FileState(id, null, 0f, false, 0)).also { flow ->
            Td.scope.launch { Td.call { TdApi.GetFile(id) }?.let { flow.value = read(it) } }
        }
    }

    /** Starts the download once. The higher the number, the sooner, up to 32. */
    fun load(id: Int, priority: Int = 8) {
        if (id == 0 || states[id]?.value?.path != null) return
        // What was only brought ahead moves to the front when it comes onto the screen.
        if ((asked[id] ?: 0) >= priority) return
        asked[id] = priority
        Td.scope.launch {
            val file = Td.call { TdApi.DownloadFile(id, priority, 0, 0, false) }
            if (file == null) asked.remove(id) else states.getOrPut(id) { MutableStateFlow(read(file)) }.value = read(file)
        }
    }

    /** What the person will most likely look at next. The picture is there before it is scrolled to. */
    fun ahead(message: TdApi.Message, priority: Int = 3) {
        if (!Prefs.photosNow || message.selfDestructType != null) return
        when (val content = message.content) {
            is TdApi.MessagePhoto -> if (!content.isSecret) content.photo.forChat()?.photo?.let { load(it.id, priority) }
            is TdApi.MessageVideo -> if (!content.isSecret) (content.cover?.forChat()?.photo ?: content.video.thumbnail?.file)?.let { load(it.id, priority) }
            is TdApi.MessageSticker -> load(content.sticker.sticker.id, priority)
            is TdApi.MessageVoiceNote -> load(content.voiceNote.voice.id, priority)
        }
    }

    /** Forgets the files that no screen looks at. */
    fun trim() {
        states.entries.removeIf { it.value.subscriptionCount.value == 0 && !it.value.value.moving }
    }

    fun stop(id: Int) {
        asked.remove(id)
        Td.scope.launch { Td.call { TdApi.CancelDownloadFile(id, false) } }
    }
}
