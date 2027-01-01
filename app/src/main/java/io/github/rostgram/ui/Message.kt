package io.github.rostgram.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Bubble
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import io.github.rostgram.core.size
import io.github.rostgram.core.forChat
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** The colours of one bubble. */
private class Ink(val back: Color, val fill: Brush, val text: Color, val soft: Color, val accent: Color, val onAccent: Color)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageLine(bubble: Bubble, chat: TdApi.Chat, flash: Boolean, onReply: () -> Unit, onMenu: () -> Unit, onJump: (Long) -> Unit, openFile: (String, String) -> Unit) {
    val message = bubble.message
    val content = message.content
    if (Words.service(content)) {
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(Words.action(message), Modifier.clip(leaf(50, 24)).background(chatColors.theirs.copy(alpha = 0.86f)).padding(horizontal = 14.dp, vertical = 7.dp), color = chatColors.onTheirs, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
        return
    }
    val colors = chatColors
    val mine = message.isOutgoing && !message.isChannelPost
    val dark = LocalDark.current
    val ink = remember(colors, mine) {
        val accent = if (mine) colors.mineAccent else colors.theirsAccent
        Ink(if (mine) colors.mine else colors.theirs, if (mine) Brush.linearGradient(listOf(Palette.mix(colors.mine, colors.mineAccent, if (dark) 0.10f else 0.20f), Palette.mix(colors.mine, colors.mineAccent, if (dark) 0f else 0.09f))) else SolidColor(colors.theirs), if (mine) colors.onMine else colors.onTheirs, if (mine) colors.mineSoft else colors.theirsSoft, accent, Palette.readable(if (mine) colors.mine else colors.theirs, accent))
    }
    val group = chat.type is TdApi.ChatTypeBasicGroup || (chat.type as? TdApi.ChatTypeSupergroup)?.isChannel == false
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val pull = remember { Animatable(0f) }
    val far = with(LocalDensity.current) { 64.dp.toPx() }
    val gone by animateFloatAsState(if (bubble.gone) 0f else 1f, tween(260), label = "gone")
    val glow by animateColorAsState(if (flash) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent, tween(300), label = "flash")
    val wide = minOf(LocalConfiguration.current.screenWidthDp * 0.80f, 460f).dp

    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(glow)
            .graphicsLayer { alpha = gone; scaleX = 0.86f + 0.14f * gone; scaleY = 0.86f + 0.14f * gone }
            .draggable(rememberDraggableState { delta ->
                scope.launch {
                    val before = pull.value
                    pull.snapTo((before + delta * 0.6f).coerceIn(-far * 1.3f, 0f))
                    if (before > -far && pull.value <= -far) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            }, Orientation.Horizontal, onDragStopped = {
                if (pull.value <= -far) onReply()
                pull.animateTo(0f, spring(0.6f, 500f))
            })
            .padding(top = if (bubble.joinsAbove) 2.dp else 7.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(24.dp).graphicsLayer { val part = (-pull.value / far).coerceIn(0f, 1f); alpha = part; scaleX = part; scaleY = part }, MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().graphicsLayer { translationX = pull.value }, if (mine) Arrangement.End else Arrangement.Start, Alignment.Bottom) {
            if (group && !mine) {
                if (bubble.joinsBelow) Spacer(Modifier.width(42.dp)) else when (val who = message.senderId) {
                    is TdApi.MessageSenderUser -> UserAvatar(Store.users[who.userId], 34.dp, Modifier.padding(end = 0.dp).press(leaf()) { Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(who.userId, false)).id } })
                    is TdApi.MessageSenderChat -> Store.chats[who.chatId]?.let { ChatAvatar(it, 34.dp) }
                    else -> Unit
                }
                if (!bubble.joinsBelow) Spacer(Modifier.width(8.dp))
            }
            val corner = Prefs.corner.dp
            val small = minOf(7, Prefs.corner).dp
            val tip = minOf(4, Prefs.corner).dp
            // The sharp corner of the leaf points at the person who speaks.
            val shape = if (mine) RoundedCornerShape(corner, if (bubble.joinsAbove) small else corner, if (bubble.joinsBelow) small else tip, corner)
            else RoundedCornerShape(if (bubble.joinsAbove) small else corner, corner, corner, if (bubble.joinsBelow) small else tip)
            val bare = content is TdApi.MessageSticker || content is TdApi.MessageVideoNote || content is TdApi.MessageAnimatedEmoji || content is TdApi.MessageDice || (content is TdApi.MessageText && !Phrases.isSealed(content.text.text) && bigEmoji(content.text.text) > 0)
            val touch = remember { MutableInteractionSource() }
            Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = wide)) {
                Box(
                    (if (bare) Modifier else Modifier.clip(shape).background(ink.fill))
                        .combinedClickable(touch, if (bare) null else androidx.compose.material3.ripple(), onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onMenu() }, onDoubleClick = { react(message, "❤") }, onClick = { if (message.sendingState is TdApi.MessageSendingStateFailed) onMenu() }),
                ) { Inside(bubble, chat, ink, bare, group && !mine && !bubble.joinsAbove, onJump, onMenu, openFile) }
                Reactions(message, ink)
                (message.replyMarkup as? TdApi.ReplyMarkupInlineKeyboard)?.let { Keys(message, it) }
            }
        }
    }
}

