package io.github.rostgram.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Rost
import io.github.rostgram.core.Td
import io.github.rostgram.core.Tunnel
import io.github.rostgram.core.TdError
import io.github.rostgram.core.say
import org.drinkless.tdlib.TdApi

/** Links: the ones of Telegram are opened here, the others in the browser, without the parts that follow the person. */
object Links {
    private lateinit var context: Context

    fun attach(context: Context) {
        this.context = context.applicationContext
    }

    fun open(link: String) {
        Td.act {
            when (val type = Td.call { TdApi.GetInternalLinkType(link) }) {
                is TdApi.InternalLinkTypePublicChat -> Way.asked = Td.ask(TdApi.SearchPublicChat(type.chatUsername)).id
                is TdApi.InternalLinkTypeBotStart -> Way.asked = Td.ask(TdApi.SearchPublicChat(type.botUsername)).id
                is TdApi.InternalLinkTypeMessage -> {
                    val found = Td.ask(TdApi.GetMessageLinkInfo(link))
                    if (found.chatId == 0L) throw TdError(0, say("Этот чат закрыт для тебя", "This chat is closed to you"))
                    on { Way.chat(found.chatId, found.message?.id ?: 0L) }
                }
                is TdApi.InternalLinkTypeChatInvite -> {
                    val info = Td.ask(TdApi.CheckChatInviteLink(link))
                    if (info.chatId != 0L) Way.asked = info.chatId else Way.invite = Way.Invite(link, info.title, info.memberCount, info.createsJoinRequest)
                }
                is TdApi.InternalLinkTypeStickerSet -> Way.stickers = type.stickerSetName
                is TdApi.InternalLinkTypeProxy -> {
                    // Only added: a message must not be able to change the way out by itself.
                    Tunnel.add(link)
                    on { Way.go(Place.Part("connection")) }
                }
                null -> browser(link)
                else -> if (link.startsWith("tg:")) Td.troubles.tryEmit(say("Такие ссылки RostGram ещё не открывает", "RostGram cannot open such links yet")) else browser(link)
            }
        }
    }

    private suspend fun on(block: () -> Unit) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { block() }

    private fun browser(link: String) {
        val full = if (link.contains(':')) link else "https://$link"
        val clean = if (Prefs.cleanLinks) Rost.clean(full) ?: full else full
        val uri = Uri.parse(clean)
        // A message must not be able to start anything but a page, a letter or a call.
        if (uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")) return
        runCatching { context.startActivity(Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Td.troubles.tryEmit(say("Нечем открыть ссылку", "There is no app for this link")) }
    }

    /** Secret things are marked, so that the keyboard does not show them. */
    fun copy(text: String, secret: Boolean = false) {
        val clip = ClipData.newPlainText("RostGram", text)
        if (secret) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
}

/** The text of a message with its styles. A tap on a link, a name, code or a hidden part works. */
@Composable
fun Rich(text: TdApi.FormattedText, color: Color, accent: Color, modifier: Modifier = Modifier, style: TextStyle? = null, lines: Int = Int.MAX_VALUE, tail: Int = 0) {
    LocalContext.current
    var shown by remember(text) { mutableStateOf(false) }
    val base = style ?: MaterialTheme.typography.bodyLarge.copy(fontSize = Prefs.textSize.sp, lineHeight = (Prefs.textSize * (1.34f + Prefs.lineGap * 0.05f)).sp, letterSpacing = (Prefs.letterGap * 0.01f).em)
    val back = color.copy(alpha = 0.10f)
    val ready = remember(text, color, accent, shown, tail) { build(text, color, accent, back, shown, tail) }
    val room = if (tail == 0) emptyMap() else mapOf(TAIL to InlineTextContent(Placeholder(tail.sp, 1.em, PlaceholderVerticalAlign.TextBottom)) {})
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        ready, modifier.pointerInput(ready) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val at = layout?.takeIf { it.lineCount > 0 }?.let { result ->
                    val line = result.getLineForVerticalPosition(down.position.y)
                    if (down.position.x <= result.getLineRight(line) + 8) result.getOffsetForPosition(down.position) else null
                }
                // Everything else, such as a long press or two taps, belongs to the message.
                val mark = at?.let { ready.getStringAnnotations(LINK, it, it).firstOrNull() ?: ready.getStringAnnotations(HIDDEN, it, it).firstOrNull() } ?: return@awaitEachGesture
                val up = try {
                    withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                    return@awaitEachGesture
                } ?: return@awaitEachGesture
                up.consume()
                if (mark.tag == HIDDEN) shown = true else press(mark.item)
            }
        },
        color = color, style = base, maxLines = lines, overflow = TextOverflow.Ellipsis, inlineContent = room, onTextLayout = { layout = it },
    )
}

