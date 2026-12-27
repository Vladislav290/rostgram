package io.github.rostgram

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.say
import io.github.rostgram.phone.Notes
import io.github.rostgram.ui.Root
import io.github.rostgram.ui.Way

class MainActivity : ComponentActivity() {
    /** Closed until the person shows a finger, a face or the code of the phone. */
    private var closed by mutableStateOf(false)
    private var leftAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        closed = Prefs.lock
        setContent {
            LaunchedEffect(Prefs.secureScreen, Prefs.lock) {
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                if (Prefs.secureScreen || Prefs.lock) window.addFlags(flag) else window.clearFlags(flag)
            }
            LaunchedEffect(Prefs.hertz) { smooth(Prefs.hertz) }
            Root(closed, ::unlock)
        }
        if (savedInstanceState == null) take(intent)
        Updates.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
        Updates.start(this, intent)
    }

    private fun take(intent: Intent) {
        when (intent.action) {
            ANSWER -> Way.answering = true
            Intent.ACTION_VIEW -> intent.data?.let { Way.link = it.toString() }
            Intent.ACTION_SEND -> {
                val file = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                Way.shared = Way.Shared(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), file)
            }
            else -> intent.getLongExtra(Notes.CHAT, 0L).takeIf { it != 0L }?.let { Way.asked = it }
        }
    }

    /** 0 leaves the choice to the phone. */
    private fun smooth(hertz: Int) {
        val modes = display?.supportedModes ?: return
        val now = display?.mode ?: return
        val same = modes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        val best = if (hertz == 0) null else same.minByOrNull { Math.abs(it.refreshRate - hertz) }
        window.attributes = window.attributes.apply { preferredDisplayModeId = best?.modeId ?: 0 }
    }

    private fun unlock() {
        if (!closed) return
        val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (getSystemService(BiometricManager::class.java).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            // There is no lock on the phone at all: keeping the person out of their own chats would not protect anything.
            closed = false
            return
        }
        BiometricPrompt.Builder(this)
            .setTitle(say("Открыть RostGram", "Open RostGram"))
            .setAllowedAuthenticators(allowed)
            .build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    closed = false
                }
            })
    }

    override fun onStart() {
        super.onStart()
        Notes.visible = true
        if (Prefs.lock && leftAt > 0 && System.currentTimeMillis() - leftAt > 30_000 && Calls.now.value == null) closed = true
    }

    override fun onStop() {
        super.onStop()
        Notes.visible = false
        leftAt = System.currentTimeMillis()
    }

    companion object {
        const val ANSWER = "io.github.rostgram.ANSWER"
    }
}
