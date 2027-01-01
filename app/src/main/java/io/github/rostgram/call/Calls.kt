package io.github.rostgram.call

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.pytgcalls.ConnectionState
import io.github.pytgcalls.NTgCalls
import io.github.pytgcalls.VideoRotation
import io.github.pytgcalls.media.AudioDescription
import io.github.pytgcalls.media.MediaDescription
import io.github.pytgcalls.media.MediaSource
import io.github.pytgcalls.media.StreamDevice
import io.github.pytgcalls.media.StreamMode
import io.github.pytgcalls.models.FrameData
import io.github.pytgcalls.p2p.RTCServer
import io.github.rostgram.core.Gate
import io.github.rostgram.core.Line
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Store
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import io.github.rostgram.core.say
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import org.webrtc.ContextUtils
import java.util.concurrent.Executors

/** What the call screen shows. */
data class Live(
    val id: Int,
    val user: Long,
    val outgoing: Boolean,
    val stage: Stage,
    /** Four pictures that are the same on both phones if nobody is in between. */
    val emojis: List<String> = emptyList(),
    val since: Long = 0,
    val muted: Boolean = false,
    val loud: Boolean = false,
    val end: String = "",
    /** The account that is called, and the name of the other side: another account may be on the screen. */
    val slot: Int = 0,
    val name: String = "",
) {
    enum class Stage { Calling, Ringing, Keys, Connecting, Talking, Weak, Over }

    val over get() = stage == Stage.Over
}

/** Voice calls. Telegram connects the two phones, the sound is carried by tgcalls and encrypted with the key of the call. */
object Calls {
    val now = MutableStateFlow<Live?>(null)

    private lateinit var context: Context
    /** The sound of the call that is going on, see [Wire]. */
    val wire = MutableStateFlow<Wire?>(null)
    private var engine: NTgCalls? = null
    private var running = 0L

    /** The account of the call. */
    @Volatile
    private var line: Line? = null
    private val early = ArrayDeque<ByteArray>()

    /** So long the phones may look for each other. */
    private const val PATIENCE = 40_000L

    // Packets leave in the order in which the engine has made them.
    private val order = Dispatchers.Default.limitedParallelism(1)

    // The engine waits for the network inside its functions.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "calls") }.asCoroutineDispatcher()

    fun open(context: Context) {
        this.context = context.applicationContext
        Td.listenAll(::take)
    }

