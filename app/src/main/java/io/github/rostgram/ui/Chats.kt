package io.github.rostgram.ui

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.shadow
import io.github.rostgram.core.Locks
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.core.ChatRow
import io.github.rostgram.core.Folder
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

@Composable
fun Chats() {
    val folders by Store.folders.collectAsStateWithLifecycle()
    val pager = rememberPagerState { folders.size }
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val lists = remember { HashMap<Int, LazyListState>() }
    val current = folders.getOrNull(pager.currentPage)
    val top by remember(current) { derivedStateOf { lists[current?.id]?.let { it.firstVisibleItemIndex < 2 } ?: true } }

    if (searching) androidx.activity.compose.BackHandler { searching = false; query = "" }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Head(searching, query, { query = it }) { searching = it; if (!it) query = "" }
            val signs by io.github.rostgram.core.Guard.signs.collectAsStateWithLifecycle()
            if (signs.isNotEmpty() && !Prefs.rootAccepted && !searching) Surface(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).fillMaxWidth().press(RoundedCornerShape(20.dp)) { Way.go(Place.Part("privacy")) },
                RoundedCornerShape(20.dp), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GppBad, null)
                    Text(say("Небезопасный режим: на телефоне есть root", "Unsafe mode: this phone has root"), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
            AnimatedVisibility(folders.size > 1 && !searching, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    items(folders.size, key = { folders[it].id }) { i ->
                        val chosen = pager.currentPage == i
                        val round by animateDpAsState(if (chosen) 20.dp else 12.dp, spring(0.6f, 500f), label = "chip")
                        Surface(
                            Modifier.press(RoundedCornerShape(round)) { scope.launch { pager.animateScrollToPage(i) } }, RoundedCornerShape(round),
                            color = if (chosen) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        ) { Text(folders[i].name.ifEmpty { say("Все", "All") }, (if (chosen) Modifier.background(accentBrush()) else Modifier).padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
            AnimatedContent(searching && query.isNotBlank(), Modifier.weight(1f), label = "search") { found ->
                if (found) Found(query.trim()) else HorizontalPager(pager, Modifier.fillMaxSize(), key = { folders.getOrNull(it)?.id ?: it }) { page ->
                    val folder = folders.getOrNull(page) ?: return@HorizontalPager
                    ChatList(folder, lists.getOrPut(folder.id) { LazyListState() }, archive = folder.id == Folder.MAIN)
                }
            }
            if (Style.now.bar && !searching) BottomBar()
        }
        AnimatedVisibility(!searching && !Style.now.bar, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp), enter = androidx.compose.animation.scaleIn() + fadeIn(), exit = androidx.compose.animation.scaleOut() + fadeOut()) {
            Row(Modifier.shadow(10.dp, Round, spotColor = MaterialTheme.colorScheme.primary, ambientColor = MaterialTheme.colorScheme.primary).press(Round) { Way.go(Place.New) }.background(accentBrush()).height(58.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Edit, say("Написать", "Write"), tint = MaterialTheme.colorScheme.onPrimary)
                AnimatedVisibility(top) { Text(say("Написать", "Write"), Modifier.padding(start = 12.dp, end = 4.dp), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Head(searching: Boolean, query: String, type: (String) -> Unit, search: (Boolean) -> Unit) {
    val link by Td.link.collectAsStateWithLifecycle()
    val connection = connectionState()
    // Short breaks are not worth the person's attention.
    var trouble by remember { mutableStateOf(false) }
    LaunchedEffect(link) {
        if (link is TdApi.ConnectionStateReady) trouble = false else { delay(900); trouble = true }
    }
    val title = when {
        connection is TorLink.State.Starting || connection is TorLink.State.Broken -> connectionWords().substringBefore(',')
        !trouble -> "RostGram"
        link is TdApi.ConnectionStateWaitingForNetwork -> say("Нет сети", "No network")
        link is TdApi.ConnectionStateUpdating -> say("Обновляю", "Updating")
        else -> say("Подключаюсь", "Connecting")
    }
    var accounts by remember { mutableStateOf(false) }
    val lines by Td.accounts.collectAsStateWithLifecycle()
    val slot by Td.slot.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(searching) { if (searching) runCatching { focus.requestFocus() } }
    Surface(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).height(56.dp).clip(Round)
            .then(if (searching) Modifier else Modifier.clickable(onClickLabel = say("Поиск", "Search")) { search(true) }),
        Round, colors.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(start = if (searching) 4.dp else 18.dp, end = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching) IconButton({ search(false) }) { Icon(Icons.Rounded.Close, say("Закрыть поиск", "Close search")) }
            else Icon(Icons.Rounded.Search, null, tint = colors.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(start = if (searching) 4.dp else 14.dp)) {
                if (searching) {
                    if (query.isEmpty()) Text(say("Люди, чаты, сообщения", "People, chats, messages"), color = colors.onSurfaceVariant)
                    BasicTextField(query, type, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(colors.onSurface), cursorBrush = SolidColor(colors.primary))
                } else AnimatedContent(title, label = "title") { Text(it, style = MaterialTheme.typography.titleLarge, color = if (it == "RostGram") colors.onSurface else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (!searching) {
                if (connection is TorLink.State.On) Icon(Icons.Rounded.VpnLock, say("Адрес скрыт", "The address is hidden"), Modifier.padding(end = 10.dp).size(20.dp), colors.primary)
                if (Prefs.ghost) Icon(Icons.Rounded.VisibilityOff, say("Режим призрака включён", "Ghost mode is on"), Modifier.padding(end = 10.dp).size(20.dp), colors.primary)
                Store.pulse.collectAsStateWithLifecycle().value
                Box {
                    UserAvatar(Store.users[Store.me], 42.dp, Modifier.press(leaf()) { accounts = true })
                    // Something new in another account.
                    val others = lines.filter { it.slot != slot }.sumOf { it.unread.collectAsStateWithLifecycle().value }
                    if (others > 0) Box(Modifier.align(Alignment.TopEnd).size(13.dp).background(colors.surfaceContainerHigh, Round).padding(2.dp).background(colors.error, Round))
                }
            }
        }
    }
    if (accounts) AccountSheet { accounts = false }
}

private val waved = HashSet<Int>()

@Composable
fun ChatList(folder: Folder, state: LazyListState = rememberLazyListState(), archive: Boolean = false) {
    val rows by remember(folder.id) { Store.list(folder.id) }.collectAsStateWithLifecycle()
    val stored by remember { Store.list(Folder.ARCHIVE) }.collectAsStateWithLifecycle()
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(folder.id) {
        Store.more(folder)
        delay(2500)
        waited = true
    }
    val near by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= state.layoutInfo.totalItemsCount - 12 } ?: false } }
    LaunchedEffect(near, rows.size) { if (near) Store.more(folder) }
    if (rows.isEmpty()) {
        if (waited) Empty(Icons.Rounded.Forum, say("Пока пусто", "Nothing here yet"), say("Нажми «Написать», чтобы начать разговор", "Press “Write” to start talking"))
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(56.dp)) }
        return
    }
    // The wave runs once for each start of the app, not each time the person comes back.
    val seen = remember(folder.id) { folder.id in waved }
    LaunchedEffect(folder.id) { waved += folder.id }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 100.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
        if (archive && stored.isNotEmpty()) item("archive", "archive") {
            Row(Modifier.animateItem().fillMaxWidth().press(RoundedCornerShape(20.dp)) { Way.go(Place.Archive) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Archive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(say("Архив", "Archive"), Modifier.padding(start = 14.dp).weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val unread = stored.count { it.unread > 0 }
                if (unread > 0) Count(unread, true)
            }
        }
        itemsIndexed(rows, { _, it -> it.id }, { _, _ -> "chat" }) { i, row -> ChatLine(row, folder, Modifier.cascade(i, seen).animateItem(placementSpec = spring(0.82f, Spring.StiffnessMediumLow))) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatLine(row: ChatRow, folder: Folder?, modifier: Modifier = Modifier, onClick: () -> Unit = { Way.go(Place.Chat(row.id)) }) {
    val style = Style.now
    var menu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Box(modifier.padding(vertical = if (style.card) 4.dp else 0.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(style.corner.dp))
                .then(if (style.card) Modifier.background(if (row.pinned) colors.surfaceContainerHigh else colors.surfaceContainer) else if (row.pinned) Modifier.background(colors.surfaceContainerLow) else Modifier)
                .combinedClickable(onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = folder != null }, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = style.gap.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Avatar(row.title, row.photo, row.mini, row.color, style.avatar.dp, saved = row.id == Store.me && Store.me != 0L)
                androidx.compose.animation.AnimatedVisibility(row.online, Modifier.align(Alignment.BottomEnd), enter = androidx.compose.animation.scaleIn(spring(0.5f)), exit = androidx.compose.animation.scaleOut()) {
                    Box(Modifier.size(16.dp).border(3.dp, colors.surface, Round).padding(2.dp).background(colors.primary, Round))
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    if (row.secret) Mark(Icons.Rounded.Lock, colors.primary, 16)
                    if (row.sealed) Mark(Icons.Rounded.EnhancedEncryption, colors.tertiary, 16)
                    Text(row.title, Modifier.weight(1f, false), style = MaterialTheme.typography.titleMedium, fontWeight = if (row.unread > 0) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (row.secret) colors.primary else colors.onSurface)
                    if (row.verified) Icon(Icons.Rounded.Verified, say("Подтверждён", "Verified"), Modifier.padding(start = 4.dp).size(16.dp), colors.primary)
                    if (row.muted) Icon(Icons.AutoMirrored.Rounded.VolumeOff, say("Без звука", "Muted"), Modifier.padding(start = 4.dp).size(15.dp), colors.onSurfaceVariant)
                    }
                    if (row.outgoing && !row.draft) Icon(
                        if (row.sending) Icons.Rounded.Schedule else if (row.read) Icons.Rounded.DoneAll else Icons.Rounded.Check, null,
                        Modifier.padding(start = 6.dp).size(16.dp), if (row.read) colors.primary else colors.onSurfaceVariant,
                    )
                    Text(Words.short(row.time), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, color = if (row.unread > 0 && !row.muted) colors.primary else colors.onSurfaceVariant)
                }
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    val line = if (row.typing.isNotEmpty()) buildAnnotatedString { withStyle(SpanStyle(colors.primary, fontWeight = FontWeight.Medium)) { append(row.typing) } }
                    else buildAnnotatedString {
                        if (row.draft) withStyle(SpanStyle(colors.error)) { append(say("Черновик: ", "Draft: ")) }
                        else if (row.author.isNotEmpty()) withStyle(SpanStyle(colors.onSurface)) { append(row.author); append(": ") }
                        append(row.preview)
                    }
                    Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = style.lines, overflow = TextOverflow.Ellipsis)
                    if (row.mentions > 0) {
                        Spacer(Modifier.width(6.dp))
                        Surface(shape = Round, color = colors.tertiary, contentColor = colors.onTertiary) { Text("@", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
                    }
                    if (row.unread > 0) Count(row.unread, row.muted, Modifier.padding(start = 6.dp))
                    else if (row.marked) Box(Modifier.padding(start = 6.dp).size(14.dp).background(if (row.muted) colors.surfaceContainerHighest else colors.primary, Round))
                    else if (row.pinned) Icon(Icons.Rounded.PushPin, say("Закреплён", "Pinned"), Modifier.padding(start = 6.dp).size(16.dp), colors.onSurfaceVariant)
                }
            }
        }
        if (folder != null) DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp)) {
            fun act(block: suspend () -> Unit) {
                menu = false
                Td.act { block() }
            }
            Item(if (row.pinned) say("Открепить", "Unpin") else say("Закрепить", "Pin"), Icons.Rounded.PushPin) { act { Td.ask(TdApi.ToggleChatIsPinned(folder.list, row.id, !row.pinned)) } }
            val waiting = (Store.chats[row.id]?.unreadCount ?: 0) > 0
            Item(if (waiting || row.marked) say("Прочитано", "Mark as read") else say("Не прочитано", "Mark as unread"), Icons.Rounded.DoneAll) {
                act {
                    if (waiting) Store.chats[row.id]?.lastMessage?.let { Td.ask(TdApi.ViewMessages(row.id, longArrayOf(it.id), TdApi.MessageSourceChatList(), true)) }
                    Td.ask(TdApi.ToggleChatIsMarkedAsUnread(row.id, !waiting && !row.marked))
                }
            }
            Item(if (row.muted) say("Включить звук", "Unmute") else say("Выключить звук", "Mute"), Icons.AutoMirrored.Rounded.VolumeOff) { act { mute(row.id, !row.muted) } }
            Item(if (folder.id == Folder.ARCHIVE) say("Вернуть из архива", "Unarchive") else say("В архив", "Archive"), Icons.Rounded.Archive) {
                act { Td.ask(TdApi.AddChatToList(row.id, if (folder.id == Folder.ARCHIVE) TdApi.ChatListMain() else TdApi.ChatListArchive())) }
            }
        }
    }
}

suspend fun mute(chat: Long, on: Boolean) {
    val settings = Store.chats[chat]?.notificationSettings ?: return
    Td.ask(TdApi.SetChatNotificationSettings(chat, TdApi.ChatNotificationSettings(
        !on, if (on) Int.MAX_VALUE else 0, settings.useDefaultSound, settings.soundId, settings.useDefaultShowPreview, settings.showPreview,
        settings.useDefaultMuteStories, settings.muteStories, settings.useDefaultStorySound, settings.storySoundId, settings.useDefaultShowStoryPoster, settings.showStoryPoster,
        settings.useDefaultDisablePinnedMessageNotifications, settings.disablePinnedMessageNotifications, settings.useDefaultDisableMentionNotifications, settings.disableMentionNotifications,
    )))
}

@Composable
fun Item(text: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem({ Text(text, color = color, style = MaterialTheme.typography.bodyLarge) }, onClick, leadingIcon = { Icon(icon, null, tint = color) }, contentPadding = PaddingValues(horizontal = 18.dp))
}

@Composable
private fun Mark(icon: ImageVector, color: Color, size: Int) = Icon(icon, null, Modifier.padding(end = 4.dp).size(size.dp), color)

@Composable
fun Archive() = Column(Modifier.fillMaxSize()) {
    TopLine(say("Архив", "Archive"), Way::back)
    ChatList(Folder(Folder.ARCHIVE, ""))
}

/** People, chats and messages together. */
@Composable
private fun Found(query: String) {
    var chats by remember { mutableStateOf<List<ChatRow>>(emptyList()) }
    var world by remember { mutableStateOf<List<ChatRow>>(emptyList()) }
    var messages by remember { mutableStateOf<List<TdApi.Message>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(query) {
        busy = true
        fun rows(found: TdApi.Chats?) = found?.chatIds?.toList().orEmpty().mapNotNull { Store.chats[it]?.let { chat -> Store.row(chat) } }
        chats = rows(Td.call { TdApi.SearchChats(query, null, 20) })
        // Not every letter goes to the server.
        delay(350)
        if (query.length >= 3) world = rows(Td.call { TdApi.SearchPublicChats(query.removePrefix("@"), null) }).filter { new -> chats.none { it.id == new.id } }
        messages = Td.call { TdApi.SearchMessages(null, query, "", 40, null, null, 0, 0) }?.messages?.toList().orEmpty().filter { !Locks.has(it.chatId) }
        busy = false
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
        items(chats, { it.id }) { ChatLine(it, null, Modifier.animateItem()) }
        if (world.isNotEmpty()) item { Heading(say("В Telegram", "On Telegram")) }
        items(world, { "w${it.id}" }) { ChatLine(it, null, Modifier.animateItem()) }
        if (messages.isNotEmpty()) item { Heading(say("Сообщения", "Messages")) }
        items(messages, { "m${it.chatId}/${it.id}" }) { message ->
            val chat = Store.chats[message.chatId] ?: return@items
            ChatLine(Store.row(chat).copy(preview = Words.preview(message), time = message.date, unread = 0, mentions = 0, draft = false, typing = "", outgoing = false, pinned = false, marked = false, author = ""), null, Modifier.animateItem()) {
                Way.go(Place.Chat(message.chatId, message.id))
            }
        }
        if (busy) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(44.dp)) } }
        else if (chats.isEmpty() && world.isEmpty() && messages.isEmpty()) item { Text(say("Ничего не нашлось", "Nothing was found"), Modifier.fillMaxWidth().padding(32.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun Heading(text: String) = Text(text, Modifier.padding(start = 14.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