fun react(message: TdApi.Message, emoji: String) {
    val already = message.interactionInfo?.reactions?.reactions?.any { it.isChosen && (it.type as? TdApi.ReactionTypeEmoji)?.emoji == emoji } == true
    Td.act {
        val type = TdApi.ReactionTypeEmoji(emoji)
        if (already) Td.ask(TdApi.RemoveMessageReaction(message.chatId, message.id, type)) else Td.ask(TdApi.AddMessageReaction(message.chatId, message.id, type, false, true)).also { Burst.fire(emoji) }
    }
}

@Composable
private fun Inside(bubble: Bubble, chat: TdApi.Chat, ink: Ink, bare: Boolean, named: Boolean, onJump: (Long) -> Unit, onMenu: () -> Unit, openFile: (String, String) -> Unit) {
    val message = bubble.message
    val content = message.content
    val pad = Modifier.padding(horizontal = 13.dp)
    // The width of the time and the marks that stand after the last word.
    val tail = 34 + (if (message.editDate > 0) 30 else 0) + (if (message.isOutgoing && !message.isChannelPost) 18 else 0) + (if (message.isChannelPost) 34 else 0)
    val sender = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L

    // The phrase of the chat is taken off here, and only for the screen.
    val raw = Words.text(content)
    val opened = remember(message.id, bubble.version, Phrases.version) { raw?.text?.let { Phrases.open(chat.id, sender, it) } }
    val text = opened?.text ?: raw
    val locked = raw != null && opened == null && Phrases.isSealed(raw.text)
    val naked = Phrases.entry(chat.id)?.let { !message.isOutgoing && raw != null && raw.text.isNotEmpty() && opened == null && !locked && message.date >= it.since } == true

    Column(Modifier.width(IntrinsicSize.Max).widthIn(min = if (bare) 0.dp else 64.dp).padding(top = if (bare) 0.dp else 8.dp)) {
        if (named && !bare) {
            val color = when (val who = message.senderId) {
                is TdApi.MessageSenderUser -> Store.users[who.userId]?.accentColorId ?: 0
                is TdApi.MessageSenderChat -> Store.chats[who.chatId]?.accentColorId ?: 0
                else -> 0
            }
            Text(Store.name(message.senderId), pad.padding(bottom = 2.dp), color = Looks.person(color, ink.back), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        message.forwardInfo?.let { info ->
            val from = when (val origin = info.origin) {
                is TdApi.MessageOriginUser -> Store.name(Store.users[origin.senderUserId])
                is TdApi.MessageOriginHiddenUser -> origin.senderName
                is TdApi.MessageOriginChat -> Store.chats[origin.senderChatId]?.title.orEmpty()
                is TdApi.MessageOriginChannel -> Store.chats[origin.chatId]?.title.orEmpty()
                else -> ""
            }
            if (!bare) Text(say("Переслано от $from", "Forwarded from $from"), pad.padding(bottom = 4.dp), color = ink.accent, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        (message.replyTo as? TdApi.MessageReplyToMessage)?.let { Quote(it, chat.id, ink, bare, onJump) }
        if (naked) Row(pad.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LockOpen, null, Modifier.size(14.dp), MaterialTheme.colorScheme.error)
            Text(say("пришло без фразы", "came without the phrase"), Modifier.padding(start = 5.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        }

        val vanishing = message.selfDestructType != null
        when (content) {
            is TdApi.MessageText -> {
                val big = if (bare) bigEmoji(content.text.text) else 0
                when {
                    big > 0 -> Text(content.text.text, Modifier.padding(horizontal = 6.dp), fontSize = listOf(0, 72, 60, 48)[big].sp, lineHeight = 84.sp)
                    locked -> Text(say("🔐 Зашифровано фразой. Нажми на замок вверху и введи её", "🔐 Sealed with a phrase. Press the lock above and type it"), pad.widthIn(max = 280.dp), color = ink.soft, style = MaterialTheme.typography.bodyMedium)
                    text != null -> Rich(text, ink.text, ink.accent, pad, tail = tail)
                }
                if (opened?.foreign == true) Text(say("Автор текста другой человек", "The text was written by somebody else"), pad, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                content.linkPreview?.let { Preview(it, ink) }
            }
            is TdApi.MessagePhoto -> {
                if (vanishing || content.isSecret) Vanish(message, ink, say("Исчезающее фото", "Disappearing photo")) else {
                    val size = content.photo.forChat()
                    Picture(size?.photo, content.photo.minithumbnail, Modifier.padding(horizontal = 4.dp).widthIn(min = 170.dp, max = 330.dp).fillMaxWidth().aspectRatio(ratio(size?.width ?: 1, size?.height ?: 1).coerceIn(0.6f, 2.2f)).clip(RoundedCornerShape((Prefs.corner - 4).coerceAtLeast(4).dp)).press { Way.go(Place.Picture(message.chatId, message.id)) }, load = Prefs.photosNow)
                }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageVideo -> {
                if (vanishing || content.isSecret) Vanish(message, ink, say("Исчезающее видео", "Disappearing video")) else Box(Modifier.padding(horizontal = 4.dp).widthIn(min = 190.dp, max = 330.dp).fillMaxWidth().aspectRatio(ratio(content.video.width, content.video.height).coerceIn(0.6f, 2.2f)).clip(RoundedCornerShape((Prefs.corner - 4).coerceAtLeast(4).dp)).press { Way.go(Place.Picture(message.chatId, message.id)) }, contentAlignment = Alignment.Center) {
                    Picture(content.cover?.forChat()?.photo ?: content.video.thumbnail?.file, content.video.minithumbnail, Modifier.fillMaxSize())
                    Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.45f), Round), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, say("Смотреть", "Play"), Modifier.size(32.dp), Color.White) }
                    Text(Words.clock(content.video.duration), Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageAnimation -> {
                val state = fileState(content.animation.animation, Prefs.photosNow)
                Box(Modifier.padding(horizontal = 4.dp).widthIn(min = 170.dp, max = 300.dp).fillMaxWidth().aspectRatio(ratio(content.animation.width, content.animation.height).coerceIn(0.6f, 2.2f)).clip(RoundedCornerShape((Prefs.corner - 4).coerceAtLeast(4).dp)), contentAlignment = Alignment.Center) {
                    Picture(content.animation.thumbnail?.file, content.animation.minithumbnail, Modifier.fillMaxSize())
                    val path = state?.path
                    if (path != null && !Prefs.still) Film(path, Modifier.fillMaxSize(), silent = true) else if (path == null) Progress(state, Icons.Rounded.PlayArrow) { toggleLoad(state) }
                }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageDocument -> {
                Box(pad.padding(vertical = 4.dp)) { FileLine(content.document.fileName, content.document.document.size, content.document.document, ink.text, ink.soft, ink.accent, ink.onAccent) { openFile(it, content.document.fileName) } }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageAudio -> {
                Row(pad.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val state = fileState(content.audio.audio, load = false)
                    Progress(state, Icons.Rounded.MusicNote, size = 48, back = ink.accent, tint = ink.onAccent) { state?.path?.let { io.github.rostgram.phone.Player.toggle(context, message.id, it) } ?: toggleLoad(state) }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(content.audio.title.ifEmpty { content.audio.fileName }, color = ink.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${content.audio.performer}  ${Words.clock(content.audio.duration)}".trim(), color = ink.soft, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageVoiceNote -> {
                Box(pad.padding(vertical = 4.dp)) { Voice(message, content.voiceNote.voice, content.voiceNote.duration, content.voiceNote.waveform, ink.soft, ink.accent, ink.onAccent, content.isListened || message.isOutgoing) }
                Caption(text, ink, pad, tail)
            }
            is TdApi.MessageVideoNote -> Circle(message, content.videoNote)
            is TdApi.MessageSticker -> Stick(content.sticker, Modifier.width(184.dp).press { Td.act { val set = Td.ask(TdApi.GetStickerSet(content.sticker.setId)); Way.stickers = set.name } })
            is TdApi.MessageAnimatedEmoji -> content.animatedEmoji.sticker?.let { Stick(it, Modifier.width(118.dp)) } ?: Text(content.emoji, fontSize = 72.sp, lineHeight = 84.sp)
            is TdApi.MessageDice -> Text("${content.emoji} ${content.value.takeIf { it > 0 } ?: ""}", fontSize = 56.sp, lineHeight = 66.sp)
            is TdApi.MessageCall -> Box(pad.padding(bottom = 4.dp)) { CallLine(message, content, ink.text, ink.accent, ink.onAccent) { Store.person(chat)?.let { Calls.call(it.id) } } }
            is TdApi.MessageLocation -> Spot(content.location, "", ink, pad)
            is TdApi.MessageVenue -> Spot(content.venue.location, content.venue.title, ink, pad)
            is TdApi.MessageContact -> Row(pad.padding(vertical = 4.dp).press(RoundedCornerShape(14.dp)) { if (content.contact.userId != 0L) Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(content.contact.userId, false)).id } else Links.open("tel:${content.contact.phoneNumber}") }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(ink.accent, leaf(50, 20)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Person, null, tint = ink.onAccent) }
                Column(Modifier.padding(start = 12.dp)) {
                    Text("${content.contact.firstName} ${content.contact.lastName}".trim(), color = ink.text, style = MaterialTheme.typography.titleSmall)
                    Text("+${content.contact.phoneNumber.removePrefix("+")}", color = ink.soft, style = MaterialTheme.typography.labelMedium)
                }
            }
            is TdApi.MessagePoll -> PollBox(message, content.poll, ink, pad)
            else -> Text(say("RostGram такое ещё не показывает", "RostGram cannot show this yet"), pad.widthIn(max = 260.dp), color = ink.soft, style = MaterialTheme.typography.bodyMedium)
        }
        Foot(bubble, ink, bare, over = content is TdApi.MessageText && !bare && !locked && content.linkPreview == null && opened?.foreign != true || (text != null && text.text.isNotEmpty() && content !is TdApi.MessageText && !bare))
    }
}

@Composable
private fun Caption(text: TdApi.FormattedText?, ink: Ink, pad: Modifier, tail: Int) {
    if (text != null && text.text.isNotEmpty()) Rich(text, ink.text, ink.accent, pad.padding(top = 6.dp).widthIn(max = 330.dp), tail = tail)
}

/** The time and the marks. Under a text they take the free end of its last line. */
@Composable
private fun Foot(bubble: Bubble, ink: Ink, bare: Boolean, over: Boolean) {
    val message = bubble.message
    Row(
        Modifier.fillMaxWidth().padding(end = if (bare) 4.dp else 11.dp, bottom = if (bare) 2.dp else 6.dp).then(if (over) Modifier.graphicsLayer { translationY = -1.dp.toPx() }.height(3.dp) else Modifier),
        Arrangement.End, Alignment.Bottom,
    ) {
        val back = if (bare) Modifier.background(ink.back.copy(alpha = 0.8f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier
        Row(back.then(if (over) Modifier.wrapUp() else Modifier), verticalAlignment = Alignment.CenterVertically) {
            if (message.interactionInfo?.viewCount?.let { it > 0 } == true && message.isChannelPost) Text("${short(message.interactionInfo!!.viewCount)}  ", color = ink.soft, style = MaterialTheme.typography.labelSmall)
            if (message.editDate > 0) Text(say("изм. ", "edited "), color = ink.soft, style = MaterialTheme.typography.labelSmall)
            Text(Words.hour(message.date), color = ink.soft, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            if (message.isOutgoing && !message.isChannelPost) {
                val failed = message.sendingState is TdApi.MessageSendingStateFailed
                Icon(
                    if (failed) Icons.Rounded.ErrorOutline else if (message.sendingState != null) Icons.Rounded.Schedule else if (bubble.read) Icons.Rounded.DoneAll else Icons.Rounded.Check,
                    if (failed) say("Не отправлено", "Not sent") else if (bubble.read) say("Прочитано", "Read") else say("Отправлено", "Sent"), Modifier.padding(start = 3.dp).size(15.dp),
                    if (failed) MaterialTheme.colorScheme.error else if (bubble.read) ink.accent else ink.soft,
                )
            }
        }
    }
}

/** Takes no height of its own and is drawn above its place. */
private fun Modifier.wrapUp() = layout { measurable, constraints ->
    val inside = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(inside.width, 0) { inside.place(0, -inside.height) }
}

fun short(number: Int) = when {
    number >= 1_000_000 -> "%.1fM".format(number / 1e6)
    number >= 10_000 -> "${number / 1000}K"
    else -> "$number"
}

@Composable
private fun Quote(reply: TdApi.MessageReplyToMessage, chat: Long, ink: Ink, bare: Boolean, onJump: (Long) -> Unit) {
    val source by produceState<TdApi.Message?>(null, reply.messageId) { if (reply.messageId != 0L && reply.chatId == chat) value = Td.call { TdApi.GetMessage(chat, reply.messageId) } }
    val text = reply.quote?.text?.text ?: source?.let(Words::preview) ?: say("Сообщение", "Message")
    val name = source?.let { Store.name(it.senderId) }.orEmpty()
    Row(
        Modifier.padding(horizontal = if (bare) 0.dp else 8.dp).padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (bare) ink.back else ink.accent.copy(alpha = 0.12f))
            .press { if (reply.chatId == chat) onJump(reply.messageId) }.height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(ink.accent))
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            if (name.isNotEmpty()) Text(name, color = ink.accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text, color = ink.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Preview(link: TdApi.LinkPreview, ink: Ink) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp).widthIn(max = 320.dp).clip(RoundedCornerShape(12.dp)).background(ink.accent.copy(alpha = 0.10f)).press { Links.open(link.url) }.height(IntrinsicSize.Min)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(ink.accent))
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (link.siteName.isNotEmpty()) Text(link.siteName, color = ink.accent, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (link.title.isNotEmpty()) Text(link.title, color = ink.text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (link.description.text.isNotEmpty()) Text(link.description.text, color = ink.text, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            val photo = when (val type = link.type) {
                is TdApi.LinkPreviewTypePhoto -> type.photo
                is TdApi.LinkPreviewTypeArticle -> type.photo
                is TdApi.LinkPreviewTypeWebApp -> type.photo
                else -> null
            }
            photo?.size(700)?.let { Picture(it.photo, photo.minithumbnail, Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(ratio(it.width, it.height).coerceIn(0.8f, 2.4f)).clip(RoundedCornerShape(10.dp))) }
        }
    }
}

/** A thing that is shown once: it is opened by a tap and the other side learns about it. */
@Composable
private fun Vanish(message: TdApi.Message, ink: Ink, name: String) {
    Row(Modifier.padding(horizontal = 13.dp, vertical = 4.dp).press(RoundedCornerShape(14.dp)) { Way.go(Place.Picture(message.chatId, message.id)); Td.act { Td.ask(TdApi.OpenMessageContent(message.chatId, message.id)) } }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(ink.accent, Round), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.LocalFireDepartment, null, tint = ink.onAccent) }
        Text(name, Modifier.padding(start = 12.dp), color = ink.text, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Spot(place: TdApi.Location, name: String, ink: Ink, pad: Modifier) {
    Row(pad.padding(vertical = 4.dp).press(RoundedCornerShape(14.dp)) { Links.open("https://www.openstreetmap.org/?mlat=${place.latitude}&mlon=${place.longitude}#map=16/${place.latitude}/${place.longitude}") }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(ink.accent, leaf(50, 20)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Map, null, tint = ink.onAccent) }
        Column(Modifier.padding(start = 12.dp)) {
            Text(name.ifEmpty { say("Место на карте", "Location") }, color = ink.text, style = MaterialTheme.typography.titleSmall)
            Text("%.5f, %.5f".format(java.util.Locale.ROOT, place.latitude, place.longitude), color = ink.soft, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun PollBox(message: TdApi.Message, poll: TdApi.Poll, ink: Ink, pad: Modifier) {
    Column(pad.widthIn(min = 230.dp, max = 330.dp).padding(bottom = 6.dp)) {
        Text(poll.question.text, color = ink.text, style = MaterialTheme.typography.titleMedium)
        Text(if (poll.isClosed) say("Опрос закрыт", "The poll is closed") else if (poll.isAnonymous) say("Анонимный опрос", "Anonymous poll") else say("Открытый опрос", "Public poll"), Modifier.padding(bottom = 6.dp), color = ink.soft, style = MaterialTheme.typography.labelMedium)
        val voted = poll.options.any { it.isChosen }
        poll.options.forEachIndexed { i, option ->
            Column(Modifier.fillMaxWidth().press(RoundedCornerShape(12.dp), enabled = !poll.isClosed) {
                val now = poll.options.withIndex().filter { it.value.isChosen }.map { it.index }
                val next = if (option.isChosen) now - i else if (poll.allowsMultipleAnswers) now + i else listOf(i)
                Td.act { Td.ask(TdApi.SetPollAnswer(message.chatId, message.id, next.toIntArray())) }
            }.padding(vertical = 7.dp)) {
                Row {
                    Text(option.text.text, Modifier.weight(1f), color = ink.text, style = MaterialTheme.typography.bodyMedium)
                    if (voted || poll.isClosed) Text("${option.votePercentage}%", Modifier.padding(start = 10.dp), color = ink.accent, style = MaterialTheme.typography.labelLarge)
                    if (option.isChosen) Icon(Icons.Rounded.Check, say("Твой голос", "Your vote"), Modifier.padding(start = 4.dp).size(18.dp), ink.accent)
                }
                val part by animateFloatAsState(if (voted || poll.isClosed) option.votePercentage / 100f else 0f, spring(0.8f, 200f), label = "vote")
                LinearProgressIndicator({ part }, Modifier.padding(top = 5.dp).fillMaxWidth().height(5.dp), ink.accent, ink.accent.copy(alpha = 0.16f), drawStopIndicator = {})
            }
        }
        Text(io.github.rostgram.core.many(poll.totalVoterCount, "голос", "голоса", "голосов", "vote", "votes"), color = ink.soft, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Reactions(message: TdApi.Message, ink: Ink) {
    val all = message.interactionInfo?.reactions?.reactions?.takeIf { it.isNotEmpty() } ?: return
    FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) {
        for (one in all) {
            val emoji = (one.type as? TdApi.ReactionTypeEmoji)?.emoji
            val back by animateColorAsState(if (one.isChosen) MaterialTheme.colorScheme.primary else ink.back, label = "reaction")
            val front = if (one.isChosen) MaterialTheme.colorScheme.onPrimary else ink.text
            Surface(Modifier.press(leaf(50, 24)) { if (emoji != null) react(message, emoji) }, leaf(50, 24), back, front) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(emoji ?: if (one.type is TdApi.ReactionTypePaid) "⭐" else "✨", fontSize = 15.sp)
                    Text(short(one.totalCount), Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Buttons under the messages of bots. */
@Composable
private fun Keys(message: TdApi.Message, keys: TdApi.ReplyMarkupInlineKeyboard) {
    Column(Modifier.padding(top = 4.dp).widthIn(min = 200.dp), Arrangement.spacedBy(4.dp)) {
        for (row in keys.rows) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            for (key in row) Surface(Modifier.weight(1f).press(RoundedCornerShape(14.dp)) {
                when (val type = key.type) {
                    is TdApi.InlineKeyboardButtonTypeUrl -> Links.open(type.url)
                    is TdApi.InlineKeyboardButtonTypeCopyText -> Links.copy(type.text)
                    is TdApi.InlineKeyboardButtonTypeUser -> Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(type.userId, false)).id }
                    is TdApi.InlineKeyboardButtonTypeCallback -> Td.act {
                        val answer = Td.ask(TdApi.GetCallbackQueryAnswer(message.chatId, message.id, TdApi.CallbackQueryPayloadData(type.data)))
                        if (answer.text.isNotEmpty()) Td.troubles.tryEmit(answer.text)
                        if (answer.url.isNotEmpty()) Links.open(answer.url)
                    }
                    else -> Td.troubles.tryEmit(say("Эту кнопку RostGram ещё не умеет нажимать", "RostGram cannot press this button yet"))
                }
            }, RoundedCornerShape(14.dp), chatColors.theirs, chatColors.theirsAccent) {
                Text(key.text, Modifier.padding(horizontal = 10.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