    private fun work(block: suspend () -> Unit) = Td.scope.launch(thread) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("Calls", "failed", error)
            val live = now.value ?: return@launch
            val on = line
            close(live, say("Звонок сорвался", "The call failed"))
            if (live.id != 0) Td.call(on) { TdApi.DiscardCall(live.id, true, "", 0, false, 0) }
        } catch (error: UnsatisfiedLinkError) {
            Log.e("Calls", "no engine", error)
            now.value?.let { close(it, say("Звонки на этом телефоне не работают", "Calls do not work on this phone")) }
        }
    }

    /** Through Tor or a server a call would show the address of the phone, so it needs a separate permission. */
    fun allowed(): Boolean = Gate.calls

    private fun protocol(): TdApi.CallProtocol {
        val own = NTgCalls.getProtocol()
        // Said as other apps say it, or some of them would not connect. Whether to go straight is decided in connect().
        return TdApi.CallProtocol(own.udp_p2p, own.udp_reflector, own.min_layer, own.max_layer, own.library_versions.toTypedArray())
    }

    fun call(user: Long) {
        if (now.value?.over == false) return
        if (!allowed()) {
            Td.troubles.tryEmit(say("Соединение закрыто для звонков: они раскроют твой адрес. Их можно разрешить в разделе «Соединение»", "Calls are closed on this connection: they would show your address. You can allow them under Connection"))
            return
        }
        val on = Td.active
        line = on
        val fresh = Live(0, user, true, Live.Stage.Calling, slot = on.slot, name = Store.name(Store.users[user]))
        now.value = fresh
        work {
            ContextUtils.initialize(context)
            try {
                val id = Td.ask(TdApi.CreateCall(user, protocol(), false), on).id
                val live = now.value
                if (live == null || live.over || live.id != 0 && live.id != id) {
                    // The person has changed their mind before the server answered.
                    Td.call(on) { TdApi.DiscardCall(id, false, "", 0, false, 0) }
                    return@work
                }
                now.update { if (it?.id == 0) it.copy(id = id) else it }
                service(true)
            } catch (error: TdError) {
                now.value?.let { close(it, error.human) }
            }
        }
    }

    fun answer() {
        val live = now.value ?: return
        now.value = live.copy(stage = Live.Stage.Keys)
        work {
            ContextUtils.initialize(context)
            Td.ask(TdApi.AcceptCall(live.id, protocol()), line)
            // Only now, with the app on the screen, Android gives the microphone to the service.
            service(true)
        }
    }

    fun hang() {
        val live = now.value ?: return
        if (live.over) {
            now.value = null
            return
        }
        val on = line
        val seconds = if (live.since > 0) ((System.currentTimeMillis() - live.since) / 1000).toInt() else 0
        val connection = running
        close(live, "")
        Td.act { if (live.id != 0) Td.ask(TdApi.DiscardCall(live.id, false, "", seconds, false, connection), on) }
    }

    fun mute() {
        val muted = !(now.value ?: return).muted
        now.update { it?.copy(muted = muted) }
        wire.value?.muted = muted
        work { engine?.let { if (muted) it.mute(running) else it.unmute(running) } }
    }

    fun loud() {
        val loud = !(now.value ?: return).loud
        now.update { it?.copy(loud = loud) }
        speaker(loud)
    }

    private fun speaker(loud: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java)
        val devices = audio.availableCommunicationDevices
        // Headphones come first, unless the loud speaker was asked for.
        val order = if (loud) listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) else listOf(
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        )
        order.firstNotNullOfOrNull { type -> devices.firstOrNull { it.type == type } }?.let(audio::setCommunicationDevice)
    }

    private fun take(from: Line, update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateCall -> state(from, update.call)
            is TdApi.UpdateNewCallSignalingData -> if (from === line) work {
                val engine = engine
                if (engine != null && running == update.callId.toLong()) {
                    // One bad packet is not worth the call.
                    runCatching { engine.sendSignalingData(running, update.data) }.onFailure { Log.w("Calls", "packet", it) }
                } else if (now.value?.over == false) early += update.data
            }
        }
    }

    private fun state(from: Line, call: TdApi.Call) {
        val live = now.value
        val mine = from === line && (live?.id == call.id || live?.id == 0 && call.isOutgoing)
        if (live != null && !live.over && !mine) {
            // Already talking: the second one hears that the line is busy.
            if (call.state is TdApi.CallStatePending && !call.isOutgoing) Td.scope.launch { Td.call(from) { TdApi.DiscardCall(call.id, false, "", 0, false, 0) } }
            return
        }
        // News of a call that is over here, or was answered on another device.
        if (!mine && (call.state !is TdApi.CallStatePending || call.isOutgoing)) return
        when (val state = call.state) {
            is TdApi.CallStatePending -> if (call.isOutgoing) {
                now.update { it?.copy(id = call.id, stage = if (state.isReceived) Live.Stage.Ringing else Live.Stage.Calling) }
            } else if (live?.id != call.id || live.over) {
                if (!allowed()) return
                line = from
                now.value = Live(call.id, call.userId, false, Live.Stage.Ringing, slot = from.slot)
                service(true)
                Td.scope.launch {
                    val name = Store.name(Td.call(from) { TdApi.GetUser(call.userId) })
                    now.update { if (it?.id == call.id && it.slot == from.slot) it.copy(name = name) else it }
                }
            }
            is TdApi.CallStateExchangingKeys -> now.update { it?.copy(stage = Live.Stage.Keys) }
            is TdApi.CallStateReady -> connect(call, state)
            is TdApi.CallStateHangingUp -> live?.let { close(it, "") }
            is TdApi.CallStateDiscarded -> live?.let {
                close(it, when (state.reason) {
                    is TdApi.CallDiscardReasonDeclined -> say("Не хотят говорить", "Declined")
                    is TdApi.CallDiscardReasonMissed -> say("Никто не ответил", "No answer")
                    is TdApi.CallDiscardReasonDisconnected -> say("Связь оборвалась", "The connection was lost")
                    else -> it.end
                })
            }
            is TdApi.CallStateError -> live?.let { close(it, TdError(state.error.code, state.error.message).human) }
        }
    }

    private fun connect(call: TdApi.Call, ready: TdApi.CallStateReady) {
        val on = line
        now.update { it?.takeIf { live -> !live.over }?.copy(stage = Live.Stage.Connecting, emojis = ready.emojis.toList()) ?: it }
        work {
            if (running == call.id.toLong() || now.value?.over != false) return@work
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                now.value?.let { close(it, say("Телефон не дал микрофон", "The phone did not give the microphone")) }
                Td.call(on) { TdApi.DiscardCall(call.id, true, "", 0, false, 0) }
                return@work
            }
            context.getSystemService(AudioManager::class.java).run {
                mode = AudioManager.MODE_IN_COMMUNICATION
                // Another app may have left it switched off.
                if (isMicrophoneMute) isMicrophoneMute = false
            }
            speaker(now.value?.loud == true)

            val engine = NTgCalls().also { this.engine = it }
            running = call.id.toLong()
            engine.onSignalingData { _, data -> Td.scope.launch(order) { Td.call(on) { TdApi.SendCallSignalingData(call.id, data) } } }
            engine.onConnectionChange { _, info ->
                when (info.state) {
                    ConnectionState.CONNECTED -> now.update {
                        if (it == null || it.over) it else it.copy(stage = Live.Stage.Talking, since = if (it.since == 0L) System.currentTimeMillis() else it.since)
                    }
                    ConnectionState.CONNECTING -> now.update { if (it?.stage == Live.Stage.Talking) it.copy(stage = Live.Stage.Weak) else it }
                    ConnectionState.FAILED, ConnectionState.TIMEOUT -> now.value?.takeIf { !it.over }?.let { live ->
                        close(live, say("Связь оборвалась", "The connection was lost"))
                        Td.scope.launch { Td.call(on) { TdApi.DiscardCall(call.id, true, "", 0, false, call.id.toLong()) } }
                    }
                    else -> Unit
                }
            }
            engine.createP2pCall(running)
            // The engine only carries the sound, the microphone and the speaker belong to Wire.
            val own = AudioDescription(MediaSource.EXTERNAL, Wire.RATE, 1, "", false)
            val id = running
            val wire = Wire { frame -> engine.sendExternalFrame(id, StreamDevice.MICROPHONE, frame, FrameData(0, VideoRotation.VIDEO_ROTATION_0, 0, 0)) }
            engine.onFrames { _, mode, device, frames ->
                if (mode == StreamMode.PLAYBACK && device == StreamDevice.MICROPHONE) Wire.mix(frames.map { it.data })?.let(wire::hear)
            }
            engine.setStreamSources(id, StreamMode.CAPTURE, MediaDescription(own, null, null, null))
            engine.setStreamSources(id, StreamMode.PLAYBACK, MediaDescription(own, null, null, null))
            engine.skipExchange(running, ready.encryptionKey, call.isOutgoing)
            // Straight between the phones only if both allow it: otherwise the other side would learn the address.
            engine.connectP2p(running, ready.servers.map(::server), ready.protocol.libraryVersions.toList(), ready.allowP2p && Prefs.callsDirect, parameters(ready.customParameters))
            while (early.isNotEmpty()) early.removeFirst().let { data -> runCatching { engine.sendSignalingData(running, data) }.onFailure { Log.w("Calls", "packet", it) } }
            if (now.value?.muted == true) engine.mute(running)
            wire.muted = now.value?.muted == true
            this.wire.value = wire
            wire.start()
            Td.scope.launch {
                delay(PATIENCE)
                val live = now.value ?: return@launch
                if (live.id != call.id || live.slot != on?.slot || live.stage != Live.Stage.Connecting) return@launch
                close(live, say("Телефоны не нашли друг друга, позвони ещё раз", "The phones did not find each other, call again"))
                Td.call(on) { TdApi.DiscardCall(call.id, true, "", 0, false, call.id.toLong()) }
            }
        }
    }

    /** Telegram often sends nothing here, and the engine takes an empty text for broken JSON and gives up the call. */
    internal fun parameters(from: String?): String = from?.trim()?.takeIf { it.startsWith("{") && it.endsWith("}") } ?: "{}"

    private fun server(from: TdApi.CallServer): RTCServer = when (val type = from.type) {
        is TdApi.CallServerTypeTelegramReflector -> RTCServer(from.id, from.ipAddress, from.ipv6Address, from.port, null, null, true, false, type.isTcp, type.peerTag)
        is TdApi.CallServerTypeWebrtc -> RTCServer(from.id, from.ipAddress, from.ipv6Address, from.port, type.username, type.password, type.supportsTurn, type.supportsStun && Prefs.callsDirect, false, null)
        else -> error("unknown server")
    }

    private fun close(live: Live, why: String) {
        if (now.value?.over == true) return
        now.value = live.copy(stage = Live.Stage.Over, end = why)
        work {
            val old = engine
            engine = null
            early.clear()
            val id = running
            running = 0
            wire.value?.stop()
            wire.value = null
            runCatching { old?.stop(id) }
            context.getSystemService(AudioManager::class.java).run {
                clearCommunicationDevice()
                mode = AudioManager.MODE_NORMAL
            }
        }
        service(false)
        Td.scope.launch {
            delay(1800)
            now.update { if (it?.id == live.id && it.over) null else it }
        }
    }

    private fun service(on: Boolean) {
        val intent = Intent(context, CallService::class.java)
        runCatching { if (on) ContextCompat.startForegroundService(context, intent) else context.stopService(intent) }
            .onFailure {
                // Android did not let an app in the background start the service: the bell rings without it.
                Log.w("Calls", "service", it)
                now.value?.takeIf { live -> on && !live.over }?.let { live -> CallService.ring(context, live) }
            }
        if (!on) CallService.quiet(context)
    }
}
