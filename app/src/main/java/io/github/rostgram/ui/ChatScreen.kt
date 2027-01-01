package io.github.rostgram.ui

import androidx.compose.ui.layout.layout
import androidx.compose.material.icons.rounded.Bolt
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Send
import io.github.rostgram.core.Store
import io.github.rostgram.core.Talk
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import io.github.rostgram.phone.Recorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@Composable
fun ChatScreen(id: Long, target: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val talk = remember(id) { Talk(id) }
    DisposableEffect(talk) {
        talk.open()
        onDispose { talk.close() }
    }
    Store.pulse.collectAsStateWithLifecycle().value
    val chat = Store.chats[id]
    if (chat == null) {
        LaunchedEffect(id) { Td.call { TdApi.GetChat(id) } ?: Way.back() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(56.dp)) }
        return
    }
    val bubbles by talk.bubbles.collectAsStateWithLifecycle()
    val ready by talk.ready.collectAsStateWithLifecycle()
    val atEnd by talk.atEnd.collectAsStateWithLifecycle()
    val pinned by talk.pinned.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val phrase = Phrases.version
    LaunchedEffect(phrase) { talk.refresh() }

    var reply by remember { mutableStateOf<TdApi.Message?>(null) }
    var editing by remember { mutableStateOf<TdApi.Message?>(null) }
    var chosen by remember { mutableStateOf<Bubble0?>(null) }
    var forward by remember { mutableStateOf<TdApi.Message?>(null) }
    var flash by remember { mutableLongStateOf(0L) }
    var sealing by remember { mutableStateOf(false) }

    fun jump(message: Long) {
        scope.launch {
            if (!talk.reach(message)) {
                Td.troubles.tryEmit(say("Этого сообщения больше нет", "This message is gone"))
                return@launch
            }
            delay(60)
            val at = talk.bubbles.value.indexOfFirst { it.id == message }
            if (at >= 0) {
                val far = Math.abs(at - list.firstVisibleItemIndex) > 30
                val middle = -(list.layoutInfo.viewportSize.height / 3)
                if (far || Prefs.still) list.scrollToItem(at, middle) else list.animateScrollToItem(at, middle)
                flash = message
                delay(1300)
                flash = 0
            }
        }
    }
    LaunchedEffect(ready) { if (ready && target != 0L) jump(target) }

    // Loads more while there is still a screen or two ahead.
    LaunchedEffect(talk) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.firstVisibleItemIndex }.distinctUntilChanged().collect { (last, first) ->
            val size = talk.bubbles.value.size
            if (last != null && size > 0 && last > size - 18) launch { talk.older() }
            if (first < 8 && !talk.atEnd.value) launch { talk.newer() }
        }
    }
    // What is on the screen has been read, if the person does not hide it.
    LaunchedEffect(talk, Prefs.ghost) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } to talk.bubbles.value.size }.distinctUntilChanged().collect { (ids, _) ->
            val last = Store.chats[id]?.lastReadInboxMessageId ?: 0L
            talk.seen(ids.filter { it > last })
        }
    }
    // A new message is followed only if the person was at the end already, or has sent it.
    val newest = bubbles.firstOrNull()
    LaunchedEffect(newest?.id) {
        if (newest != null && (list.firstVisibleItemIndex <= 2 || newest.message.sendingState != null)) if (Prefs.still) list.scrollToItem(0) else list.animateScrollToItem(0)
    }

    // Only what comes while the chat is open jumps out, and each message only once.
    val born = remember(id) { HashSet<Long>() }
    val before = remember(id, ready) { if (ready) talk.bubbles.value.firstOrNull()?.id ?: 0L else Long.MAX_VALUE }
    LaunchedEffect(newest?.id) {
        val message = newest?.message ?: return@LaunchedEffect
        if (message.id > before && (!message.isOutgoing || message.sendingState != null) && Burst.fits(Words.opened(message))) Burst.fire("")
    }

    val colors = chatColors
    Column(Modifier.fillMaxSize().imePadding()) {
        Top(chat, { sealing = true })
        AnimatedVisibility(pinned != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            pinned?.let { message ->
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).press { jump(message.id) }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
                    Text(Words.preview(message), Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().turning(colors.top, colors.bottom, newest?.id)) {
            colors.picture?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp), reverseLayout = true) {
                itemsIndexed(bubbles, { _, it -> it.id }, { _, it -> it.message.content.javaClass }) { _, bubble ->
                    val fresh = remember(bubble.id) { bubble.id > before && (!bubble.message.isOutgoing || bubble.message.sendingState != null) && born.add(bubble.id) }
                    Column(Modifier.born(fresh, bubble.message.isOutgoing).animateItem(fadeInSpec = spring(stiffness = Spring.StiffnessMedium), placementSpec = spring(0.86f, Spring.StiffnessMediumLow), fadeOutSpec = spring(stiffness = Spring.StiffnessMedium)).fillMaxWidth()) {
                        if (bubble.day) Day(Words.date(bubble.message.date))
                        MessageLine(
                            bubble, chat, flash == bubble.id,
                            onReply = { reply = bubble.message; editing = null }, onMenu = { chosen = Bubble0(bubble) }, onJump = ::jump,
                            openFile = { path, name -> Td.act { Shelf.open(context, path, name) } },
                        )
                    }
                }
            }
            BurstLayer()
            if (!ready && bubbles.isEmpty()) LoadingIndicator(Modifier.align(Alignment.Center).size(56.dp))
            if (ready && bubbles.isEmpty()) Text(say("Здесь пока ни слова", "Not a word here yet"), Modifier.align(Alignment.Center).clip(leaf()).background(colors.theirs).padding(horizontal = 20.dp, vertical = 12.dp), color = colors.onTheirs)
            val down by remember { derivedStateOf { list.firstVisibleItemIndex > 4 } }
            androidx.compose.animation.AnimatedVisibility(down || !atEnd, Modifier.align(Alignment.BottomEnd).padding(14.dp), enter = scaleIn(spring(0.6f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
                Box {
                    Surface(Modifier.size(48.dp).press(leaf(50, 20)) { scope.launch { talk.toEnd(); if (list.firstVisibleItemIndex > 40) list.scrollToItem(20); list.animateScrollToItem(0) } }, leaf(50, 20), MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.KeyboardArrowDown, say("К новым", "To the newest")) }
                    }
                    val left = io.github.rostgram.core.Peeked.left(chat.id, chat.unreadCount)
                if (left > 0) Count(left, false, Modifier.align(Alignment.TopCenter).graphicsLayer { translationY = -10.dp.toPx() })
                }
            }
        }
        when {
            Store.joinable(chat) -> Bottom { Button({ Td.act { Td.ask(TdApi.JoinChat(id)) } }, Modifier.fillMaxWidth().padding(12.dp).height(52.dp)) { Text(say("Вступить", "Join")) } }
            chat.type is TdApi.ChatTypeSecret && !Store.writable(chat) -> {
                val state = Store.secrets[(chat.type as TdApi.ChatTypeSecret).secretChatId]?.state
                Bottom { Notice(if (state is TdApi.SecretChatStatePending) say("Жду, пока собеседник появится в сети и примет ключ", "Waiting for the other side to come online and take the key") else say("Секретный чат закрыт", "The secret chat is closed")) }
            }
            chat.blockList != null -> Bottom { TextButton({ Td.act { Td.ask(TdApi.SetMessageSenderBlockList(sender(chat), null)) } }, Modifier.fillMaxWidth().height(56.dp)) { Text(say("Разблокировать", "Unblock")) } }
            !Store.writable(chat) -> Bottom { val muted = Store.muted(chat); TextButton({ Td.act { mute(id, !muted) } }, Modifier.fillMaxWidth().height(56.dp)) { Text(if (muted) say("Включить звук", "Unmute") else say("Выключить звук", "Mute")) } }
            else -> Writer(chat, reply, editing, { reply = null }, { editing = null }, newest?.id)
        }
    }

    chosen?.let { one ->
        MessageMenu(one.bubble, chat, { chosen = null }, onReply = { reply = one.bubble.message; editing = null }, onEdit = { editing = one.bubble.message; reply = null }, onForward = { forward = one.bubble.message })
    }
    forward?.let { message -> Forward(message) { forward = null } }
    if (sealing) PhraseSheet(chat) { sealing = false }
    if (Way.stickers.isNotEmpty()) SetSheet(Way.stickers, id) { Way.stickers = "" }
}

