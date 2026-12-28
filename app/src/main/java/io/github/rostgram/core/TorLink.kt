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

    /** How to reach the Tor network where it is blocked. Auto tries them one after another. */
    enum class Way { Auto, Direct, Snowflake, Obfs4, Own }

    private val ladder = listOf(Way.Direct, Way.Snowflake, Way.Obfs4)
    private var step = 0

    /** The way that is in use now, for the settings. */
    val way = MutableStateFlow(Way.Direct)

    private val known = setOf("obfs4", "webtunnel", "snowflake")

    /** Lines as the bot gives them: with or without the word Bridge, with other text around. */
    fun bridges(text: String): List<String> = text.lines()
        .map { it.trim().removePrefix("Bridge ").trim() }
        .filter { line -> line.substringBefore(' ').lowercase() in known && line.count { it == ' ' } >= 2 }
        .distinct()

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
        if (on && Prefs.tunnel) Tunnel.set(false)
        Prefs.tor = on
        step = 0
        if (on) start() else stop()
        Td.act { Td.route() }
    }

    /** By hand: Auto begins from the first way again. */
    fun again() {
        step = 0
        restart()
    }

    private fun restart() {
        stop()
        Td.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            delay(1200)
            if (Prefs.tor) start()
        }
    }

    private fun lines(): String {
        val asked = Way.entries.getOrElse(Prefs.torWay) { Way.Auto }
        val now = if (asked == Way.Auto) ladder[step % ladder.size] else asked
        way.value = now
        if (now == Way.Direct) return ""
        val stock by lazy { context.assets.open("bridges.txt").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() } }
        val list = when (now) {
            Way.Snowflake -> stock.filter { it.startsWith("snowflake") }
            Way.Obfs4 -> stock.filter { it.startsWith("obfs4") }
            else -> bridges(Prefs.torBridges)
        }
        val folder = context.applicationInfo.nativeLibraryDir
        return "UseBridges 1\nClientTransportPlugin snowflake exec $folder/libsnowflake.so\n" +
            "ClientTransportPlugin obfs4,webtunnel exec $folder/libobfs4proxy.so\n" + list.joinToString("") { "Bridge $it\n" }
    }

    private fun start() {
        if (bound) return
        if (Prefs.torWay == Way.Own.ordinal && bridges(Prefs.torBridges).isEmpty()) {
            way.value = Way.Own
            state.value = State.Broken(say("Вставь мосты: без них соединиться нельзя", "Paste the bridges: there is no connection without them"))
            return
        }
        state.value = State.Starting(0)
        TorService.getTorrc(context).writeText(
            """
            SocksPort 127.0.0.1:$PORT IsolateSOCKSAuth
            HTTPTunnelPort 0
            ClientOnly 1
            AvoidDiskWrites 1
            SafeLogging 1
            """.trimIndent() + "\n" + lines(),
        )
        bound = context.bindService(Intent(context, TorService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) state.value = State.Broken(say("служба не запустилась", "the service did not start"))
        watch = Td.scope.launch {
            var best = 0
            var moved = System.currentTimeMillis()
            while (isActive && state.value !is State.On) {
                delay(700)
                val percentNow = (state.value as? State.Starting)?.percent ?: 0
                if (percentNow > best) {
                    best = percentNow
                    moved = System.currentTimeMillis()
                }
                // Blocked: no progress for a while, so the next way is tried.
                if (Prefs.torWay == Way.Auto.ordinal && System.currentTimeMillis() - moved > (if (way.value == Way.Direct) 25_000 else 75_000)) {
                    step++
                    restart()
                    return@launch
                }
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
