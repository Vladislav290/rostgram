package io.github.rostgram.core

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.torproject.jni.TorService

/** Tor inside the app. Messages, files, stickers: everything of TDLib goes through it. */
object TorLink {
    const val PORT = 19150

    sealed interface State {
        data object Off : State
        data class Starting(val percent: Int) : State
        data object On : State
        data class Broken(val why: String) : State
    }

    val state = MutableStateFlow<State>(State.Off)
    private lateinit var context: Context
    private var service: TorService? = null
    private var bound = false
    private var watch: Job? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as? TorService.LocalBinder)?.service
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    fun open(context: Context) {
        this.context = context.applicationContext
        val filter = IntentFilter(TorService.ACTION_STATUS).apply { addAction(TorService.ACTION_ERROR) }
        ContextCompat.registerReceiver(this.context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!bound) return
                if (intent.action == TorService.ACTION_ERROR) {
                    state.value = State.Broken(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
                } else when (intent.getStringExtra(TorService.EXTRA_STATUS)) {
                    TorService.STATUS_ON -> state.value = State.On
                    TorService.STATUS_OFF, TorService.STATUS_STOPPING -> if (state.value !is State.Broken) state.value = State.Broken("")
                }
            }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (Prefs.tor) start()
    }

    /** The switch in the settings. The proxy is changed first: nothing goes straight while Tor is starting. */
    fun set(on: Boolean) {
        Prefs.tor = on
        if (on) start() else stop()
        Td.act { Td.route() }
    }

    fun restart() {
        stop()
        Td.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            delay(1200)
            if (Prefs.tor) start()
        }
    }

    private fun start() {
        if (bound) return
        state.value = State.Starting(0)
        TorService.getTorrc(context).writeText(
            """
            SocksPort 127.0.0.1:$PORT IsolateSOCKSAuth
            HTTPTunnelPort 0
            ClientOnly 1
            AvoidDiskWrites 1
            SafeLogging 1
            """.trimIndent() + "\n",
        )
        bound = context.bindService(Intent(context, TorService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) state.value = State.Broken(say("служба не запустилась", "the service did not start"))
        watch = Td.scope.launch {
            while (isActive && state.value !is State.On) {
                delay(700)
                val phase = runCatching { service?.getInfo("status/bootstrap-phase") }.getOrNull() ?: continue
                val percent = Regex("PROGRESS=(\\d+)").find(phase)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                if (percent >= 100) state.value = State.On else if (state.value !is State.On) state.value = State.Starting(percent)
            }
        }
    }

    private fun stop() {
        watch?.cancel()
        if (bound) {
            bound = false
            runCatching { context.unbindService(connection) }
        }
        service = null
        state.value = State.Off
    }
}