/** Keeps the message for the menu even if it changes meanwhile. */
class Bubble0(val bubble: io.github.rostgram.core.Bubble)

fun sender(chat: TdApi.Chat): TdApi.MessageSender = Store.person(chat)?.let { TdApi.MessageSenderUser(it.id) } ?: TdApi.MessageSenderChat(chat.id)

@Composable
private fun Bottom(content: @Composable () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Box(Modifier.fillMaxWidth().navigationBarsPadding()) { content() } }

@Composable
private fun Notice(text: String) = Text(text, Modifier.fillMaxWidth().padding(18.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Day(text: String) = Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
    Text(text, Modifier.clip(leaf(50, 24)).background(chatColors.theirs.copy(alpha = 0.86f)).padding(horizontal = 14.dp, vertical = 6.dp), color = chatColors.onTheirs, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Top(chat: TdApi.Chat, seal: () -> Unit) {
    val context = LocalContext.current
    val person = Store.person(chat)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) person?.let { Calls.call(it.id) } else Td.troubles.tryEmit(say("Без микрофона не поговорить", "A call needs the microphone"))
    }
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding().height(66.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Way::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, say("Назад", "Back")) }
        Row(Modifier.weight(1f).press(RoundedCornerShape(20.dp)) { Way.go(Place.Info(chat.id)) }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ChatAvatar(chat, 44.dp)
            Column(Modifier.padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chat.type is TdApi.ChatTypeSecret) Icon(Icons.Rounded.Lock, say("Секретный чат", "Secret chat"), Modifier.padding(end = 4.dp).size(16.dp), MaterialTheme.colorScheme.primary)
                    Text(Store.title(chat), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val status = Store.status(chat)
                if (status.isNotEmpty()) AnimatedContent(status, label = "status", transitionSpec = { fadeIn() togetherWith fadeOut() }) { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (chat.type !is TdApi.ChatTypeSupergroup || (chat.type as TdApi.ChatTypeSupergroup).isChannel.not()) IconButton(seal) {
            Icon(Icons.Rounded.EnhancedEncryption, say("Фраза для чата", "Phrase of the chat"), tint = if (Phrases.entry(chat.id) != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (person != null && person.type is TdApi.UserTypeRegular && person.id != Store.me && person.id != 777000L) IconButton({
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) Calls.call(person.id) else ask.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(Icons.Rounded.Call, say("Позвонить", "Call")) }
    }
}

/** The field at the bottom: text, stickers, files, voice. */
@Composable
private fun Writer(chat: TdApi.Chat, reply: TdApi.Message?, editing: TdApi.Message?, dropReply: () -> Unit, dropEdit: () -> Unit, beat: Any?) {
    val context = LocalContext.current
    val id = chat.id
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var text by rememberSaveable(id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue((chat.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text.orEmpty().let { TextFieldValue(it, TextRange(it.length)) }.text))
    }
    var panel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var asFile by remember { mutableStateOf(false) }
    val sealed = Phrases.version.let { Phrases.entry(id) != null }
    val secret = chat.type is TdApi.ChatTypeSecret

    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { if (it.isNotEmpty()) { picked = it; asFile = false } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) { picked = it; asFile = true } }
    LaunchedEffect(Way.shared) {
        Way.shared?.let { shared ->
            if (shared.text.isNotEmpty()) text = TextFieldValue(shared.text, TextRange(shared.text.length))
            shared.file?.let { picked = listOf(it); asFile = false }
            Way.shared = null
        }
    }
    LaunchedEffect(editing?.id) { editing?.let { message -> Words.opened(message).let { text = TextFieldValue(it, TextRange(it.length)) }; focus.requestFocus() } }
    LaunchedEffect(reply?.id) { if (reply != null) runCatching { focus.requestFocus() } }

    // The draft is kept by Telegram: in a chat with a phrase or a secret one it stays here.
    val latest by rememberUpdatedState(text.text)
    val busyEditing by rememberUpdatedState(editing != null)
    DisposableEffect(id) {
        onDispose {
            if (!busyEditing && !sealed && !secret) {
                val draft = latest.trim()
                val before = (Store.chats[id]?.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text.orEmpty()
                if (draft != before) Td.scope.launch {
                    Td.call { TdApi.SetChatDraftMessage(id, null, if (draft.isEmpty()) null else TdApi.DraftMessage(null, (System.currentTimeMillis() / 1000).toInt(), TdApi.DraftMessageContentText(TdApi.FormattedText(draft, emptyArray()), null), 0, null)) }
                }
            }
        }
    }
    LaunchedEffect(text.text.isNotEmpty(), text.text.length / 12) {
        if (text.text.isNotEmpty() && editing == null && !(Prefs.ghost && Prefs.ghostTyping)) Td.call { TdApi.SendChatAction(id, null, "", TdApi.ChatActionTyping()) }
    }

    fun send(how: Send.How = Send.How()) {
        val typed = text.text
        if (typed.isBlank()) return
        val edited = editing
        val answered = reply?.id ?: 0L
        text = TextFieldValue("")
        dropReply()
        dropEdit()
        Td.act {
            try {
                if (edited != null) Send.edit(edited, typed) else Send.text(id, typed, answered, how)
            } catch (error: Exception) {
                // Nothing that was typed gets lost.
                if (text.text.isEmpty()) text = TextFieldValue(typed, TextRange(typed.length))
                throw error
            }
        }
    }

    val recorder = remember { Recorder(context) }
    var recording by remember { mutableStateOf(false) }
    var later by remember { mutableStateOf(false) }
    DisposableEffect(recorder) { onDispose { recorder.stop(false) } }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) recording = recorder.start() }
    BackHandler(panel) { panel = false }
    BackHandler(recording) { recorder.stop(false); recording = false }

    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().animateContentSize(spring(0.9f, Spring.StiffnessMedium))) {
            val head = editing ?: reply
            AnimatedVisibility(head != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                head?.let { message ->
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (editing != null) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(if (editing != null) say("Правка", "Editing") else Store.name(message.senderId), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            Text(Words.preview(message), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ if (editing != null) { dropEdit(); text = TextFieldValue("") } else dropReply() }) { Icon(Icons.Rounded.Close, say("Отменить", "Cancel")) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().then(if (panel) Modifier else Modifier.navigationBarsPadding()).padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = if (Prefs.chroma != 0 && !Prefs.still) CHROMA else 8.dp), verticalAlignment = Alignment.Bottom) {
                if (recording) Recording(recorder, Modifier.weight(1f)) { recorder.stop(false); recording = false }
                else Box(Modifier.weight(1f)) {
                    // The light lies on the round edge of the field and shines up from it.
                    Chroma(beat, 27.dp, Modifier.matchParentSize().layout { measurable, limits ->
                        val more = CHROMA.roundToPx()
                        val light = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(limits.maxWidth + 2 * more, limits.maxHeight + more))
                        layout(limits.maxWidth, limits.maxHeight) { light.place(-more, -more) }
                    })
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(min = 54.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.padding(3.dp)) {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.Add, say("Прикрепить", "Attach")) }
                        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp)) {
                            Item(say("Фото и видео", "Photos and videos"), Icons.Rounded.Photo) { menu = false; photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                            Item(say("Файл", "File"), Icons.AutoMirrored.Rounded.InsertDriveFile) { menu = false; files.launch(arrayOf("*/*")) }
                            Item(say("Точка на карте", "Point on the map"), Icons.Rounded.Place) { menu = false; place = true }
                            for (answer in Prefs.ready.lines().filter { it.isNotBlank() }) Item(if (answer.length > 34) answer.take(33) + "…" else answer, Icons.Rounded.Bolt) { menu = false; text = insert(text, answer) }
                        }
                    }
                    Box(Modifier.weight(1f).padding(vertical = 16.dp)) {
                        if (text.text.isEmpty()) Text(if (sealed) say("Сообщение под фразой", "Message under the phrase") else if (secret) say("Секретное сообщение", "Secret message") else say("Сообщение", "Message"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        // The keyboard is asked not to learn from what is written here.
                        BasicTextField(
                            text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), maxLines = 7,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, platformImeOptions = PlatformImeOptions("nm,com.google.android.inputmethod.latin.noPersonalizedLearning")),
                        )
                    }
                    IconButton({ panel = !panel; if (panel) keyboard?.hide() else { focus.requestFocus(); keyboard?.show() } }, Modifier.padding(3.dp)) {
                        Icon(if (panel) Icons.Rounded.Keyboard else Icons.Rounded.EmojiEmotions, if (panel) say("Клавиатура", "Keyboard") else say("Стикеры", "Stickers"))
                    }
                }
                }
                val writes = text.text.isNotBlank() || editing != null
                Surface(
                    Modifier.padding(start = 8.dp).size(54.dp).press(leaf(50, 20), onLong = if (text.text.isNotBlank() && editing == null) ({ later = true }) else null) {
                        when {
                            writes -> send()
                            recording -> {
                                val done = recorder.stop(true)
                                recording = false
                                val answered = reply?.id ?: 0L
                                dropReply()
                                done?.let { Td.act { Send.voice(id, it.file, it.seconds, it.wave, answered) } }
                            }
                            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                                recording = recorder.start()
                                if (!recording) Td.troubles.tryEmit(say("Микрофон занят", "The microphone is busy"))
                            }
                            else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }.background(accentBrush()), leaf(50, 20), Color.Transparent, MaterialTheme.colorScheme.onPrimary,
                ) {
                    AnimatedContent(if (editing != null) 2 else if (writes || recording) 1 else 0, label = "send", transitionSpec = { (scaleIn(spring(0.5f), 0.4f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.4f) + fadeOut()) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(when (it) { 2 -> Icons.Rounded.Check; 1 -> Icons.AutoMirrored.Rounded.Send; else -> Icons.Rounded.Mic }, when (it) { 2 -> say("Сохранить", "Save"); 1 -> say("Отправить", "Send"); else -> say("Записать голосовое", "Record a voice message") })
                        }
                    }
                }
            }
            if (panel) {
                val answered = reply?.id ?: 0L
                Panel(id, onEmoji = { text = insert(text, it) }, onSticker = { dropReply(); Td.act { Send.sticker(id, it, answered) } }, onGif = { dropReply(); Td.act { Send.animation(id, it, answered) } })
            }
        }
    }
    if (later) LaterSheet(secret, { later = false }) { send(it) }
    // The keyboard and the panel are never open together.
    val open = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(open) { if (open) panel = false }

    if (picked.isNotEmpty()) PickedSheet(picked, asFile, secret, text.text, { picked = emptyList() }) { caption, file, vanish ->
        val all = picked
        picked = emptyList()
        text = TextFieldValue("")
        val answered = reply?.id ?: 0L
        dropReply()
        Td.act { all.forEachIndexed { i, uri -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Send.picked(context, id, uri, if (i == 0) caption else "", if (i == 0) answered else 0, file, vanish) } } }
    }
    if (place) PlaceBox({ place = false }) { latitude, longitude -> place = false; Td.act { Send.place(id, latitude, longitude) } }
}

