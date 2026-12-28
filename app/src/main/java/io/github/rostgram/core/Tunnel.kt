package io.github.rostgram.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom

/**
 * The person's own servers. sing-box or Xray runs beside the app and opens a door on this phone, TDLib goes through it.
 * Only RostGram uses it: this is no VPN for the whole phone and needs no permission for one.
 */
object Tunnel {
    /** A kept server and the subscription it came from. */
    data class Kept(val raw: String, val from: String = "") {
        val server: Server? by lazy { runCatching { Servers.read(raw).firstOrNull() }.getOrNull() }
    }

    val state = MutableStateFlow<TorLink.State>(TorLink.State.Off)
    val kept = MutableStateFlow<List<Kept>>(emptyList())
    val chosen = MutableStateFlow(0)

    /** What TDLib is to use now, null while nothing works yet. */
    @Volatile
    var proxy: TdApi.Proxy? = null
        private set

    private lateinit var context: Context
    private lateinit var vault: Vault
    private var work: Job? = null
    private var process: Process? = null
    private val password = random()
    private const val USER = "rost"

    private class Running(val proxy: TdApi.Proxy, val process: Process?)

    /** Thousandths of a second to Telegram for each server, -1 for those that do not answer. */
    val speeds = MutableStateFlow<Map<String, Int>>(emptyMap())
    val measuring = MutableStateFlow(false)

    /** Tries the servers one after another, beside the connection that is in use, and takes the fastest. */
    suspend fun measure() = withContext(Dispatchers.IO) {
        if (!measuring.compareAndSet(false, true)) return@withContext
        speeds.value = emptyMap()
        try {
            for (one in kept.value) {
                val server = one.server ?: continue
                var running: Running? = null
                val time = try {
                    running = launch(server)
                    test(running.proxy)
                    // The first handshake also brings the tunnel up, the second one tells the speed.
                    val from = System.nanoTime()
                    Td.ask(TdApi.TestProxy(running.proxy, 2, 9.0), Td.active)
                    ((System.nanoTime() - from) / 1_000_000).toInt()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    -1
                } finally {
                    running?.process?.destroy()
                }
                speeds.value += one.raw to time
            }
            val best = kept.value.indices.filter { (speeds.value[kept.value[it].raw] ?: -1) > 0 }.minByOrNull { speeds.value.getValue(kept.value[it].raw) }
            if (best != null) {
                if (Prefs.tunnel) choose(best) else { chosen.value = best; save() }
            } else Td.troubles.tryEmit(say("Ни один сервер не ответил", "No server has answered"))
        } finally {
            measuring.value = false
        }
    }

    /** From a copy: what is here already stays. */
    fun restore(servers: List<Kept>) {
        kept.value += servers.filter { new -> kept.value.none { it.raw == new.raw } }
        save()
    }

    private fun random() = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun open(context: Context, vault: Vault) {
        this.context = context.applicationContext
        this.vault = vault
        val saved = runCatching { JSONObject(String(vault.read("servers")!!)) }.getOrNull()
        kept.value = saved?.optJSONArray("all")?.let { all -> (0 until all.length()).map { all.getJSONObject(it) }.map { Kept(it.getString("raw"), it.optString("from")) } } ?: Bitmask.cities.map { Kept("bitmask://$it") }
        chosen.value = saved?.optInt("chosen") ?: 0
        // Java asks this for the password of the door, TDLib gets it directly.
        Authenticator.setDefault(object : Authenticator() {
            override fun getPasswordAuthentication() = if (requestingHost == "127.0.0.1" && requestingPort == proxy?.port) PasswordAuthentication(USER, password.toCharArray()) else null
        })
        if (Prefs.tunnel) start()
    }

    private fun save() {
        val all = JSONArray(kept.value.map { JSONObject().put("raw", it.raw).put("from", it.from) })
        vault.write("servers", JSONObject().put("all", all).put("chosen", chosen.value).toString().toByteArray())
    }

