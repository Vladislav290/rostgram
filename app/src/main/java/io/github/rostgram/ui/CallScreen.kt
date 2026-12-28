package io.github.rostgram.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rostgram.call.Calls
import io.github.rostgram.call.Live
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import kotlinx.coroutines.delay

@Composable
fun CallScreen(live: Live) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val user = Store.users[live.user]
    val name = live.name.ifEmpty { Store.name(user) }
    val ringing = !live.outgoing && live.stage == Live.Stage.Ringing
    val talking = live.stage == Live.Stage.Talking || live.stage == Live.Stage.Weak
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) Calls.answer() else {
            Td.troubles.tryEmit(say("Без микрофона не поговорить", "A call needs the microphone"))
            Calls.hang()
        }
    }
    fun answer() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) Calls.answer() else microphone.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Way.answering, live.id) {
        if (Way.answering) {
            Way.answering = false
            if (ringing) answer()
        }
    }
    BackHandler { }
    val top by animateColorAsState(if (live.over) colors.surfaceContainerHigh else colors.primaryContainer, tween(500), label = "call")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, colors.surface))).pointerInput(Unit) { }) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.7f))
            Box(contentAlignment = Alignment.Center) {
                if (!live.over && !Prefs.still) {
                    val waves = rememberInfiniteTransition(label = "waves")
                    for (i in 0..2) {
                        val part by waves.animateFloat(0f, 1f, infiniteRepeatable(tween(if (talking) 4200 else 2400, i * 700, EaseOutCubic), RepeatMode.Restart), label = "wave$i")
                        Box(Modifier.size(150.dp).graphicsLayer { scaleX = 1 + part * 0.9f; scaleY = 1 + part * 0.9f; alpha = (1 - part) * 0.28f }.background(colors.primary, leaf(50, 14)))
                    }
                }
                if (user != null) UserAvatar(user, 150.dp) else Avatar(name, 0, null, 0, 150.dp)
            }
            Text(name, Modifier.padding(top = 34.dp), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            var clock by remember { mutableLongStateOf(0L) }
            LaunchedEffect(live.since) { while (live.since > 0) { clock = System.currentTimeMillis() - live.since; delay(500) } }
            val status = when (live.stage) {
                Live.Stage.Calling -> say("Набираю", "Calling")
                Live.Stage.Ringing -> if (live.outgoing) say("Гудки", "Ringing") else say("Звонит тебе", "Is calling you")
                Live.Stage.Keys -> say("Меняемся ключами", "Exchanging keys")
                Live.Stage.Connecting -> say("Соединяю", "Connecting")
                Live.Stage.Talking -> Words.clock((clock / 1000).toInt())
                Live.Stage.Weak -> say("Связь пропадает", "The connection is weak")
                Live.Stage.Over -> live.end.ifEmpty { say("Звонок окончен", "The call has ended") }
            }
            AnimatedContent(status, label = "status", modifier = Modifier.padding(top = 8.dp)) { Text(it, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant) }
            AnimatedVisibility(live.emojis.isNotEmpty() && !live.over, enter = scaleIn(spring(0.55f, 260f)) + fadeIn()) {
                Column(Modifier.padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.background(colors.surface.copy(alpha = 0.65f), leaf(50, 18)).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) { live.emojis.forEach { Text(it, fontSize = 30.sp) } }
                    Text(say("Одинаковые на обоих телефонах? Значит, никто не слушает", "The same on both phones? Then nobody is listening"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                if (ringing) {
                    Key(Icons.Rounded.CallEnd, say("Отклонить", "Decline"), colors.error, colors.onError) { Calls.hang() }
                    Key(Icons.Rounded.Call, say("Ответить", "Answer"), colors.primary, colors.onPrimary) { answer() }
                } else if (!live.over) {
                    Key(if (live.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (live.muted) say("Включить", "Unmute") else say("Микрофон", "Microphone"), if (live.muted) colors.onSurface else colors.surfaceContainerHighest, if (live.muted) colors.surface else colors.onSurface) { Calls.mute() }
                    Key(Icons.Rounded.CallEnd, say("Закончить", "End"), colors.error, colors.onError) { Calls.hang() }
                    Key(Icons.AutoMirrored.Rounded.VolumeUp, say("Динамик", "Speaker"), if (live.loud) colors.onSurface else colors.surfaceContainerHighest, if (live.loud) colors.surface else colors.onSurface) { Calls.loud() }
                }
            }
            Spacer(Modifier.weight(0.15f))
        }
    }
}

@Composable
private fun Key(icon: ImageVector, name: String, back: Color, front: Color, onClick: () -> Unit) {
    val color by animateColorAsState(back, label = "key")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(78.dp).press(RoundedCornerShape(50), onClick = onClick).background(color), contentAlignment = Alignment.Center) { Icon(icon, name, Modifier.size(32.dp), front) }
        Text(name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