private fun insert(value: TextFieldValue, what: String): TextFieldValue {
    val from = value.selection.min
    val text = value.text.replaceRange(from, value.selection.max, what)
    return TextFieldValue(text, TextRange(from + what.length))
}

@Composable
private fun Recording(recorder: Recorder, modifier: Modifier, cancel: () -> Unit) {
    val seconds by recorder.seconds.collectAsStateWithLifecycle()
    val level by recorder.level.collectAsStateWithLifecycle()
    val size by animateFloatAsState(1f + level * 1.6f, spring(0.5f, 600f), label = "level")
    Row(modifier.height(54.dp).clip(RoundedCornerShape(27.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(start = 22.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).graphicsLayer { scaleX = size; scaleY = size }.background(MaterialTheme.colorScheme.error, Round))
        Text(Words.clock(seconds.toInt()), Modifier.padding(start = 18.dp).weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.titleMedium)
        TextButton(cancel) { Text(say("Отменить", "Cancel"), color = MaterialTheme.colorScheme.onErrorContainer) }
    }
}

/** "52.2297, 21.0122" or a link from any map. */
fun point(text: String): Pair<Double, Double>? {
    val found = Regex("""(-?\d{1,2}[.,]\d+)\s*[,;/ ]\s*(-?\d{1,3}[.,]\d+)""").find(text.replace("%2C", ",")) ?: return null
    val latitude = found.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val longitude = found.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
    return if (latitude in -90.0..90.0 && longitude in -180.0..180.0) latitude to longitude else null
}

@Composable
private fun PlaceBox(close: () -> Unit, send: (Double, Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    val found = point(text)
    AlertDialog(
        close, { Button({ found?.let { send(it.first, it.second) } }, enabled = found != null) { Text(say("Отправить", "Send")) } }, dismissButton = { TextButton(close) { Text(say("Отмена", "Cancel")) } },
        title = { Text(say("Точка на карте", "Point on the map")) },
        text = {
            Column {
                Text(say("Приложение не знает, где ты. Вставь координаты или ссылку из карт", "The app does not know where you are. Paste coordinates or a link from a map"))
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 14.dp), placeholder = { Text("52.2297, 21.0122") }, shape = RoundedCornerShape(18.dp), singleLine = true)
            }
        },
    )
}

/** Unused space of a row is given to the bubble on the right side. */
@Composable
fun Gap(width: Int) = Box(Modifier.width(width.dp).background(Color.Transparent))
