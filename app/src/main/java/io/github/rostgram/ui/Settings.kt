package io.github.rostgram.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.BuildConfig
import io.github.rostgram.MainActivity
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import io.github.rostgram.phone.KeepService
import org.drinkless.tdlib.TdApi

@Composable
fun SettingsScreen() {
    Store.pulse.collectAsStateWithLifecycle().value
    val me = Store.users[Store.me]
    val tor by TorLink.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopLine(say("Настройки", "Settings"), Way::back)
        Surface(Modifier.padding(16.dp).fillMaxWidth().press(leaf(28, 8)) { Way.go(Place.Part("profile")) }, leaf(28, 8), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(me, 72.dp)
                Column(Modifier.padding(start = 18.dp)) {
                    Text(Store.name(me).ifEmpty { "RostGram" }, style = MaterialTheme.typography.headlineSmall)
                    Text(me?.usernames?.activeUsernames?.firstOrNull()?.let { "@$it" } ?: say("Имя, о себе, ссылка", "Name, about, link"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Group {
            Line(say("Приватность", "Privacy"), if (Prefs.ghost) say("Режим призрака включён", "Ghost mode is on") else say("Призрак, замок, что видят другие", "Ghost, lock, what others see"), Icons.Rounded.Security, onClick = { Way.go(Place.Part("privacy")) }, arrow = true)
            Line("Tor", when (val now = tor) {
                TorLink.State.On -> say("Включён, адрес скрыт", "On, the address is hidden")
                is TorLink.State.Starting -> say("Подключаюсь, ${now.percent}%", "Connecting, ${now.percent}%")
                is TorLink.State.Broken -> say("Не работает, сеть закрыта", "Not working, the network is closed")
                TorLink.State.Off -> say("Скрыть адрес от Telegram", "Hide the address from Telegram")
            }, Icons.Rounded.VpnLock, onClick = { Way.go(Place.Part("tor")) }, arrow = true)
            Line(say("Устройства", "Devices"), say("Где открыт твой аккаунт", "Where your account is open"), Icons.Rounded.Devices, onClick = { Way.go(Place.Part("devices")) }, arrow = true)
        }
        Group {
            Line(say("Оформление", "Look"), say("Темы, текст, плавность", "Themes, text, motion"), Icons.Rounded.Palette, onClick = { Way.go(Place.Part("look")) }, arrow = true)
            Line(say("Работа и память", "Work and storage"), say("Уведомления, загрузка, кэш", "Notifications, downloads, cache"), Icons.Rounded.Storage, onClick = { Way.go(Place.Part("work")) }, arrow = true)
            Line(say("О приложении", "About"), "RostGram ${BuildConfig.VERSION_NAME}", Icons.Rounded.Info, onClick = { Way.go(Place.Part("about")) }, arrow = true)
        }
        Spacer(Modifier.navigationBarsPadding().height(20.dp))
    }
}

@Composable
fun SettingsPart(name: String) {
    val title = when (name) {
        "privacy" -> say("Приватность", "Privacy")
        "tor" -> "Tor"
        "devices" -> say("Устройства", "Devices")
        "look" -> say("Оформление", "Look")
        "work" -> say("Работа и память", "Work and storage")
        "profile" -> say("Профиль", "Profile")
        else -> say("О приложении", "About")
    }
    Column(Modifier.fillMaxSize()) {
        TopLine(title, Way::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (name) {
                "privacy" -> Privacy()
                "tor" -> Tor()
                "devices" -> Devices()
                "look" -> LookPart()
                "work" -> Work()
                "profile" -> Profile()
                else -> About()
            }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(start = 30.dp, end = 30.dp, bottom = 18.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Privacy() {
    Group(say("Призрак", "Ghost")) {
        Toggle(say("Режим призрака", "Ghost mode"), say("Прочитанное не отмечается. Отметить можно вручную: долгое нажатие на сообщение", "Messages are not marked as read. You can do it yourself: press and hold a message"), Icons.Rounded.VisibilityOff, Prefs.ghost) { Prefs.ghost = it }
        Toggle(say("Не показывать «печатает»", "Hide “typing”"), icon = Icons.Rounded.Keyboard, on = Prefs.ghost && Prefs.ghostTyping, enabled = Prefs.ghost) { Prefs.ghostTyping = it }
    }
    Note(say("«В сети» RostGram сам не включает, но после твоего сообщения Telegram может показать его ненадолго", "RostGram never says that you are online, but Telegram may show it for a while after you send something"))
    Group(say("Телефон", "Phone")) {
        Toggle(say("Замок", "Lock"), say("Палец, лицо или код телефона", "Finger, face or the code of the phone"), Icons.Rounded.Fingerprint, Prefs.lock) { Prefs.lock = it }
        Toggle(say("Запретить снимки экрана", "No screenshots"), say("И спрятать чаты в списке приложений", "And hide the chats in the list of apps"), Icons.Rounded.HideImage, Prefs.secureScreen || Prefs.lock, enabled = !Prefs.lock) { Prefs.secureScreen = it }
        Toggle(say("Скрывать текст уведомлений", "Hide the text of notifications"), icon = Icons.Rounded.NotificationsOff, on = Prefs.hideNotifications || Prefs.lock, enabled = !Prefs.lock) { Prefs.hideNotifications = it }
    }
    Group(say("Ссылки", "Links")) {
        Toggle(say("Чистить ссылки", "Clean links"), say("Убирать метки слежки, когда отправляешь и открываешь", "Take out tracking marks when you send and open them"), Icons.Rounded.CleaningServices, Prefs.cleanLinks) { Prefs.cleanLinks = it }
        Toggle(say("Предпросмотр ссылок", "Link previews"), say("Для него ссылка уходит на сервер Telegram", "The link goes to the server of Telegram for this"), Icons.Rounded.Web, Prefs.previews) { Prefs.previews = it }
    }
    Group(say("Звонки", "Calls")) {
        Toggle(say("Соединять напрямую", "Connect directly"), say("Звук лучше, но собеседник может узнать твой адрес. Выключено: через серверы Telegram", "Better sound, but the other side can learn your address. Off: through the servers of Telegram"), Icons.Rounded.Call, Prefs.callsDirect) { Prefs.callsDirect = it }
    }
    Rules()
    Note(say("RostGram не читает SIM-карту, номер, контакты, список приложений и не спрашивает, где ты", "RostGram does not read the SIM card, the number, the contacts or the list of apps, and does not ask where you are"))
}

/** What other people see: these settings live on the server and work for all devices. */
@Composable
private fun Rules() {
    val kinds = remember {
        listOf(
            say("Номер телефона", "Phone number") to TdApi.UserPrivacySettingShowPhoneNumber(),
            say("Когда я в сети", "When I am online") to TdApi.UserPrivacySettingShowStatus(),
            say("Моё фото", "My photo") to TdApi.UserPrivacySettingShowProfilePhoto(),
            say("Ссылка при пересылке", "Link in forwarded messages") to TdApi.UserPrivacySettingShowLinkInForwardedMessages(),
            say("Кто может звонить", "Who can call me") to TdApi.UserPrivacySettingAllowCalls(),
            say("Кто может добавлять в группы", "Who can add me to groups") to TdApi.UserPrivacySettingAllowChatInvites(),
        )
    }
    var version by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Pair<String, TdApi.UserPrivacySetting>?>(null) }
    Group(say("Что видят другие", "What others see")) {
        for (kind in kinds) {
            val now by produceState("", kind, version) {
                val rules = Td.call { TdApi.GetUserPrivacySettingRules(kind.second) }?.rules.orEmpty()
                value = when {
                    rules.any { it is TdApi.UserPrivacySettingRuleAllowAll } -> say("Все", "Everybody")
                    rules.any { it is TdApi.UserPrivacySettingRuleAllowContacts } -> say("Контакты", "Contacts")
                    rules.isEmpty() -> ""
                    else -> say("Никто", "Nobody")
                }
            }
            Line(kind.first, now, Icons.Rounded.Visibility, onClick = { open = kind }, arrow = true)
        }
    }
    open?.let { kind ->
        fun set(rule: TdApi.UserPrivacySettingRule) {
            open = null
            Td.act { Td.ask(TdApi.SetUserPrivacySettingRules(kind.second, TdApi.UserPrivacySettingRules(arrayOf(rule)))); version++ }
        }
        Sheet({ open = null }) {
            Text(kind.first, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Group {
                Line(say("Все", "Everybody"), onClick = { set(TdApi.UserPrivacySettingRuleAllowAll()) })
                Line(say("Контакты", "Contacts"), onClick = { set(TdApi.UserPrivacySettingRuleAllowContacts()) })
                Line(say("Никто", "Nobody"), onClick = { set(TdApi.UserPrivacySettingRuleRestrictAll()) })
            }
            Note(say("Исключения, заданные в другом приложении, будут стёрты", "Exceptions made in another app will be erased"))
        }
    }
}

@Composable
private fun Tor() {
    val state by TorLink.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(150.dp).press(leaf(50, 14)) { TorLink.set(!Prefs.tor) }.background(if (state is TorLink.State.On) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            (state as? TorLink.State.Starting)?.let { CircularWavyProgressIndicator({ it.percent / 100f }, Modifier.size(118.dp)) }
            Icon(Icons.Rounded.VpnLock, if (Prefs.tor) say("Выключить Tor", "Turn Tor off") else say("Включить Tor", "Turn Tor on"), Modifier.size(56.dp), if (state is TorLink.State.On) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(when (val now = state) {
            TorLink.State.Off -> say("Выключен", "Off")
            is TorLink.State.Starting -> say("Подключаюсь, ${now.percent}%", "Connecting, ${now.percent}%")
            TorLink.State.On -> say("Включён", "On")
            is TorLink.State.Broken -> say("Не работает", "Not working")
        }, Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall)
        (state as? TorLink.State.Broken)?.why?.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(horizontal = 30.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
        if (Prefs.tor && state !is TorLink.State.On) TextButton({ TorLink.restart() }) { Text(say("Попробовать ещё раз", "Try again")) }
    }
    Group {
        Toggle(say("Сообщения и файлы через Tor", "Messages and files through Tor"), say("Пока Tor не подключился, ничего не уходит в сеть", "Nothing goes out until Tor is connected"), Icons.Rounded.VpnLock, Prefs.tor) { TorLink.set(it) }
        Toggle(say("Разрешить звонки мимо Tor", "Allow calls past Tor"), say("Tor не передаёт звук звонков. С этой настройкой звонок раскроет твой адрес серверам Telegram", "Tor cannot carry the sound of calls. With this setting a call shows your address to the servers of Telegram"), Icons.Rounded.Call, Prefs.callsPastTor, Prefs.tor) { Prefs.callsPastTor = it }
    }
    Note(say("Tor прячет адрес, но не номер: Telegram всё равно знает, чей это аккаунт. Там, где Tor заблокирован, он может не подключиться: мостов в этой версии ещё нет", "Tor hides the address, not the number: Telegram still knows whose account this is. Where Tor is blocked it may not connect: this version has no bridges yet"))
}

@Composable
private fun Devices() {
    var version by remember { mutableIntStateOf(0) }
    val all by produceState<List<TdApi.Session>?>(null, version) { value = Td.call { TdApi.GetActiveSessions() }?.sessions?.toList().orEmpty() }
    if (all == null) Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(56.dp)) }
    var asking by remember { mutableStateOf<TdApi.Session?>(null) }
    var everything by remember { mutableStateOf(false) }
    @Composable
    fun one(session: TdApi.Session) = Line(
        "${session.applicationName} ${session.applicationVersion}".trim(),
        listOf(session.deviceModel, session.location, session.ipAddress, if (session.isCurrent) say("сейчас", "now") else Words.date(session.lastActiveDate)).filter { it.isNotBlank() }.joinToString("\n"),
        if (session.platform.contains("ndroid") || session.platform.contains("iOS")) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, onClick = if (session.isCurrent) null else ({ asking = session }),
    )
    val (own, others) = all.orEmpty().partition { it.isCurrent }
    if (own.isNotEmpty()) Group(say("Это устройство", "This device")) { own.forEach { one(it) } }
    if (others.isNotEmpty()) {
        Group(say("Другие", "Others")) { others.forEach { one(it) } }
        Button({ everything = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(56.dp)) { Text(say("Завершить все другие", "End all the others")) }
    }
    if (asking != null || everything) AlertDialog({ asking = null; everything = false }, {
        Button({
            val session = asking
            asking = null
            everything = false
            Td.act { if (session != null) Td.ask(TdApi.TerminateSession(session.id)) else Td.ask(TdApi.TerminateAllOtherSessions()); version++ }
        }) { Text(say("Завершить", "End")) }
    }, dismissButton = { TextButton({ asking = null; everything = false }) { Text(say("Отмена", "Cancel")) } }, title = { Text(asking?.applicationName ?: say("Все другие устройства", "All other devices")) }, text = { Text(say("Там придётся войти заново", "One will have to sign in there again")) })
}

@Composable
private fun LookPart() {
    val context = LocalContext.current
    Sample()
    Group(say("Тема", "Theme")) {
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), MaterialTheme.colorScheme.surfaceContainer) {
            LazyRow(Modifier.padding(vertical = 16.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Swatch(say("С телефона", "Phone"), Brush.sweepGradient(listOf(Color(0xFF1E9E62), Color(0xFF3A7BE0), Color(0xFFC83E78), Color(0xFFC98A12), Color(0xFF1E9E62))), Prefs.palette == "phone") { Prefs.palette = "phone" } }
                items(Looks.all) { one -> Swatch(say(one.ru, one.en), Brush.linearGradient(listOf(Palette.mix(one.seed, Color.White, 0.25f), one.seed)), Prefs.palette == one.id) { Prefs.palette = one.id } }
            }
        }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { take(context, it) } }
        Line(say("Тема из файла", "Theme from a file"), if (Prefs.palette == "file") Prefs.imported.substringBefore('\n') else say("Темы обычного Telegram: .attheme и .tdesktop-theme. Цвета подстроятся сами", "Themes of other Telegram apps: .attheme and .tdesktop-theme. The colours adjust themselves"), Icons.Rounded.FileOpen, onClick = { pick.launch(arrayOf("*/*")) }, arrow = true)
        Choice(say("Яркость", "Brightness"), listOf(say("Система", "System"), say("Светлая", "Light"), say("Тёмная", "Dark")), Prefs.mode) { Prefs.mode = it }
        Toggle(say("Чёрный фон", "Black background"), say("Для экранов AMOLED, в тёмной теме", "For AMOLED screens, in the dark theme"), Icons.Rounded.DarkMode, Prefs.black) { Prefs.black = it }
    }
    Group(say("Текст", "Text")) {
        Knob(say("Размер", "Size"), Prefs.textSize, 12..26, 16, "${Prefs.textSize}") { Prefs.textSize = it }
        Knob(say("Между строк", "Between lines"), Prefs.lineGap, -3..8, 0, if (Prefs.lineGap == 0) say("обычно", "normal") else "%+d".format(Prefs.lineGap)) { Prefs.lineGap = it }
        Knob(say("Между букв", "Between letters"), Prefs.letterGap, -3..10, 0, if (Prefs.letterGap == 0) say("обычно", "normal") else "%+d".format(Prefs.letterGap)) { Prefs.letterGap = it }
        Knob(say("Углы сообщений", "Corners of messages"), Prefs.corner, 4..28, 22, "${Prefs.corner}") { Prefs.corner = it }
    }
    Group(say("Плавность", "Motion")) {
        val rates = remember {
            val display = context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
            display?.supportedModes?.filter { it.physicalWidth == display.mode.physicalWidth }?.map { Math.round(it.refreshRate) }?.distinct()?.sorted().orEmpty()
        }
        val options = listOf(0) + rates.filter { it >= 60 }
        Choice(say("Частота экрана, Гц", "Refresh rate, Hz"), options.map { if (it == 0) say("Авто", "Auto") else "$it" }, options.indexOf(Prefs.hertz).coerceAtLeast(0)) { Prefs.hertz = options[it] }
        Toggle(say("Меньше движения", "Less motion"), say("Спокойные переходы, стикеры и GIF стоят на месте", "Calm transitions, stickers and GIFs stand still"), Icons.Rounded.Animation, Prefs.calm) { Prefs.calm = it }
    }
}

private fun take(context: android.content.Context, uri: Uri) = Td.act {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
    val title = Themes.take(context, uri, name)
    Td.troubles.tryEmit(if (title == null) say("Это не похоже на тему Telegram", "This does not look like a Telegram theme") else say("Тема «$title» на месте", "The theme “$title” is on"))
}

/** A piece of a chat that shows every change at once. */
@Composable
private fun Sample() {
    val colors = chatColors
    val corner = Prefs.corner.dp
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(colors.top, colors.bottom))).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        fun text(value: String) = TdApi.FormattedText(value, emptyArray())
        Box(Modifier.widthIn(max = 270.dp).clip(RoundedCornerShape(corner, corner, corner, 4.dp)).background(colors.theirs).padding(horizontal = 13.dp, vertical = 9.dp)) { Rich(text(say("Привет! Посмотри, как теперь выглядит чат", "Hi! Look what the chat is like now")), colors.onTheirs, colors.theirsAccent) }
        Box(Modifier.align(Alignment.End).widthIn(max = 270.dp).clip(RoundedCornerShape(corner, corner, 4.dp, corner)).background(colors.mine).padding(horizontal = 13.dp, vertical = 9.dp)) { Rich(text(say("Красиво. И читать удобно", "Beautiful. And easy to read")), colors.onMine, colors.mineAccent) }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Swatch(name: String, brush: Brush, chosen: Boolean, onClick: () -> Unit) {
    val size by animateDpAsState(if (chosen) 64.dp else 56.dp, spring(0.5f, 400f), label = "swatch")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).press(leaf(50, 18), onClick = onClick).background(brush).then(if (chosen) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, leaf(50, 18)) else Modifier), contentAlignment = Alignment.Center) { if (chosen) Icon(Icons.Rounded.Check, say("Выбрана", "Chosen"), tint = Color.White) }
        }
        Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Choice(title: String, names: List<String>, chosen: Int, choose: (Int) -> Unit) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            names.forEachIndexed { i, name ->
                val on = i == chosen
                val round by animateDpAsState(if (on) 22.dp else 10.dp, spring(0.6f, 500f), label = "choice")
                Surface(Modifier.weight(1f).press(RoundedCornerShape(round)) { choose(i) }, RoundedCornerShape(round), if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) {
                    Text(name, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Knob(title: String, value: Int, range: IntRange, normal: Int, shown: String, change: (Int) -> Unit) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
        Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(shown, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (value != normal) IconButton({ change(normal) }) { Icon(Icons.Rounded.Restore, say("Как было", "Reset")) }
        }
        Slider(value.toFloat(), { change(Math.round(it)) }, valueRange = range.first.toFloat()..range.last.toFloat(), steps = range.last - range.first - 1)
    }
}

@Composable
private fun Work() {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val used by produceState<TdApi.StorageStatisticsFast?>(null, version) { value = Td.call { TdApi.GetStorageStatisticsFast() } }
    Group(say("Уведомления", "Notifications")) {
        Toggle(say("Оставаться на связи", "Stay connected"), say("Иначе сообщения и звонки придут, только когда приложение открыто. Google не участвует", "Otherwise messages and calls come only while the app is open. Google is not involved"), Icons.Rounded.Bolt, Prefs.keepOnline) { Prefs.keepOnline = it; KeepService.follow(context) }
        val power = context.getSystemService(android.os.PowerManager::class.java)
        if (Prefs.keepOnline && !power.isIgnoringBatteryOptimizations(context.packageName)) Line(say("Не усыплять", "Do not put to sleep"), say("Разреши RostGram работать без ограничений батареи, иначе телефон может прервать связь", "Let RostGram work without battery limits, or the phone may cut the connection"), Icons.Rounded.BatteryAlert, onClick = { runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }, arrow = true)
    }
    Group(say("Загрузка", "Downloads")) { Toggle(say("Фото и GIF сами", "Photos and GIFs by themselves"), icon = Icons.Rounded.Photo, on = Prefs.autoPhotos) { Prefs.autoPhotos = it } }
    Group(say("Память", "Storage")) {
        Line(say("Файлы: ${Words.size(used?.filesSize ?: 0)}", "Files: ${Words.size(used?.filesSize ?: 0)}"), say("Сообщения: ${Words.size(used?.databaseSize ?: 0)}, зашифрованы", "Messages: ${Words.size(used?.databaseSize ?: 0)}, encrypted"), Icons.Rounded.Storage)
        Line(say("Очистить файлы", "Clear the files"), say("Переписка останется, фото и видео скачаются снова, когда понадобятся", "The messages stay, photos and videos will be downloaded again when needed"), Icons.Rounded.CleaningServices, onClick = {
            Td.act { Td.ask(TdApi.OptimizeStorage(0, 0, 0, 0, null, null, null, false, 0)); version++ }
        })
    }
}

@Composable
private fun Profile() {
    Store.pulse.collectAsStateWithLifecycle().value
    val me = Store.users[Store.me]
    var first by remember(me?.id) { mutableStateOf(me?.firstName.orEmpty()) }
    var last by remember(me?.id) { mutableStateOf(me?.lastName.orEmpty()) }
    var name by remember(me?.id) { mutableStateOf(me?.usernames?.editableUsername.orEmpty()) }
    var bio by remember { mutableStateOf("") }
    var before by remember { mutableStateOf("") }
    LaunchedEffect(me?.id) { me?.id?.let { id -> before = Td.call { TdApi.GetUserFullInfo(id) }?.bio?.text.orEmpty(); bio = before } }
    var leaving by remember { mutableStateOf(false) }
    var device by remember { mutableStateOf(Prefs.deviceName) }
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        UserAvatar(me, 116.dp)
        Text(me?.phoneNumber?.takeIf { it.isNotEmpty() }?.let { "+$it" }.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        @Composable
        fun field(value: String, label: String, change: (String) -> Unit) = OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, shape = RoundedCornerShape(20.dp), maxLines = 3)
        field(first, say("Имя", "First name")) { first = it }
        field(last, say("Фамилия", "Last name")) { last = it }
        field(name, "@${say("имя", "username")}") { name = it.removePrefix("@") }
        field(bio, say("О себе", "About")) { bio = it.take(70) }
        field(device, say("Как называть этот телефон в списке устройств", "The name of this phone in the list of devices")) { device = it.take(40) }
        Button({
            Td.act {
                if (first != me?.firstName || last != me.lastName) Td.ask(TdApi.SetName(first.trim(), last.trim()))
                if (name != me?.usernames?.editableUsername.orEmpty()) Td.ask(TdApi.SetUsername(name.trim()))
                if (bio != before) { Td.ask(TdApi.SetBio(bio.trim())); before = bio }
                val renamed = device.trim() != Prefs.deviceName
                Prefs.deviceName = device.trim().ifEmpty { "Android" }
                Td.troubles.tryEmit(if (renamed) say("Сохранено. Имя телефона сменится после перезапуска", "Saved. The name of the phone changes after a restart") else say("Сохранено", "Saved"))
            }
        }, Modifier.fillMaxWidth().height(56.dp), enabled = first.isNotBlank()) { Text(say("Сохранить", "Save")) }
        TextButton({ leaving = true }) { Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = MaterialTheme.colorScheme.error); Text(say("Выйти из аккаунта", "Sign out"), Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.error) }
    }
    if (leaving) AlertDialog({ leaving = false }, { Button({ leaving = false; Way.home(); Td.act { Td.ask(TdApi.LogOut()) } }) { Text(say("Выйти", "Sign out")) } }, dismissButton = { TextButton({ leaving = false }) { Text(say("Отмена", "Cancel")) } }, title = { Text(say("Выйти из аккаунта?", "Sign out?")) }, text = { Text(say("Секретные чаты сотрутся с этого телефона навсегда. Обычные останутся в Telegram", "Secret chats will be erased from this phone forever. The usual ones stay in Telegram")) })
}

