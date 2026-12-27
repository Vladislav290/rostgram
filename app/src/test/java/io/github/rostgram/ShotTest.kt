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

    private fun shot(name: String, palette: String = "sprout", mode: Int = 2, black: Boolean = false, content: @Composable () -> Unit) {
        Prefs.palette = palette
        Prefs.mode = mode
        Prefs.black = black
        rule.setContent { RostTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { content() } } } }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val folder = File(System.getProperty("shots") ?: "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun chats() = shot("chats") { io.github.rostgram.ui.Chats() }
    @Test fun chatsLight() = shot("chats-light", mode = 1) { io.github.rostgram.ui.Chats() }
    @Test fun chat() = shot("chat") { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) }
    @Test fun chatLight() = shot("chat-light", "sky", 1) { io.github.rostgram.ui.ChatScreen(Demo.ANNA, 0) }
    @Test fun chatBlack() = shot("chat-black", "iris", 2, true) { io.github.rostgram.ui.ChatScreen(Demo.GROUP, 0) }
    @Test fun settings() = shot("settings") { SettingsScreen() }
    @Test fun look() = shot("look", "dawn") { SettingsPart("look") }
    @Test fun privacy() = shot("privacy", mode = 1) { SettingsPart("privacy") }
    @Test fun tor() = shot("tor") { SettingsPart("tor") }
    @Test fun login() = shot("login", mode = 1) { Login(TdApi.AuthorizationStateWaitPhoneNumber()) }
    @Test fun hello() { Prefs.greeted = false; shot("hello") { Login(TdApi.AuthorizationStateWaitPhoneNumber()) } }
    @Test fun call() = shot("call") { CallScreen(Live(1, Demo.ANNA, true, Live.Stage.Talking, listOf("🌱", "🚀", "🐳", "🍓"), System.currentTimeMillis() - 83_000)) }
}
