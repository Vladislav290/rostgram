package io.github.rostgram.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID

/** Everything that goes out. */
object Send {
    private lateinit var folder: File

    fun open(context: Context) {
        folder = File(context.cacheDir, "out").apply { mkdirs() }
        // What was sent long ago is not needed any more: TDLib has its own copy.
        val old = System.currentTimeMillis() - 3 * 86_400_000L
        Td.scope.launch(Dispatchers.IO) { folder.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() } }
    }

    fun fresh(end: String) = File(folder, "${UUID.randomUUID()}$end")

    private fun reply(id: Long) = if (id == 0L) null else TdApi.InputMessageReplyToMessage(id, null, 0, "")
    /** Without a sound, or at another time (seconds since 1970, 0 for now). */
    class How(val silent: Boolean = false, val at: Int = 0)

    private fun options(how: How) = TdApi.MessageSendOptions().apply {
        disableNotification = how.silent
        if (how.at > 0) schedulingState = TdApi.MessageSchedulingStateSendAtDate(how.at, 0)
    }

    /** Bold, italic, code and links typed as **text**, __text__, `text`. */
    fun styled(text: String): TdApi.FormattedText = runCatching {
        org.drinkless.tdlib.Client.execute(TdApi.ParseMarkdown(TdApi.FormattedText(text, emptyArray())))
    }.getOrNull() ?: TdApi.FormattedText(text, emptyArray())

    private val address = Regex("""https?://[^\s<>"]+""")

    internal fun cleaned(text: String): String =
        if (!Prefs.cleanLinks) text else address.replace(text) { Rost.clean(it.value) ?: it.value }

    private suspend fun send(chat: Long, content: TdApi.InputMessageContent, reply: Long, how: How = How()) {
        Td.ask(TdApi.SendMessage(chat, null, reply(reply), options(how), null, content))
    }

    suspend fun text(chat: Long, typed: String, reply: Long = 0, how: How = How()) {
        val text = styled(cleaned(typed.trim()))
        if (text.text.isEmpty()) return
        if (Phrases.entry(chat) != null) {
            // Never the open text: if sealing fails, nothing is sent.
            val sealed = Phrases.seal(chat, Store.me, text) ?: throw TdError(0, say("Не вышло зашифровать, сообщение не отправлено", "Could not encrypt, the message was not sent"))
            sealed.forEachIndexed { i, one -> send(chat, plain(TdApi.FormattedText(one, emptyArray())), if (i == 0) reply else 0, how) }
            return
        }
        for (part in parts(text)) send(chat, plain(part), reply, how)
    }

    /** Telegram takes 4096 letters at once. */
    internal fun parts(text: TdApi.FormattedText, limit: Int = 4096): List<TdApi.FormattedText> {
        if (text.text.length <= limit) return listOf(text)
        val result = mutableListOf<TdApi.FormattedText>()
        var from = 0
        while (from < text.text.length) {
            var till = minOf(from + limit, text.text.length)
            if (till < text.text.length) {
                val space = text.text.lastIndexOfAny(charArrayOf('\n', ' '), till - 1)
                if (space > from + limit / 2) till = space + 1 else if (text.text[till - 1].isHighSurrogate()) till--
            }
            val piece = text.text.substring(from, till)
            if (piece.isNotBlank()) result += TdApi.FormattedText(piece, text.entities.mapNotNull {
                val left = maxOf(it.offset, from)
                val right = minOf(it.offset + it.length, till)
                if (left < right) TdApi.TextEntity(left - from, right - left, it.type) else null
            }.toTypedArray())
            from = till
        }
        return result
    }

    private fun plain(text: TdApi.FormattedText) =
        TdApi.InputMessageText(text, TdApi.LinkPreviewOptions().apply { isDisabled = !Prefs.previews }, true)

    suspend fun edit(message: TdApi.Message, typed: String) {
        var text = styled(cleaned(typed.trim()))
        if (Phrases.entry(message.chatId) != null && message.content is TdApi.MessageText) {
            val sealed = Phrases.seal(message.chatId, Store.me, text)
            if (sealed == null || sealed.size != 1) throw TdError(0, say("Слишком длинно для одного сообщения", "Too long for one message"))
            text = TdApi.FormattedText(sealed[0], emptyArray())
        }
        if (message.content is TdApi.MessageText) Td.ask(TdApi.EditMessageText(message.chatId, message.id, null, plain(text)))
        else Td.ask(TdApi.EditMessageCaption(message.chatId, message.id, null, text, false))
    }

    /** Files are not covered by the phrase, so they do not go into such a chat by accident. */
    private fun allow(chat: Long) {
        if (Phrases.entry(chat) != null) throw TdError(0, say("В чате с фразой файлы не шифруются, поэтому не отправляются", "Files are not sealed by the phrase, so they are not sent into this chat"))
    }

    suspend fun sticker(chat: Long, sticker: TdApi.Sticker, reply: Long = 0) {
        allow(chat)
        send(chat, TdApi.InputMessageSticker(TdApi.InputSticker(TdApi.InputFileId(sticker.sticker.id), null, sticker.width, sticker.height), sticker.emoji), reply)
    }

    suspend fun animation(chat: Long, gif: TdApi.Animation, reply: Long = 0) {
        allow(chat)
        send(chat, TdApi.InputMessageAnimation(TdApi.InputAnimation(TdApi.InputFileId(gif.animation.id), null, intArrayOf(), gif.duration, gif.width, gif.height), null, false, false), reply)
    }

    suspend fun voice(chat: Long, file: File, seconds: Int, wave: ByteArray, reply: Long = 0) {
        allow(chat)
        send(chat, TdApi.InputMessageVoiceNote(TdApi.InputVoiceNote(TdApi.InputFileLocal(file.path), seconds, wave), null, null), reply)
    }

    suspend fun place(chat: Long, latitude: Double, longitude: Double, reply: Long = 0) {
        allow(chat)
        send(chat, TdApi.InputMessageLocation(TdApi.Location(latitude, longitude, 0.0)), reply)
    }

    /** A photo is drawn anew, so the place and the camera written inside the file do not go with it. */
    suspend fun picked(context: Context, chat: Long, uri: Uri, caption: String, reply: Long, asFile: Boolean, vanish: Int = 0) {
        allow(chat)
        val kind = context.contentResolver.getType(uri).orEmpty()
        val text = if (caption.isBlank()) null else styled(cleaned(caption.trim()))
        val timer = if (vanish > 0) TdApi.MessageSelfDestructTypeTimer(vanish) else null
        val content: TdApi.InputMessageContent = when {
            !asFile && kind.startsWith("image/") && kind != "image/gif" -> {
                val (file, width, height) = redraw(context, uri)
                TdApi.InputMessagePhoto(TdApi.InputPhoto(TdApi.InputFileLocal(file.path), null, null, intArrayOf(), width, height), text, false, timer, false)
            }
            !asFile && kind.startsWith("video/") -> {
                val file = copy(context, uri)
                val (width, height, seconds) = measure(file)
                TdApi.InputMessageVideo(TdApi.InputVideo(TdApi.InputFileLocal(file.path), null, null, 0, intArrayOf(), seconds, width, height, true), text, false, timer, false)
            }
            else -> TdApi.InputMessageDocument(TdApi.InputDocument(TdApi.InputFileLocal(copy(context, uri).path), null, asFile), text)
        }
        send(chat, content, reply)
    }

    private fun redraw(context: Context, uri: Uri): Triple<File, Int, Int> {
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > SIDE) decoder.setTargetSize(maxOf(1, info.size.width * SIDE / long), maxOf(1, info.size.height * SIDE / long))
        }
        val file = fresh(".jpg")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return Triple(file, picture.width, picture.height).also { picture.recycle() }
    }

    private fun copy(context: Context, uri: Uri): File {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }.orEmpty().substringAfterLast('/').ifBlank { "file" }
        // The name goes to the other person, so it stays, in a folder of its own.
        val file = File(File(folder, UUID.randomUUID().toString()).apply { mkdirs() }, name)
        val from = context.contentResolver.openInputStream(uri) ?: throw TdError(0, say("Файл не открылся", "The file did not open"))
        from.use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    private fun measure(file: File): Triple<Int, Int, Int> = MediaMetadataRetriever().use { reader ->
        reader.setDataSource(file.path)
        fun number(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
        val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        val seconds = number(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000
        if (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 == 90) Triple(height, width, seconds) else Triple(width, height, seconds)
    }

    private const val SIDE = 2560
}