@Composable
private fun About() {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(130.dp).clip(leaf(50, 12)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Sprout(Modifier.size(78.dp), MaterialTheme.colorScheme.onPrimaryContainer) }
        Text("RostGram ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall)
        Text(say("Неофициальное приложение, с Telegram не связано", "An unofficial app, not connected with Telegram"), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
    Group {
        Line(say("Проверить обновления", "Check for updates"), icon = Icons.Rounded.SystemUpdate, onClick = { context.startActivity(Intent("io.github.rostgram.CHECK_UPDATES").setClass(context, MainActivity::class.java)) })
        Line(say("Исходный код", "Source code"), "github.com/Vladislav290/rostgram", Icons.Rounded.Code, onClick = { Links.open("https://github.com/Vladislav290/rostgram") })
    }
    Group(say("Сделано из", "Made of")) {
        @Composable
        fun part(name: String, what: String, icon: ImageVector = Icons.Rounded.Link) = Line(name, what, icon)
        part("TDLib", say("Связь с Telegram и секретные чаты, Boost 1.0", "Connection with Telegram and secret chats, Boost 1.0"))
        part("ntgcalls", say("Звук звонков, LGPL 3.0", "Sound of calls, LGPL 3.0"))
        part("Tor", say("Сборка Guardian Project, BSD", "Built by the Guardian Project, BSD"))
        part("RustCrypto", say("AES-256-GCM и scrypt для чатов с фразой, MIT", "AES-256-GCM and scrypt for chats with a phrase, MIT"))
        part("Onest", say("Шрифт, OFL 1.1", "Font, OFL 1.1"), Icons.Rounded.Person)
    }
    Note(say("Код RostGram открыт под GPL 3.0. Чатов с фразой на этом телефоне: ${Phrases.version.let { Store.chats.keys.count { id -> Phrases.entry(id) != null } }}", "The code of RostGram is open under GPL 3.0. Chats with a phrase on this phone: ${Phrases.version.let { Store.chats.keys.count { id -> Phrases.entry(id) != null } }}"))
}
