package io.github.rostgram.ui

import androidx.compose.material.icons.rounded.Speed
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.core.Core
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.Tunnel
import io.github.rostgram.core.say
import org.drinkless.tdlib.TdApi

/** The state of whatever carries the messages now, for the bar above the chats and for the settings. */
@Composable
fun connectionState(): TorLink.State {
    val tor by TorLink.state.collectAsStateWithLifecycle()
    val tunnel by Tunnel.state.collectAsStateWithLifecycle()
    return if (Prefs.tor) tor else if (Prefs.tunnel) tunnel else TorLink.State.Off
}

@Composable
fun connectionWords(): String {
    val name = if (Prefs.tor) "Tor" else say("Сервер", "Server")
    return when (val now = connectionState()) {
        TorLink.State.On -> say("$name подключён", "$name is connected")
        is TorLink.State.Starting -> say("$name подключается, ${now.percent}%", "$name is connecting, ${now.percent}%")
        is TorLink.State.Broken -> say("$name не работает, сеть закрыта", "$name does not work, the network is closed")
        TorLink.State.Off -> say("Напрямую. Tor, свои серверы, обход блокировок", "Straight. Tor, own servers, getting past blocks")
    }
}

/** Straight, through Tor, or through a server: one of the three. */
@Composable
fun Connection() {
    val mode = if (Prefs.tor) 1 else if (Prefs.tunnel) 2 else 0
    var shown by remember { mutableStateOf(mode) }
    fun pick(to: Int) {
        shown = to
        when (to) {
            0 -> if (Prefs.tor) TorLink.set(false) else if (Prefs.tunnel) Tunnel.set(false)
            1 -> if (!Prefs.tor) TorLink.set(true)
            // Without a server there is nothing to switch on yet.
            else -> if (!Prefs.tunnel && Tunnel.kept.value.isNotEmpty()) Tunnel.set(true)
        }
    }
    Status(if (shown == 2 && mode == 2 || shown == mode) connectionState() else TorLink.State.Off, shown) { if (mode == 1) TorLink.again() else Tunnel.set(true) }
    Group { Choice(say("Как выходить в сеть", "The way out"), listOf(say("Прямо", "Direct"), "Tor", say("Сервер", "Server")), shown) { pick(it) } }
    when (shown) {
        0 -> Note(say("Telegram видит твой IP-адрес. Если он заблокирован, выбери Tor или сервер", "Telegram sees your IP address. If it is blocked, choose Tor or a server"))
        1 -> TorPart()
        else -> ServerPart()
    }
    if (shown != 0) Group {
        Toggle(say("Разрешить звонки мимо", "Allow calls past it"), say("Звук звонков идёт прямо к серверам Telegram, и они увидят твой адрес", "The sound of calls goes straight to the servers of Telegram, and they see your address"), Icons.Rounded.Call, Prefs.callsPastTor) { Prefs.callsPastTor = it }
    }
}

@Composable
private fun Status(state: TorLink.State, shown: Int, again: () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(132.dp).background(if (state is TorLink.State.On) colors.primary else colors.surfaceContainerHigh, Round), contentAlignment = Alignment.Center) {
        (state as? TorLink.State.Starting)?.let { CircularWavyProgressIndicator({ it.percent / 100f }, Modifier.size(104.dp)) }
        Icon(if (shown == 2) Icons.Rounded.Dns else Icons.Rounded.VpnLock, null, Modifier.size(50.dp), if (state is TorLink.State.On) colors.onPrimary else colors.onSurfaceVariant)
    }
    Text(when (state) {
        TorLink.State.Off -> say("Выключен", "Off")
        is TorLink.State.Starting -> say("Подключаюсь, ${state.percent}%", "Connecting, ${state.percent}%")
        TorLink.State.On -> say("Включён", "On")
        is TorLink.State.Broken -> say("Не работает", "Not working")
    }, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall)
    (state as? TorLink.State.Broken)?.why?.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(horizontal = 30.dp), color = colors.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
    if (state is TorLink.State.Broken || state is TorLink.State.Starting) TextButton(again) { Text(say("Попробовать ещё раз", "Try again")) }
}

