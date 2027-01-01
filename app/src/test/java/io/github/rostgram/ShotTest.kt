package io.github.rostgram

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import io.github.rostgram.call.Live
import io.github.rostgram.core.Prefs
import io.github.rostgram.ui.CallScreen
import io.github.rostgram.ui.Demo
import io.github.rostgram.ui.Login
import io.github.rostgram.ui.RostTheme
import io.github.rostgram.ui.SettingsPart
import io.github.rostgram.ui.SettingsScreen
import org.drinkless.tdlib.TdApi
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/** Pictures of the screens with invented people. They are looked at by a person and go into the README. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ru-w411dp-h914dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun prepare() {
        Locale.setDefault(Locale.forLanguageTag("ru"))
        Prefs.calm = true
        Prefs.greeted = true
        Demo.fill()
    }

    private fun shot(name: String, palette: String = "sprout", mode: Int = 2, black: Boolean = false, wait: String = "", content: @Composable () -> Unit) {
        Prefs.palette = palette
        Prefs.mode = mode
        Prefs.black = black
        rule.setContent { RostTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { content() } } } }
        if (wait.isNotEmpty()) rule.waitUntil(20_000) { rule.onAllNodes(androidx.compose.ui.test.hasText(wait)).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val folder = File(System.getProperty("shots") ?: "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun chats() = shot("chats") { io.github.rostgram.ui.Chats() }
    @Test fun chatsLight() = shot("chats-light", mode = 1) { io.github.rostgram.ui.Chats() }
    @Test fun chat() = shot("chat") { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) }
    @Test fun chroma() { Prefs.calm = false; Prefs.chroma = 2; shot("chroma") { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) } }
    @Test fun chromaLight() { Prefs.calm = false; Prefs.chroma = 2; shot("chroma-light", "sky", 1) { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) } }
    @Test fun honey() { Prefs.calm = false; Prefs.chroma = 2; shot("honey", "honey") { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) } }
    @Test fun motion() { Prefs.calm = false; shot("motion") { SettingsPart("look") } }
    @Test fun ready() { Prefs.ready = "Уже еду\nПерезвоню через 10 минут\nСпасибо!"; shot("ready") { SettingsPart("ready") } }
    private fun trace(running: Boolean) = io.github.rostgram.core.Trace.Report("sprout_demo", 1_790_000_000_000, 900, if (running) 412 else 900, 31, listOf("GitHub" to 1, "GitLab" to 1, "Steam" to 2, "Mastodon" to 0, "Habr" to 0, "SoundCloud" to 3).map { (n, k) -> io.github.rostgram.core.Trace.Hit(n, "https://${n.lowercase()}.example/sprout_demo", k) }.sortedBy { it.kind }, running)
    @Test fun trace() { io.github.rostgram.core.Trace.now.value = trace(false); shot("trace") { io.github.rostgram.ui.TraceScreen("") }; io.github.rostgram.core.Trace.now.value = null }
    @Test fun number() = shot("number", wait = "Найти в Telegram") { io.github.rostgram.ui.TraceScreen("+7 912 345-67-89") }
    @Test fun traceRuns() { Prefs.calm = false; io.github.rostgram.core.Trace.now.value = trace(true); shot("trace-runs", "iris", 1) { io.github.rostgram.ui.TraceScreen("") }; io.github.rostgram.core.Trace.now.value = null }
    @Test fun chatLight() = shot("chat-light", "sky", 1) { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) }
    @Test fun chatBlack() = shot("chat-black", "iris", 2, true) { io.github.rostgram.ui.ChatScreen(Demo.GROUP, 0) }
    @Test fun unsafe() { io.github.rostgram.core.Guard.signs.value = listOf("/data/local/tmp/ksud"); shot("unsafe") { io.github.rostgram.ui.Chats() }; io.github.rostgram.core.Guard.signs.value = emptyList() }
    @Test fun compact() { Prefs.style = 1; shot("compact") { io.github.rostgram.ui.Chats() }; Prefs.style = 0 }
    @Test fun cards() { Prefs.style = 2; shot("cards", "iris") { io.github.rostgram.ui.Chats() }; Prefs.style = 0 }
    @Test fun work() = shot("work") { SettingsPart("work") }
    @Test fun servers() { io.github.rostgram.core.Tunnel.kept.value = listOf("vless://11111111-2222-4333-8444-555555555555@example.com:443?security=reality&pbk=x#Мой сервер", "bitmask://Amsterdam", "tg://proxy?server=proxy.example&port=443&secret=ee").map { io.github.rostgram.core.Tunnel.Kept(it) }; Prefs.tunnel = true; io.github.rostgram.core.Tunnel.state.value = io.github.rostgram.core.TorLink.State.On; shot("servers") { SettingsPart("connection") }; Prefs.tunnel = false; io.github.rostgram.core.Tunnel.state.value = io.github.rostgram.core.TorLink.State.Off }
    @Test fun accounts() = shot("accounts") { Box(contentAlignment = androidx.compose.ui.Alignment.BottomCenter) { io.github.rostgram.ui.AccountList {} } }
    @Test fun settingsLight() = shot("settings-light", mode = 1) { SettingsScreen() }
    @Test fun settings() = shot("settings") { SettingsScreen() }
    @Test fun look() = shot("look", "dawn") { SettingsPart("look") }
    @Test fun privacy() = shot("privacy", mode = 1) { SettingsPart("privacy") }
    @Test fun tor() = shot("tor") { SettingsPart("connection") }
    @Test fun login() = shot("login", mode = 1) { Login(TdApi.AuthorizationStateWaitPhoneNumber()) }
    @Test fun hello() { Prefs.greeted = false; shot("hello") { Login(TdApi.AuthorizationStateWaitPhoneNumber()) } }
    @Test fun call() = shot("call") { CallScreen(Live(1, Demo.ANNA, true, Live.Stage.Talking, listOf("🌱", "🚀", "🐳", "🍓"), System.currentTimeMillis() - 83_000)) }

    /** A chat that was read in ghost mode loses its number, and gets a new one only for what comes later. */
    @Test fun peeked() {
        val p = io.github.rostgram.core.Peeked
        org.junit.Assert.assertEquals(3, p.left(5, 3))
        p.all(5, 3)
        org.junit.Assert.assertEquals(0, p.left(5, 3))
        p.trim(5, 5)
        org.junit.Assert.assertEquals(2, p.left(5, 5))
        p.trim(5, 1)
        org.junit.Assert.assertEquals(0, p.left(5, 1))
        p.trim(5, 0)
        org.junit.Assert.assertEquals(1, p.left(5, 1))
    }

    /** Each account keeps its invented phone until the person asks for another, and nothing of the real one is in it. */
    @Test fun mask() {
        val mask = io.github.rostgram.core.Mask
        val first = mask.of(1)
        org.junit.Assert.assertEquals(first, mask.of(1))
        mask.renew(1)
        org.junit.Assert.assertNotEquals(first, mask.of(1))
        org.junit.Assert.assertEquals("en", mask.of(1).language)
        org.junit.Assert.assertNotEquals(android.os.Build.MODEL, mask.of(1).model)
    }

    /** A picture gives its strongest colour, and settings come back as they were, but not those of the phone. */
    @Test fun colorsAndSettings() {
        val picture = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF888888.toInt()); for (x in 0 until 60) for (y in 0 until 20) setPixel(x, y, 0xFFE02040.toInt()) }
        val seed = io.github.rostgram.ui.OwnIcon.seed(picture)
        org.junit.Assert.assertTrue(seed.red > 0.7f && seed.green < 0.4f)
        Prefs.corner = 11
        Prefs.tor = true
        val copy = Prefs.dump()
        org.junit.Assert.assertFalse(copy.has("tor"))
        Prefs.corner = 20
        Prefs.load(copy)
        org.junit.Assert.assertEquals(11, Prefs.corner)
        Prefs.tor = false
        io.github.rostgram.core.Locks.set(5, true)
        io.github.rostgram.core.Locks.shut()
        org.junit.Assert.assertTrue(io.github.rostgram.core.Locks.closed(5))
        io.github.rostgram.core.Locks.open(5)
        org.junit.Assert.assertFalse(io.github.rostgram.core.Locks.closed(5))
        io.github.rostgram.core.Locks.set(5, false)
        for (hour in 0..23) { val now = java.time.LocalDateTime.of(2027, 1, 31, hour, 30); org.junit.Assert.assertTrue(io.github.rostgram.ui.moments(now).all { it.second > now }) }
    }
    @Test fun icons() = shot("icons") { androidx.compose.foundation.layout.Column { io.github.rostgram.ui.IconPart() } }
}
