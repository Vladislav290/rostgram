package io.github.rostgram.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap

/** How far a file has come. */
data class FileState(val id: Int, val path: String?, val part: Float, val moving: Boolean, val size: Long)

object Files {
    private val states = ConcurrentHashMap<Int, MutableStateFlow<FileState>>()
    private val asked = ConcurrentHashMap.newKeySet<Int>()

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
        if (id == 0 || states[id]?.value?.path != null || !asked.add(id)) return
        Td.scope.launch {
            val file = Td.call { TdApi.DownloadFile(id, priority, 0, 0, false) }
            if (file == null) asked.remove(id) else states.getOrPut(id) { MutableStateFlow(read(file)) }.value = read(file)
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