private const val LINK = "link"
private const val HIDDEN = "hidden"
private const val TAIL = "tail"

private fun press(item: String) {
    val value = item.drop(1)
    when (item[0]) {
        'l' -> Links.open(value)
        'c' -> {
            Links.copy(value)
            Td.troubles.tryEmit(say("Скопировано", "Copied"))
        }
        'u' -> Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(value.toLong(), false)).id }
        'n' -> Td.act { Way.asked = Td.ask(TdApi.SearchPublicChat(value.removePrefix("@"))).id }
    }
}

private fun build(source: TdApi.FormattedText, color: Color, accent: Color, back: Color, shown: Boolean, tail: Int): AnnotatedString = buildAnnotatedString {
    val text = source.text
    append(text)
    for (entity in source.entities) {
        val from = entity.offset
        val till = (entity.offset + entity.length).coerceAtMost(text.length)
        if (from < 0 || from >= till) continue
        val part = text.substring(from, till)
        fun link(item: String) {
            addStyle(SpanStyle(accent), from, till)
            addStringAnnotation(LINK, item, from, till)
        }
        when (val type = entity.type) {
            is TdApi.TextEntityTypeBold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), from, till)
            is TdApi.TextEntityTypeItalic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), from, till)
            is TdApi.TextEntityTypeUnderline -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), from, till)
            is TdApi.TextEntityTypeStrikethrough -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), from, till)
            is TdApi.TextEntityTypeCode, is TdApi.TextEntityTypePre, is TdApi.TextEntityTypePreCode -> {
                addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = back, fontSize = 0.92.em), from, till)
                addStringAnnotation(LINK, "c$part", from, till)
            }
            is TdApi.TextEntityTypeBlockQuote, is TdApi.TextEntityTypeExpandableBlockQuote -> addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = color.copy(alpha = 0.82f)), from, till)
            is TdApi.TextEntityTypeSpoiler -> if (!shown) {
                addStyle(SpanStyle(Color.Transparent, background = color.copy(alpha = 0.32f)), from, till)
                addStringAnnotation(HIDDEN, "", from, till)
            }
            is TdApi.TextEntityTypeUrl -> link("l$part")
            is TdApi.TextEntityTypeTextUrl -> link("l${type.url}")
            is TdApi.TextEntityTypeEmailAddress -> link("lmailto:$part")
            is TdApi.TextEntityTypePhoneNumber -> link("ltel:${part.filter { it.isDigit() || it == '+' }}")
            is TdApi.TextEntityTypeMention -> link("n$part")
            is TdApi.TextEntityTypeMentionName -> link("u${type.userId}")
            is TdApi.TextEntityTypeHashtag, is TdApi.TextEntityTypeCashtag, is TdApi.TextEntityTypeBotCommand -> link("c$part")
            else -> Unit
        }
    }
    // Room for the time at the end of the last line.
    if (tail > 0) {
        append(" ")
        appendInlineContent(TAIL, "\u2007")
    }
}

/** One to three emoji and nothing else are shown big. */
fun bigEmoji(text: String): Int {
    if (text.isEmpty() || text.length > 24) return 0
    val breaks = android.icu.text.BreakIterator.getCharacterInstance().apply { setText(text) }
    var count = 0
    var from = breaks.first()
    var till = breaks.next()
    while (till != android.icu.text.BreakIterator.DONE) {
        val code = text.codePointAt(from)
        val emoji = android.icu.lang.UCharacter.hasBinaryProperty(code, android.icu.lang.UProperty.EXTENDED_PICTOGRAPHIC) || android.icu.lang.UCharacter.hasBinaryProperty(code, android.icu.lang.UProperty.EMOJI_PRESENTATION)
        if (!emoji) return 0
        count++
        from = till
        till = breaks.next()
    }
    return if (count <= 3) count else 0
}