@Composable
private fun TorPart() {
    val way by TorLink.way.collectAsStateWithLifecycle()
    fun pick(value: Int) { Prefs.torWay = value; if (Prefs.tor) TorLink.again() }
    Group { Choice(say("Обход блокировок", "Getting past blocks"), listOf(say("Сам", "Auto"), say("Прямо", "Direct"), "Snowflake", "obfs4", say("Свои", "Own")), Prefs.torWay) { pick(it) } }
    if (Prefs.tor && Prefs.torWay == 0) Note(say("Сейчас: ${way.name}", "Now: ${way.name}"))
    if (Prefs.torWay == TorLink.Way.Own.ordinal) {
        var text by remember { mutableStateOf(Prefs.torBridges) }
        val count = TorLink.bridges(text).size
        Group {
            Line(say("Получить мосты у бота Tor", "Get bridges from the Tor bot"), say("Откроется @GetBridgesBot. Скопируй его ответ и вставь ниже", "Opens @GetBridgesBot. Copy its answer and paste it below"), Icons.Rounded.VpnLock, onClick = { Td.act { Way.asked = Td.ask(TdApi.SearchPublicChat("GetBridgesBot")).id } }, arrow = true)
        }
        OutlinedTextField(text, { text = it; Prefs.torBridges = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), label = { Text(say("Мосты obfs4, webtunnel, snowflake", "Bridges: obfs4, webtunnel, snowflake")) }, shape = RoundedCornerShape(20.dp), maxLines = 8)
        TextButton({ pick(TorLink.Way.Own.ordinal) }, Modifier.padding(horizontal = 16.dp), enabled = count > 0) { Text(say("Применить мосты: $count", "Apply bridges: $count")) }
    }
    Note(say("«Сам» пробует прямое соединение, потом Snowflake и obfs4. Если Telegram у тебя заблокирован, сначала подключись через Snowflake, а потом спроси мосты у бота.", "Auto tries a direct connection, then Snowflake and obfs4. If Telegram is blocked for you, connect through Snowflake first, then ask the bot for bridges."))
    Note(say("Tor прячет адрес, но не номер: Telegram всё равно знает, чей это аккаунт", "Tor hides the address, not the number: Telegram still knows whose account this is"))
}

@Composable
private fun ServerPart() {
    val context = LocalContext.current
    val kept by Tunnel.kept.collectAsStateWithLifecycle()
    val chosen by Tunnel.chosen.collectAsStateWithLifecycle()
    fun add(text: String) = Td.act {
        val count = Tunnel.add(text)
        Td.troubles.tryEmit(if (count > 0) say("Добавлено серверов: $count", "Servers added: $count") else say("Здесь нет нового сервера, который я понимаю", "There is no new server here that I understand"))
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { context.contentResolver.openInputStream(it)?.use { stream -> stream.readNBytes(1 shl 20) }?.toString(Charsets.UTF_8)?.let(::add) } }
    val speeds by Tunnel.speeds.collectAsStateWithLifecycle()
    val measuring by Tunnel.measuring.collectAsStateWithLifecycle()
    Group(say("Серверы", "Servers")) {
        if (kept.size > 1) Line(if (measuring) say("Проверяю: ${speeds.size} из ${kept.size}", "Checking: ${speeds.size} of ${kept.size}") else say("Найти самый быстрый", "Find the fastest"), icon = Icons.Rounded.Speed, onClick = if (measuring) null else ({ Td.act { Tunnel.measure() } }))
        kept.forEachIndexed { index, one ->
            val server = one.server
            val on = index == chosen
            Line(
                server?.name ?: say("Не читается", "Cannot be read"),
                listOfNotNull(server?.kind, speeds[one.raw]?.let { if (it < 0) say("не отвечает", "no answer") else say("$it мс", "$it ms") }).joinToString(" · "),
                if (on) Icons.Rounded.CheckCircle else Icons.Rounded.Dns,
                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = { if (server != null) Tunnel.choose(index) },
            ) { IconButton({ Tunnel.remove(index) }) { Icon(Icons.Rounded.Close, say("Убрать", "Remove"), tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        Line(say("Вставить из буфера", "Paste"), say("Ссылка, подписка или настройки", "A link, a subscription or a configuration"), Icons.Rounded.ContentPaste, onClick = {
            context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.let(::add)
        })
        Line(say("Из файла", "From a file"), ".conf, .ovpn, .txt", Icons.Rounded.FileOpen, onClick = { file.launch(arrayOf("*/*")) })
        if (kept.any { it.from.isNotEmpty() }) Line(say("Обновить подписки", "Refresh the subscriptions"), icon = Icons.Rounded.Refresh, onClick = { Td.act { Tunnel.refresh() } })
    }
    Group { Toggle(say("Искать рабочий самому", "Find one that works"), say("Если сервер не отвечает, пробуется следующий", "If a server does not answer, the next one is tried"), Icons.Rounded.Shuffle, Prefs.tunnelAuto) { Prefs.tunnelAuto = it } }
    if (kept.any { it.server?.core == Core.Telegram }) Note(say("Прокси Telegram видит, что ты пользуешься Telegram, но не видит сообщений", "A proxy of Telegram sees that you use Telegram, but not the messages"))
    Note(say("Понимаю: VLESS, Reality, XHTTP, VMess, Trojan, Shadowsocks, Hysteria 2, TUIC, AnyTLS, WireGuard, OpenVPN, OpenConnect, SOCKS5, прокси MTProto. Через сервер идёт только RostGram, не весь телефон", "Understood: VLESS, Reality, XHTTP, VMess, Trojan, Shadowsocks, Hysteria 2, TUIC, AnyTLS, WireGuard, OpenVPN, OpenConnect, SOCKS5, MTProto proxies. Only RostGram goes through the server, not the whole phone"))
    Note(say("Bitmask: бесплатные серверы Riseup. Это обычный OpenVPN без маскировки, в России его часто блокируют. Там лучше Snowflake в разделе Tor или свой сервер VLESS Reality", "Bitmask: the free servers of Riseup. This is plain OpenVPN without a disguise, it is often blocked in Russia. Snowflake under Tor or a VLESS Reality server of your own works better there"))
}
