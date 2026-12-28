package io.github.rostgram

import io.github.rostgram.ui.noLock
import io.github.rostgram.core.Locks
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
import io.github.rostgram.core.Td
import io.github.rostgram.core.say
import io.github.rostgram.phone.Notes
import io.github.rostgram.phone.Rest
import io.github.rostgram.ui.Root
import io.github.rostgram.ui.Way

class Screen : ComponentActivity() {
    /** Closed until the person shows a finger, a face or the code of the phone. */
    private var closed by mutableStateOf(false)
    private var leftAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        closed = Prefs.lock
        Way.prove = ::prove
        setContent {
            LaunchedEffect(Prefs.secureScreen, Prefs.lock) {
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                if (Prefs.secureScreen || Prefs.lock) window.addFlags(flag) else window.clearFlags(flag)
            }
            LaunchedEffect(Prefs.hertzNow) { smooth(Prefs.hertzNow) }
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
            else -> intent.getLongExtra(Notes.CHAT, 0L).takeIf { it != 0L }?.let { chat ->
                val line = Td.accounts.value.firstOrNull { it.slot == intent.getIntExtra(Notes.ACCOUNT, Td.slot.value) } ?: return
                if (line !== Td.active) Way.home()
                Td.use(line) { Way.asked = chat }
            }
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
        // There is no lock on the phone at all: keeping the person out of their own chats would not protect anything.
        if (!canProve()) closed = false else prove(say("Открыть RostGram", "Open RostGram")) { closed = false }
    }

    private val proofs = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    private fun canProve() = getSystemService(BiometricManager::class.java).canAuthenticate(proofs) == BiometricManager.BIOMETRIC_SUCCESS

    private fun prove(title: String, then: () -> Unit) {
        if (!canProve()) return noLock()
        BiometricPrompt.Builder(this).setTitle(title).setAllowedAuthenticators(proofs).build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = then()
            })
    }

    override fun onStart() {
        super.onStart()
        Notes.visible = true
        Rest.shown()
        io.github.rostgram.core.Guard.look()
        if (Prefs.lock && leftAt > 0 && System.currentTimeMillis() - leftAt > 30_000 && Calls.now.value == null) closed = true
    }

    override fun onStop() {
        super.onStop()
        Notes.visible = false
        Rest.hidden()
        Locks.shut()
        leftAt = System.currentTimeMillis()
    }

    companion object {
        const val ANSWER = "io.github.rostgram.ANSWER"
    }
}
