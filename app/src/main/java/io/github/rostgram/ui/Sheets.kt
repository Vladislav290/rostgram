package io.github.rostgram.ui

import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Bookmark
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.rostgram.core.Bubble
import io.github.rostgram.core.Folder
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@Composable
fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    containerColor = MaterialTheme.colorScheme.surface, contentWindowInsets = { NoInsets },
) { Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp), content = content) }

/** What can be done with a message. */
@Composable
fun MessageMenu(bubble: Bubble, chat: TdApi.Chat, close: () -> Unit, onReply: () -> Unit, onEdit: () -> Unit, onForward: () -> Unit) {
    val message = bubble.message
    val can by produceState<TdApi.MessageProperties?>(null, message.id) { value = Td.call { TdApi.GetMessageProperties(message.chatId, message.id) } }
    val emojis by produceState<List<String>>(emptyList(), message.id) {
        val found = Td.call { TdApi.GetMessageAvailableReactions(message.chatId, message.id, 8) } ?: return@produceState
        value = (found.topReactions.toList() + found.popularReactions).filter { !it.needsPremium }.mapNotNull { (it.type as? TdApi.ReactionTypeEmoji)?.emoji }.distinct().take(24)
    }
    var deleting by remember { mutableStateOf(false) }
    var translated by remember { mutableStateOf<String?>(null) }
    fun act(block: suspend () -> Unit) {
        close()
        Td.act { block() }
    }
    Sheet(close) {
        if (emojis.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            items(emojis) { emoji ->
                Box(Modifier.size(50.dp).press(leaf(50, 20)) { react(message, emoji); close() }.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 25.sp) }
            }
        }
        if (deleting) {
            Text(say("Удалить сообщение?", "Delete the message?"), Modifier.fillMaxWidth().padding(18.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Group {
                val everyone = say("Удалить у всех", "Delete for everyone")
                if (can?.canBeDeletedForAllUsers == true) Line(everyone, icon = Icons.Rounded.DeleteForever, onClick = { act { Td.ask(TdApi.DeleteMessages(message.chatId, longArrayOf(message.id), true)) } })
                if (can?.canBeDeletedOnlyForSelf == true) Line(say("Удалить у себя", "Delete for me"), icon = Icons.Rounded.Delete, onClick = { act { Td.ask(TdApi.DeleteMessages(message.chatId, longArrayOf(message.id), false)) } })
                Line(say("Не удалять", "Keep it"), icon = Icons.AutoMirrored.Rounded.Reply, onClick = close)
            }
            return@Sheet
        }
        Group {
            if (message.sendingState is TdApi.MessageSendingStateFailed) Line(say("Отправить ещё раз", "Send again"), icon = Icons.Rounded.Refresh, onClick = { act { Td.ask(TdApi.ResendMessages(message.chatId, longArrayOf(message.id), null, 0)) } })
            if (can?.canBeReplied == true) Line(say("Ответить", "Reply"), icon = Icons.AutoMirrored.Rounded.Reply, onClick = { onReply(); close() })
            val text = Words.opened(message)
            if (text.isNotEmpty() && message.canBeSaved) Line(say("Скопировать", "Copy"), icon = Icons.Rounded.ContentCopy, onClick = { Links.copy(text, secret = chat.type is TdApi.ChatTypeSecret || Phrases.entry(chat.id) != null); close() })
            // The text of a sealed or secret chat is not shown to the server.
            if (text.isNotBlank() && !message.isOutgoing && chat.type !is TdApi.ChatTypeSecret && Phrases.entry(chat.id) == null) Line(say("Перевести", "Translate"), translated, Icons.Rounded.Translate, onClick = {
                Td.act { translated = Td.ask(TdApi.TranslateMessageText(message.chatId, message.id, io.github.rostgram.core.Tongue.code, "")).text }
            })
            if (can?.canBeEdited == true && Words.text(message.content) != null) Line(say("Изменить", "Edit"), icon = Icons.Rounded.Edit, onClick = { onEdit(); close() })
            if (can?.canBeForwarded == true) Line(say("Переслать", "Forward"), icon = Icons.AutoMirrored.Rounded.Forward, onClick = { onForward(); close() })
            // The sealed text stays in its chat, see Forward.
            if (Prefs.saveButton && can?.canBeForwarded == true && !message.isOutgoing && Phrases.entry(chat.id) == null) Line(say("В избранное", "To saved messages"), icon = Icons.Rounded.Bookmark, onClick = {
                act {
                    val saved = Td.ask(TdApi.CreatePrivateChat(Store.me, false)).id
                    Td.ask(TdApi.ForwardMessages(saved, null, message.chatId, longArrayOf(message.id), TdApi.MessageSendOptions().apply { disableNotification = true }, false, false))
                    Td.troubles.tryEmit(say("Сохранено в избранном", "Kept in saved messages"))
                }
            })
            if (can?.canBePinned == true) Line(if (message.isPinned) say("Открепить", "Unpin") else say("Закрепить", "Pin"), icon = Icons.Rounded.PushPin, onClick = {
                act { if (message.isPinned) Td.ask(TdApi.UnpinChatMessage(message.chatId, message.id)) else Td.ask(TdApi.PinChatMessage(message.chatId, message.id, true, false)) }
            })
            if (Prefs.ghost && !message.isOutgoing && message.id > chat.lastReadInboxMessageId) Line(say("Отметить прочитанным", "Mark as read"), say("Собеседник увидит, что ты прочитал", "The other side will see that you have read it"), Icons.Rounded.DoneAll, onClick = { act { Td.ask(TdApi.ViewMessages(message.chatId, longArrayOf(message.id), TdApi.MessageSourceChatHistory(), true)) } })
            if (can?.canBeDeletedForAllUsers == true || can?.canBeDeletedOnlyForSelf == true) Line(say("Удалить", "Delete"), icon = Icons.Rounded.Delete, tint = MaterialTheme.colorScheme.errorContainer, onTint = MaterialTheme.colorScheme.onErrorContainer, onClick = { deleting = true })
        }
    }
}

@Composable
fun Forward(message: TdApi.Message, close: () -> Unit) {
    val rows by remember { Store.list(Folder.MAIN) }.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(true) }
    Sheet(close) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(say("Кому переслать?", "Forward to"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            FilterChip(hidden, { hidden = !hidden }, { Text(say("Без автора", "No author")) }, shape = RoundedCornerShape(14.dp))
        }
        LazyColumn(Modifier.height(460.dp).padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(rows, { it.id }) { row ->
                ChatLine(row, null) {
                    close()
                    Td.act {
                        // The open text of a sealed message must not leave by itself: it goes sealed, as it is.
                        if (Phrases.entry(row.id) != null) throw TdError(0, say("В чат с фразой переслать нельзя: напиши сам", "You cannot forward into a chat with a phrase: write it yourself"))
                        Td.ask(TdApi.ForwardMessages(row.id, null, message.chatId, longArrayOf(message.id), TdApi.MessageSendOptions(), hidden, false))
                        Way.asked = row.id
                    }
                }
            }
        }
    }
}

