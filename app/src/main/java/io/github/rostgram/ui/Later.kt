package io.github.rostgram.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.unit.dp
import io.github.rostgram.core.Locks
import io.github.rostgram.core.Send
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import org.drinkless.tdlib.TdApi
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Times that people really use, the nearest first. All of them lie ahead. */
internal fun moments(now: LocalDateTime): List<Pair<String, LocalDateTime>> = buildList {
    add(say("Через час", "In an hour") to now.plusHours(1))
    if (now.hour < 19) add(say("Сегодня в 20:00", "Today at 20:00") to now.with(LocalTime.of(20, 0)))
    add(say("Завтра в 9:00", "Tomorrow at 9:00") to now.plusDays(1).with(LocalTime.of(9, 0)))
}

private fun LocalDateTime.seconds() = atZone(ZoneId.systemDefault()).toEpochSecond().toInt()

/** What a long press on the button does: without a sound, or at another time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaterSheet(secret: Boolean, close: () -> Unit, send: (Send.How) -> Unit) {
    var day by remember { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    fun go(how: Send.How) {
        close()
        send(how)
    }
    Sheet(close) {
        Group {
            Line(say("Без звука", "Without a sound"), icon = Icons.AutoMirrored.Rounded.VolumeOff, onClick = { go(Send.How(silent = true)) })
            // A secret message exists only on the two phones, no server could send it later.
            if (!secret) {
                for ((name, time) in moments(LocalDateTime.now())) Line(name, icon = Icons.Rounded.Schedule, onClick = { go(Send.How(at = time.seconds())) })
                Line(say("Другое время", "Another time"), icon = Icons.Rounded.Event, onClick = { picking = true })
            }
        }
    }
    if (picking && day == null) {
        val state = rememberDatePickerState(System.currentTimeMillis())
        DatePickerDialog({ picking = false }, { TextButton({ day = state.selectedDateMillis }, enabled = state.selectedDateMillis != null) { Text(say("Дальше", "Next")) } }) { DatePicker(state) }
    }
    day?.let { millis ->
        val now = LocalTime.now().plusHours(1)
        val clock = rememberTimePickerState(now.hour, now.minute, true)
        val time = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().atTime(clock.hour, clock.minute)
        AlertDialog({ day = null; picking = false }, { Button({ go(Send.How(at = time.seconds())) }, enabled = time > LocalDateTime.now()) { Text(say("Отправить позже", "Send later")) } }, title = { Text(Words.date(time.seconds())) }, text = { TimePicker(clock) })
    }
}

/** Messages that wait for their time. */
@Composable
fun WaitingSheet(chat: Long, close: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val all by produceState<List<TdApi.Message>?>(null, version) { value = Td.call { TdApi.GetChatScheduledMessages(chat) }?.messages?.toList().orEmpty().filterNotNull() }
    fun act(block: suspend () -> Unit) = Td.act { block(); version++ }
    Sheet(close) {
        Text(say("Отложенные сообщения", "Scheduled messages"), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        if (all?.isEmpty() == true) Text(say("Здесь пусто. Чтобы отправить позже, нажми и держи кнопку отправки", "Nothing here. To send later, press and hold the button that sends"), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Group {
            for (message in all.orEmpty()) {
                val at = (message.schedulingState as? TdApi.MessageSchedulingStateSendAtDate)?.sendDate ?: 0
                Line(Words.preview(message), "${Words.date(at)}, ${java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochSecond(at.toLong()).atZone(ZoneId.systemDefault()))}", Icons.AutoMirrored.Rounded.Send, onClick = { act { Td.ask(TdApi.EditMessageSchedulingState(chat, message.id, null)) } }) {
                    IconButton({ act { Td.ask(TdApi.DeleteMessages(chat, longArrayOf(message.id), true)) } }) { Icon(Icons.Rounded.Close, say("Удалить", "Delete")) }
                }
            }
        }
        if (!all.isNullOrEmpty()) Text(say("Нажми на сообщение, чтобы отправить сейчас", "Press a message to send it now"), Modifier.padding(horizontal = 30.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Stands in front of a locked chat. */
@Composable
fun LockedChat(id: Long) {
    fun open() = Way.prove(say("Открыть чат", "Open the chat")) { Locks.open(id) }
    LaunchedEffect(id) { open() }
    Column(Modifier.fillMaxSize()) {
        TopLine("", Way::back)
        Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Fingerprint, null, Modifier.padding(bottom = 18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(say("Чат закрыт", "The chat is locked"), Modifier.padding(bottom = 18.dp), style = MaterialTheme.typography.headlineSmall)
            Button(::open) { Text(say("Открыть", "Open")) }
        }
    }
}

/** The person proves who they are first, so nobody else can lock or unlock a chat. */
fun lockChat(id: Long, on: Boolean) = Way.prove(if (on) say("Закрыть чат", "Lock the chat") else say("Снять замок", "Take the lock off")) {
    Locks.set(id, on)
}

internal fun noLock() {
    Td.troubles.tryEmit(say("Сначала включи блокировку экрана в настройках телефона", "Switch on the screen lock of the phone first"))
}
