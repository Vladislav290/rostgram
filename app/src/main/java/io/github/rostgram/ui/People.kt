package io.github.rostgram.ui

import androidx.compose.material.icons.rounded.TravelExplore
import io.github.rostgram.core.TdError
import io.github.rostgram.core.Locks
import io.github.rostgram.core.Export
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import org.drinkless.tdlib.TdApi

/** Who to write to. The contacts are the ones of the account: the address book of the phone is not read. */
@Composable
fun NewChat() {
    val people by produceState<List<TdApi.User>>(emptyList()) {
        value = Td.call { TdApi.GetContacts() }?.userIds?.toList().orEmpty().mapNotNull { Store.users[it] }.sortedBy { Store.name(it).lowercase() }
    }
    var grouping by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    val chosen = remember { mutableStateSetOf<Long>() }
    val shown = people.filter { query.isBlank() || Store.name(it).contains(query.trim(), true) }
    Column(Modifier.fillMaxSize()) {
        TopLine(if (grouping) say("Новая группа", "New group") else say("Кому написать", "Write to"), { if (grouping) { grouping = false; chosen.clear() } else Way.back() })
        OutlinedTextField(if (grouping) title else query, { if (grouping) title = it else query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(if (grouping) say("Название группы", "Name of the group") else say("Имя, @имя или номер", "Name, @name or number")) }, singleLine = true, shape = RoundedCornerShape(22.dp))
        LazyColumn(Modifier.weight(1f).padding(top = 10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!grouping) item {
                Group {
                    val asked = query.trim()
                    if (asked.length >= 5 && !asked.startsWith("+")) Line(say("Найти @${asked.removePrefix("@")}", "Find @${asked.removePrefix("@")}"), icon = Icons.Rounded.AlternateEmail, onClick = { Td.act { Way.asked = Td.ask(TdApi.SearchPublicChat(asked.removePrefix("@"))).id } })
                    if (asked.startsWith("+") && asked.length > 7) Line(say("Найти по номеру", "Find by the number"), say("Номер уйдёт в Telegram один раз и не сохранится в контактах", "The number goes to Telegram once and is not saved to contacts"), Icons.Rounded.Phone, onClick = { Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(Td.ask(TdApi.SearchUserByPhoneNumber(asked, false)).id, false)).id } })
                    Line(say("Избранное", "Saved messages"), say("Заметки для себя", "Notes for yourself"), Icons.Rounded.Bookmark, onClick = { Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(Store.me, false)).id } })
                    Line(say("Новая группа", "New group"), icon = Icons.Rounded.Group, onClick = { grouping = true })
                }
            }
            items(shown, { it.id }) { user ->
                Row(Modifier.animateItem().fillMaxWidth().padding(horizontal = 12.dp).press(RoundedCornerShape(20.dp)) {
                    if (grouping) { if (!chosen.add(user.id)) chosen.remove(user.id) } else Td.act { Way.asked = Td.ask(TdApi.CreatePrivateChat(user.id, false)).id }
                }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(user, 48.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(Store.name(user), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Words.seen(user), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (user.id in chosen) Icon(Icons.Rounded.Check, say("Выбран", "Chosen"), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (grouping) Button({ Td.act { Way.asked = Td.ask(TdApi.CreateNewBasicGroupChat(chosen.toLongArray(), title.trim(), 0)).chatId } }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp), enabled = title.isNotBlank() && chosen.isNotEmpty()) { Text(say("Создать", "Create")) }
    }
}

/** A person, a group or a channel, and what can be done with the chat. */
@Composable
fun Info(id: Long) {
    Store.pulse.collectAsStateWithLifecycle().value
    val chat = Store.chats[id] ?: return
    val user = Store.person(chat)
    val secret = (chat.type as? TdApi.ChatTypeSecret)?.let { Store.secrets[it.secretChatId] }
    val about by produceState("", id) {
        value = when (val type = chat.type) {
            is TdApi.ChatTypePrivate -> Td.call { TdApi.GetUserFullInfo(type.userId) }?.let { it.bio?.text?.ifEmpty { null } ?: it.botInfo?.shortDescription }
            is TdApi.ChatTypeSecret -> Td.call { TdApi.GetUserFullInfo(type.userId) }?.bio?.text
            is TdApi.ChatTypeSupergroup -> Td.call { TdApi.GetSupergroupFullInfo(type.supergroupId) }?.description
            is TdApi.ChatTypeBasicGroup -> Td.call { TdApi.GetBasicGroupFullInfo(type.basicGroupId) }?.description
            else -> null
        }.orEmpty()
    }
    var asking by remember { mutableStateOf("") }
    var sealing by remember { mutableStateOf(false) }
    var timing by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var wanted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Export.Form.Page) }
    val count by Export.count.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val file = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) Td.act {
            val size = Export.chat(chat, wanted, context.contentResolver.openOutputStream(uri, "wt") ?: throw TdError(0, say("Файл не открылся", "The file did not open")))
            Td.troubles.tryEmit(say("Сохранено сообщений: $size", "Messages saved: $size"))
        }
    }
    val self = user?.id == Store.me
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopLine("", Way::back)
        Column(Modifier.fillMaxWidth().padding(bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ChatAvatar(chat, 128.dp)
            Text(Store.title(chat), Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(Store.status(chat), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val names = user?.usernames?.activeUsernames?.toList() ?: (chat.type as? TdApi.ChatTypeSupergroup)?.let { Store.supergroups[it.supergroupId]?.usernames?.activeUsernames?.toList() }.orEmpty()
        if (about.isNotEmpty() || names.isNotEmpty() || !user?.phoneNumber.isNullOrEmpty()) Group {
            if (about.isNotEmpty()) Line(about, say("О себе", "About"), Icons.Rounded.Info, onClick = { Links.copy(about) })
            if (names.isNotEmpty()) Line("@${names.first()}", say("Нажми, чтобы скопировать", "Press to copy"), Icons.Rounded.AlternateEmail, onClick = { Links.copy("@${names.first()}"); Td.troubles.tryEmit(say("Скопировано", "Copied")) })
            if (names.isNotEmpty()) Line(say("Где ещё этот ник", "Where else this nickname is"), say("Поиск по 900 сайтам", "A search on 900 sites"), Icons.Rounded.TravelExplore, onClick = { Way.go(Place.Trace(names.first())) }, arrow = true)
            if (!user?.phoneNumber.isNullOrEmpty()) io.github.rostgram.core.Phone.shown(user).let { shown -> Line(shown, say("Номер", "Number"), Icons.Rounded.Phone, onClick = { Links.copy(shown) }); if (!self) Line(say("О номере", "About the number"), say("Страна, регион, оператор", "Country, region, operator"), Icons.Rounded.TravelExplore, onClick = { Way.go(Place.Trace("+" + user!!.phoneNumber.removePrefix("+"))) }, arrow = true) }
        }
        if (secret != null) Group(say("Секретный чат", "Secret chat")) {
            val key = secret.keyHash.takeIf { it.isNotEmpty() }?.take(16)?.joinToString("") { "%02X".format(it) }?.chunked(4)?.joinToString(" ")
            Line(key ?: say("Ключа ещё нет", "There is no key yet"), say("Если эти знаки совпадают на обоих телефонах, переписку не читает никто, даже Telegram", "If these signs are the same on both phones, nobody reads the chat, not even Telegram"), Icons.Rounded.Lock)
        }
        Group(say("Чат", "Chat")) {
            Toggle(say("Без звука", "Muted"), icon = Icons.AutoMirrored.Rounded.VolumeOff, on = Store.muted(chat)) { on -> Td.act { mute(id, on) } }
            if ((chat.type as? TdApi.ChatTypeSupergroup)?.isChannel != true && !self) {
                Line(say("Фраза на двоих", "A phrase for two"), if (Phrases.version.let { Phrases.entry(id) != null }) say("Включена: ${Phrases.fingerprint(id)}", "On: ${Phrases.fingerprint(id)}") else say("Шифровать тексты поверх Telegram", "Encrypt texts on top of Telegram"), Icons.Rounded.EnhancedEncryption, onClick = { sealing = true }, arrow = true)
                Line(say("Автоудаление", "Auto-delete"), if (chat.messageAutoDeleteTime == 0) say("Выключено", "Off") else say("Через ${Words.timer(chat.messageAutoDeleteTime)}", "After ${Words.timer(chat.messageAutoDeleteTime)}"), Icons.Rounded.Timer, onClick = { timing = true }, arrow = true)
            }
            Toggle(say("Замок на чат", "Lock on the chat"), say("Открывается пальцем, лицом или кодом телефона", "Opens with a finger, a face or the code of the phone"), Icons.Rounded.Fingerprint, Locks.has(id)) { lockChat(id, it) }
            if (secret == null && Store.writable(chat)) Line(say("Отложенные сообщения", "Scheduled messages"), icon = Icons.Rounded.Schedule, onClick = { waiting = true }, arrow = true)
            if (Export.allowed(chat)) Line(say("Сохранить чат в файл", "Save the chat to a file"), count?.let { say("Прочитано сообщений: $it", "Messages read: $it") } ?: say("Страница, текст или данные, без фото и видео", "A page, text or data, without photos and videos"), Icons.Rounded.FileDownload, onClick = { if (count == null) exporting = true }, arrow = count == null)
            if (chat.type is TdApi.ChatTypePrivate && user?.type is TdApi.UserTypeRegular && !self) Line(say("Начать секретный чат", "Start a secret chat"), say("Только на этих двух телефонах, ключа нет даже у Telegram", "Only on these two phones, even Telegram has no key"), Icons.Rounded.Lock, onClick = { Td.act { Way.asked = Td.ask(TdApi.CreateNewSecretChat(user.id)).id } })
        }
        Group {
            val red = MaterialTheme.colorScheme.errorContainer
            val onRed = MaterialTheme.colorScheme.onErrorContainer
            if (user != null && !self) Line(if (chat.blockList == null) say("Заблокировать", "Block") else say("Разблокировать", "Unblock"), icon = Icons.Rounded.Block, tint = red, onTint = onRed, onClick = { Td.act { Td.ask(TdApi.SetMessageSenderBlockList(TdApi.MessageSenderUser(user.id), if (chat.blockList == null) TdApi.BlockListMain() else null)) } })
            if (secret != null && secret.state !is TdApi.SecretChatStateClosed) Line(say("Закрыть секретный чат", "Close the secret chat"), icon = Icons.Rounded.Lock, tint = red, onTint = onRed, onClick = { asking = "close" })
            if (user == null) Line(say("Выйти", "Leave"), icon = Icons.AutoMirrored.Rounded.Logout, tint = red, onTint = onRed, onClick = { asking = "leave" })
            else Line(say("Удалить чат", "Delete the chat"), icon = Icons.Rounded.DeleteForever, tint = red, onTint = onRed, onClick = { asking = "delete" })
        }
        Spacer(Modifier.navigationBarsPadding().height(20.dp))
    }
    if (sealing) PhraseSheet(chat) { sealing = false }
    if (waiting) WaitingSheet(id) { waiting = false }
    if (exporting) Sheet({ exporting = false }) {
        Text(say("Файл не зашифрован: его прочитает любой, у кого он окажется", "The file is not encrypted: anybody who gets it can read it"), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Group {
            for ((form, name) in listOf(Export.Form.Page to say("Страница для браузера", "A page for the browser"), Export.Form.Text to say("Простой текст", "Plain text"), Export.Form.Data to say("Данные JSON", "JSON data"))) Line(name, ".${form.end}", onClick = {
                exporting = false
                wanted = form
                file.launch(Store.title(chat).filter { it.isLetterOrDigit() || it in " -_" }.trim().ifEmpty { "chat" } + ".${form.end}")
            })
        }
    }
    if (timing) Sheet({ timing = false }) {
        Text(say("Когда стирать новые сообщения", "When to delete new messages"), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        Group {
            val times = if (secret != null) listOf(0, 5, 30, 60, 3600, 86_400, 604_800) else listOf(0, 86_400, 604_800, 2_678_400)
            for (time in times) Line(if (time == 0) say("Не стирать", "Never") else say("Через ${Words.timer(time)}", "After ${Words.timer(time)}"), onClick = { timing = false; Td.act { Td.ask(TdApi.SetChatMessageAutoDeleteTime(id, time)) } }, end = if (chat.messageAutoDeleteTime == time) ({ Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) }) else null)
        }
    }
    if (asking.isNotEmpty()) {
        var both by remember { mutableStateOf(false) }
        AlertDialog({ asking = "" }, {
            Button({
                val what = asking
                asking = ""
                Td.act {
                    when (what) {
                        "close" -> Td.ask(TdApi.CloseSecretChat((chat.type as TdApi.ChatTypeSecret).secretChatId))
                        "leave" -> { Td.ask(TdApi.LeaveChat(id)); Td.call { TdApi.DeleteChatHistory(id, true, false) } }
                        else -> { Phrases.forget(id); Td.ask(TdApi.DeleteChatHistory(id, true, both)) }
                    }
                    if (what != "close") kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Way.home() }
                }
            }) { Text(when (asking) { "close" -> say("Закрыть", "Close"); "leave" -> say("Выйти", "Leave"); else -> say("Удалить", "Delete") }) }
        }, dismissButton = { TextButton({ asking = "" }) { Text(say("Отмена", "Cancel")) } }, title = { Text(Store.title(chat)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when (asking) {
                    "close" -> say("Писать в этот чат больше не выйдет, ключ сотрётся на обоих телефонах", "Nobody will be able to write here, the key is erased on both phones")
                    "leave" -> say("Чат пропадёт из списка", "The chat will leave the list")
                    else -> say("Переписка сотрётся, вернуть её нельзя", "The messages will be erased, they cannot be brought back")
                })
                if (asking == "delete" && chat.canBeDeletedForAllUsers) Toggle(say("И у собеседника", "For the other side too"), on = both) { both = it }
            }
        })
    }
}