/** The phrase that two people share. */
@Composable
fun PhraseSheet(chat: TdApi.Chat, close: () -> Unit) {
    var phrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val set = Phrases.version.let { Phrases.entry(chat.id) != null }
    val print = Phrases.version.let { Phrases.fingerprint(chat.id) }
    Sheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(76.dp).clip(leaf(50, 14)).background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.EnhancedEncryption, null, Modifier.size(36.dp), MaterialTheme.colorScheme.onTertiaryContainer) }
            Text(say("Фраза на двоих", "A phrase for two"), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall)
            Text(
                if (set) say("Тексты шифруются на телефоне. Сравните эти знаки голосом или при встрече, они должны совпасть:", "Texts are encrypted on the phone. Compare these signs aloud or in person, they have to be the same:")
                else say("Введите оба одну и ту же фразу. Тексты будут шифроваться ещё до отправки, и Telegram увидит только набор букв. Работает с RostGram и Veilgram", "Both of you type the same phrase. Texts will be encrypted before they are sent, and Telegram will see only a set of letters. Works with RostGram and Veilgram"),
                Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (set) Text(print.orEmpty(), Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.tertiary)
            OutlinedTextField(
                phrase, { phrase = it }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text(if (set) say("Новая фраза", "New phrase") else say("Фраза", "Phrase")) }, singleLine = true, shape = RoundedCornerShape(20.dp),
                trailingIcon = { IconButton({ phrase = Phrases.random(); Links.copy(phrase, secret = true) }) { Icon(Icons.Rounded.Casino, say("Придумать и скопировать", "Make one and copy")) } },
                supportingText = { Text(say("Передай её не через Telegram. Забудешь фразу, и старые сообщения не прочитать никому. Файлы так не шифруются", "Do not send it over Telegram. If you forget it, nobody can read the old messages. Files are not encrypted this way")) },
            )
            Button({
                busy = true
                Td.act {
                    try {
                        if (!Phrases.set(chat.id, chat.type, Store.me, phrase.trim())) throw TdError(0, say("Не вышло сделать ключ", "Could not make the key"))
                        phrase = ""
                    } finally { busy = false }
                }
            }, Modifier.fillMaxWidth().padding(top = 14.dp).height(56.dp), enabled = phrase.trim().length >= Phrases.SHORTEST && !busy) {
                if (busy) LoadingIndicator(Modifier.size(32.dp), MaterialTheme.colorScheme.onPrimary) else Text(if (phrase.isNotEmpty() && phrase.trim().length < Phrases.SHORTEST) say("Хотя бы ${Phrases.SHORTEST} знаков", "At least ${Phrases.SHORTEST} letters") else if (set) say("Сменить", "Change") else say("Включить", "Turn on"))
            }
            if (set) TextButton({ Phrases.forget(chat.id); close() }) { Text(say("Убрать фразу", "Remove the phrase"), color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Photos and files right before they are sent. */
@Composable
fun PickedSheet(files: List<Uri>, start: Boolean, secret: Boolean, text: String, close: () -> Unit, send: (String, Boolean, Int) -> Unit) {
    var caption by remember { mutableStateOf(text) }
    var file by remember { mutableStateOf(start) }
    var vanish by remember { mutableIntStateOf(0) }
    Sheet(close) {
        if (!start) LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files) { AsyncImage(it, null, Modifier.size(if (files.size == 1) 220.dp else 150.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop) }
        } else Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
            Text(io.github.rostgram.core.many(files.size, "файл", "файла", "файлов", "file", "files"), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth().padding(top = 14.dp), label = { Text(say("Подпись", "Caption")) }, shape = RoundedCornerShape(20.dp), maxLines = 4)
            if (!start) {
                Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(file, { file = !file; vanish = 0 }, { Text(say("Файлом", "As a file")) }, shape = RoundedCornerShape(14.dp))
                    if (!file) for (seconds in listOf(5, 30)) FilterChip(vanish == seconds, { vanish = if (vanish == seconds) 0 else seconds }, { Text(say("Исчезнет, $seconds с", "Vanishes, $seconds s")) }, shape = RoundedCornerShape(14.dp))
                }
                Text(
                    if (file) say("Уйдёт как есть, вместе с местом и камерой, если они записаны внутри", "Goes as it is, with the place and the camera if they are written inside")
                    else say("Из фото убираются место съёмки и модель камеры", "The place and the camera are taken out of photos"),
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button({ send(caption, file, if (secret || !file) vanish else 0) }, Modifier.fillMaxWidth().padding(top = 14.dp).height(56.dp)) { Text(say("Отправить", "Send"), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** A set of stickers from a link or from a sticker in the chat. */
@Composable
fun SetSheet(name: String, chat: Long, close: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val set by produceState<TdApi.StickerSet?>(null, name, version) { value = Td.call { TdApi.SearchStickerSet(name, false) } }
    Sheet(close) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(set?.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            set?.let { now ->
                Button({ Td.act { Td.ask(TdApi.ChangeStickerSet(now.id, !now.isInstalled, false)); version++ } }) { Text(if (now.isInstalled) say("Убрать", "Remove") else say("Добавить", "Add")) }
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(82.dp), Modifier.height(430.dp).padding(top = 10.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(set?.stickers?.toList().orEmpty(), { it.id }) { sticker ->
                Stick(sticker, Modifier.fillMaxWidth().press(RoundedCornerShape(16.dp)) { close(); Td.act { io.github.rostgram.core.Send.sticker(chat, sticker) } }, moving = false)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** An invitation to a closed chat: first what it is, then the button. */
@Composable
fun InviteSheet(invite: Way.Invite, close: () -> Unit) = Sheet(close) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(invite.title, 0, null, invite.title.hashCode(), 84.dp)
        Text(invite.title, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(io.github.rostgram.core.many(invite.people, "участник", "участника", "участников", "member", "members"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({
            close()
            Td.act {
                when (val result = Td.ask(TdApi.JoinChatByInviteLink(invite.link))) {
                    is TdApi.ChatJoinResultSuccess -> Way.asked = result.chatId
                    is TdApi.ChatJoinResultRequestSent -> Td.troubles.tryEmit(say("Заявка отправлена", "The request was sent"))
                    else -> Td.troubles.tryEmit(say("Вступить не вышло", "Could not join"))
                }
            }
        }, Modifier.fillMaxWidth().padding(top = 18.dp).height(56.dp)) { Text(if (invite.request) say("Попроситься", "Ask to join") else say("Вступить", "Join")) }
    }
}