    /** True if somebody else carries everything, so that a call past it would show the address. */
    val hides: Boolean get() = Prefs.tunnel && kept.value.getOrNull(chosen.value)?.server?.core != Core.Telegram

    // ---- the list

    /** Links, files, subscriptions. The number of servers that were added. */
    suspend fun add(text: String): Int {
        val clean = text.trim()
        val telegram = Servers.read(clean)
        val fresh = if (telegram.isEmpty() && Regex("https?://\\S+").matches(clean)) subscription(clean) else telegram.map { Kept(it.raw) }
        val news = fresh.filter { new -> kept.value.none { it.raw == new.raw } }
        kept.value += news
        withContext(Dispatchers.IO) { save() }
        return news.size
    }

    private suspend fun subscription(link: String): List<Kept> = withContext(Dispatchers.IO) {
        val answer = (URL(link).openConnection(Gate.java()) as HttpURLConnection).run {
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "RostGram")
            try {
                check(responseCode == 200) { say("Сервер подписки ответил $responseCode", "The subscription answered $responseCode") }
                inputStream.use { it.readNBytes(4 shl 20) }.toString(Charsets.UTF_8)
            } finally {
                disconnect()
            }
        }
        Servers.read(answer).filter { it.core != Core.Telegram }.map { Kept(it.raw, link) }
    }

    /** Fetches the subscriptions again. What the person added by hand stays. */
    suspend fun refresh() {
        val now = kept.value.getOrNull(chosen.value)
        for (link in kept.value.map { it.from }.filter { it.isNotEmpty() }.distinct()) {
            val fresh = subscription(link)
            if (fresh.isNotEmpty()) kept.value = kept.value.filter { it.from != link } + fresh
        }
        chosen.value = kept.value.indexOf(now).coerceAtLeast(0)
        withContext(Dispatchers.IO) { save() }
    }

    fun remove(index: Int) {
        kept.value = kept.value.filterIndexed { i, _ -> i != index }
        val old = chosen.value
        if (index < old) chosen.value = old - 1
        Td.scope.launch(Dispatchers.IO) { save() }
        if (index == old) {
            chosen.value = 0
            if (kept.value.isEmpty()) set(false) else if (Prefs.tunnel) start()
        }
    }

    fun choose(index: Int) {
        chosen.value = index
        Td.scope.launch(Dispatchers.IO) { save() }
        set(true)
    }

    // ---- the connection

    fun set(on: Boolean) {
        if (on && Prefs.tor) TorLink.set(false)
        Prefs.tunnel = on
        if (on) start() else {
            work?.cancel()
            stop()
            state.value = TorLink.State.Off
            Td.act { Td.route() }
        }
    }

    private fun start() {
        work?.cancel()
        work = Td.scope.launch(Dispatchers.IO) {
            stop()
            state.value = TorLink.State.Starting(0)
            // Closed until a server answers.
            Td.route()
            var why = ""
            while (true) {
                val all = kept.value
                val order = if (Prefs.tunnelAuto) all.indices.sortedBy { (it - chosen.value + all.size) % all.size }.take(12) else listOf(chosen.value)
                for ((step, index) in order.withIndex()) {
                    val server = all.getOrNull(index)?.server ?: continue
                    state.value = TorLink.State.Starting(100 * step / order.size)
                    try {
                        val running = launch(server)
                        process = running.process
                        proxy = running.proxy
                        test(running.proxy)
                        chosen.value = index
                        save()
                        state.value = TorLink.State.On
                        Td.route()
                        // The program lives as long as the server is in use.
                        process?.let { runInterruptible { it.waitFor() } } ?: return@launch
                        why = say("Соединение оборвалось", "The connection was lost")
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        why = error.message?.lines()?.lastOrNull { it.isNotBlank() }?.take(160).orEmpty()
                        Log.w("Tunnel", "${server.kind} failed")
                    }
                    stop()
                    Td.route()
                }
                state.value = TorLink.State.Broken(why)
                delay(20_000)
            }
        }
    }

    private suspend fun launch(server: Server): Running {
        if (server.core == Core.Telegram) return server.make(server.host).let { one ->
            Running(TdApi.Proxy(one.getString("server"), one.getInt("port"), if (one.has("secret")) TdApi.ProxyTypeMtproto(one.getString("secret")) else TdApi.ProxyTypeSocks5(one.optString("user"), one.optString("pass"))), null)
        }
        val way = if (server.kind == "Bitmask") Bitmask.way(server.raw.substringAfter("://"), context.assets.open("riseup.crt").bufferedReader().use { it.readText() }, vault)
        // The programs cannot ask Android for names, so the app does it.
        else server.make(InetAddress.getAllByName(server.host).let { all -> all.firstOrNull { it is java.net.Inet4Address } ?: all.first() }.hostAddress!!)
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val settings = if (server.core == Core.Xray) Servers.xray(way, port, USER, password) else Servers.singBox(way, port, USER, password)
        val folder = context.applicationInfo.nativeLibraryDir
        val command = if (server.core == Core.Xray) listOf("$folder/libxray.so", "run", "-c", "stdin:") else listOf("$folder/libsingbox.so", "run", "-c", "stdin")
        val started = ProcessBuilder(command).directory(context.cacheDir).redirectErrorStream(true).apply { environment()["TMPDIR"] = context.cacheDir.path }.start()
        // Through the pipe, so that keys never lie in a file.
        started.outputStream.use { it.write(settings.toString().toByteArray()) }
        val said = StringBuffer()
        Td.scope.launch(Dispatchers.IO) { runCatching { started.inputStream.bufferedReader().forEachLine { if (said.length < 4000) said.append(it).append('\n') } } }
        try {
            repeat(60) {
                delay(150)
                if (!started.isAlive) error(said.lines().lastOrNull { it.isNotBlank() }?.replace(Regex("\u001b\\[[\\d;]*m"), "") ?: "exit ${started.exitValue()}")
                if (runCatching { java.net.Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) } }.isSuccess) return Running(TdApi.Proxy("127.0.0.1", port, TdApi.ProxyTypeSocks5(USER, password)), started)
            }
            error(say("Программа не запустилась", "The program did not start"))
        } catch (error: Exception) {
            started.destroy()
            throw error
        }
    }

    /** A real handshake with Telegram through the server. A tunnel needs a moment to come up. */
    private suspend fun test(proxy: TdApi.Proxy) {
        var last: TdError? = null
        repeat(4) { round ->
            try {
                Td.ask(TdApi.TestProxy(proxy, 2, 9.0), Td.active)
                return
            } catch (error: TdError) {
                last = error
                delay(700L * (round + 1))
            }
        }
        throw Exception(say("Сервер не довёл до Telegram", "The server did not reach Telegram") + last?.message?.let { ": $it" }.orEmpty())
    }

    private fun stop() {
        proxy = null
        process?.destroy()
        process = null
    }
}

/** The way out of the app: straight, through Tor or through a server. Everything that opens a connection asks here. */
object Gate {
    /** Something is switched on that everything has to go through. */
    val closed: Boolean get() = Prefs.tor || Prefs.tunnel

    /** The proxy for TDLib, null if there is none, or if it does not work yet: see [closed]. */
    fun telegram(): TdApi.Proxy? = when {
        Prefs.tor -> {
            // A name of its own gives a way of its own through Tor.
            val name = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            TdApi.Proxy("127.0.0.1", TorLink.PORT, TdApi.ProxyTypeSocks5(name, name))
        }
        Prefs.tunnel -> Tunnel.proxy
        else -> null
    }

    /** The same for the few connections that the app makes itself. The proxies of Telegram carry only Telegram. */
    fun java(): Proxy = when {
        Prefs.tor -> Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("127.0.0.1", TorLink.PORT))
        Tunnel.hides -> Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("127.0.0.1", Tunnel.proxy?.port ?: throw java.io.IOException("closed")))
        else -> Proxy.NO_PROXY
    }

    /** Calls go past both, so they need a separate permission. */
    val calls: Boolean get() = !(Prefs.tor || Tunnel.hides) || Prefs.callsPastTor
}
