package io.github.rostgram.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import io.github.rostgram.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Files leave the app only here, when the person asks for it. */
object Shelf {
    suspend fun gallery(context: Context, path: String, video: Boolean) {
        val place = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        put(context, File(path), "RostGram-${System.currentTimeMillis()}.${if (video) "mp4" else "jpg"}", if (video) "video/mp4" else "image/jpeg", place, if (video) "Movies/RostGram" else "Pictures/RostGram")
        Td.troubles.tryEmit(say("Сохранено в галерею", "Saved to the gallery"))
    }

    /** Copies a file into Downloads and opens it with another app. */
    suspend fun open(context: Context, path: String, name: String) {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        val uri = put(context, File(path), name.ifEmpty { "file" }, type, MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), "Download/RostGram")
        withContext(Dispatchers.Main) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { Td.troubles.tryEmit(say("Файл в папке «Загрузки», открыть его нечем", "The file is in Downloads, there is no app to open it")) }
        }
    }

    private suspend fun put(context: Context, file: File, name: String, type: String, place: android.net.Uri, folder: String): android.net.Uri = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(place, values) ?: throw TdError(0, say("Не вышло сохранить", "Could not save"))
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: throw TdError(0, say("Не вышло сохранить", "Could not save"))
        uri
    }
}
