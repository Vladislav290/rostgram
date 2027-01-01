package io.github.rostgram.ui

import io.github.rostgram.core.Locks
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.say
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.drinkless.tdlib.TdApi

/** Where the person can be. */
sealed interface Place {
    data object Chats : Place
    data object Archive : Place
    data class Chat(val id: Long, val message: Long = 0) : Place
    data class Info(val id: Long) : Place
    data object New : Place
    data class Trace(val nick: String = "") : Place
    data object Settings : Place
    data class Part(val name: String) : Place
    data class Picture(val chat: Long, val message: Long) : Place
}

/** The way through the app, and what has come from outside. */
object Way {
    class Shared(val text: String, val file: Uri?)

    val places = mutableStateListOf<Place>(Place.Chats)
    var asked by mutableStateOf(0L)
    var link by mutableStateOf("")
    var answering by mutableStateOf(false)
    var shared by mutableStateOf<Shared?>(null)

    class Invite(val link: String, val title: String, val people: Int, val request: Boolean)

    var invite by mutableStateOf<Invite?>(null)
    var stickers by mutableStateOf("")

    /** Asks for the finger, the face or the code of the phone, and goes on only after that. Set by the activity. */
    var prove: (title: String, then: () -> Unit) -> Unit = { _, _ -> }

    /** True while the last step was a step back: the screens move the other way. */
    var backwards by mutableStateOf(false)
        private set

    fun go(place: Place) {
        if (places.last() == place) return
        backwards = false
        places += place
    }

    /** A chat from a notification or a link stands right above the list. */
    fun chat(id: Long, message: Long = 0) {
        backwards = false
        if (places.last() is Place.Chat || places.size > 3) while (places.size > 1) places.removeAt(places.lastIndex)
        places += Place.Chat(id, message)
    }

    fun back() {
        if (places.size > 1) {
            backwards = true
            places.removeAt(places.lastIndex)
        }
    }

    fun home() {
        backwards = true
        while (places.size > 1) places.removeAt(places.lastIndex)
    }
}

@Composable
fun Root(closed: Boolean, unlock: () -> Unit) = RostTheme {
    val auth by Td.auth.collectAsStateWithLifecycle()
    val slot by Td.slot.collectAsStateWithLifecycle()
    val call by Calls.now.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            val ready = auth is TdApi.AuthorizationStateReady
            // While TDLib is still opening, somebody who was signed in sees the chats and not the page for signing in.
            val inside = ready || Prefs.inside && (auth == null || auth is TdApi.AuthorizationStateWaitTdlibParameters)
            AnimatedContent(if (closed) 2 else if (inside) 1 else 0, label = "gate", transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) }) { gate ->
                when (gate) {
                    2 -> Closed(unlock)
                    // The screens of one account have nothing to do with those of another.
                    1 -> androidx.compose.runtime.key(slot) { Inside(ready) }
                    else -> Login(auth)
                }
            }
            AnimatedVisibility(call != null && !closed || call != null && Way.answering, enter = slideInVertically(spring(0.85f, Spring.StiffnessLow)) { it } + fadeIn(), exit = slideOutVertically(tween(260)) { it } + fadeOut()) {
                // The last state is kept while the screen is leaving.
                val last = remember { mutableStateOf(call) }
                call?.let { last.value = it }
                last.value?.let { CallScreen(it) }
            }
            Way.invite?.let { InviteSheet(it) { Way.invite = null } }
            Troubles(Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Inside(ready: Boolean) {
    LaunchedEffect(Way.asked, ready) {
        if (ready && Way.asked != 0L) {
            Way.chat(Way.asked)
            Way.asked = 0
        }
    }
    LaunchedEffect(Way.link, ready) {
        if (ready && Way.link.isNotEmpty()) {
            Links.open(Way.link)
            Way.link = ""
        }
    }
    val keep = rememberSaveableStateHolder()
    val pull = remember { Animatable(0f) }
    PredictiveBackHandler(Way.places.size > 1) { events ->
        try {
            events.collect { pull.snapTo(it.progress) }
            Way.back()
            pull.snapTo(0f)
        } catch (error: CancellationException) {
            pull.animateTo(0f)
            throw error
        }
    }
    val fast = spring<androidx.compose.ui.unit.IntOffset>(0.9f, 480f)
    AnimatedContent(
        Way.places.last(), label = "places",
        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).graphicsLayer {
            val part = pull.value
            scaleX = 1 - part * 0.08f
            scaleY = 1 - part * 0.08f
            translationX = part * 26.dp.toPx()
            shape = RoundedCornerShape(32.dp * part)
            clip = part > 0f
        },
        transitionSpec = {
            if (Prefs.moveScreens == 3) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            else if (Prefs.still) fadeIn(tween(120)) togetherWith fadeOut(tween(90))
            else if (Prefs.moveScreens == 2) fadeIn(tween(240)) togetherWith fadeOut(tween(200))
            else if (Prefs.moveScreens == 1) (scaleIn(spring(0.82f, 420f), if (Way.backwards) 1.12f else 0.86f) + fadeIn(tween(170))) togetherWith (scaleOut(tween(230), if (Way.backwards) 0.86f else 1.12f) + fadeOut(tween(170)))
            else if (Way.backwards) (slideInHorizontally(fast) { -it / 4 } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(fast) { it } + fadeOut(tween(180)))
            else (slideInHorizontally(fast) { it } + fadeIn(tween(120))) togetherWith (slideOutHorizontally(fast) { -it / 4 } + fadeOut(tween(200)))
        },
    ) { place ->
        keep.SaveableStateProvider(place.toString()) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                when (place) {
                    Place.Chats -> Chats()
                    Place.Archive -> Archive()
                    is Place.Chat -> if (Locks.closed(place.id)) LockedChat(place.id) else ChatScreen(place.id, place.message)
                    is Place.Info -> if (Locks.closed(place.id)) LockedChat(place.id) else Info(place.id)
                    Place.New -> NewChat()
                    is Place.Trace -> TraceScreen(place.nick)
                    Place.Settings -> SettingsScreen()
                    is Place.Part -> SettingsPart(place.name)
                    is Place.Picture -> if (Locks.closed(place.chat)) LockedChat(place.chat) else Viewer(place.chat, place.message)
                }
            }
        }
    }
}

@Composable
private fun Closed(unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Sprout(Modifier.size(110.dp))
        Text(say("RostGram закрыт", "RostGram is locked"), Modifier.padding(top = 26.dp, bottom = 20.dp), style = MaterialTheme.typography.headlineSmall)
        Button(unlock) { Text(say("Открыть", "Open")) }
    }
}

/** A short line at the bottom about something that did not work. */
@Composable
private fun Troubles(modifier: Modifier) {
    var text by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        Td.troubles.collect {
            text = it
            shown = true
        }
    }
    LaunchedEffect(text, shown) {
        if (shown) {
            delay(3600)
            shown = false
        }
    }
    AnimatedVisibility(shown, modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 92.dp), enter = slideInVertically(spring(0.7f, Spring.StiffnessMediumLow)) { it } + fadeIn(), exit = slideOutVertically { it / 2 } + fadeOut()) {
        Surface(Modifier.clip(leaf(50, 20)), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
            Text(text, Modifier.padding(horizontal = 22.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
