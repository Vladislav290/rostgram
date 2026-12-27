package io.github.rostgram.call

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.pytgcalls.ConnectionState
import io.github.pytgcalls.NTgCalls
import io.github.pytgcalls.media.AudioDescription
import io.github.pytgcalls.media.MediaDescription
import io.github.pytgcalls.media.MediaSource
import io.github.pytgcalls.media.StreamMode
import io.github.pytgcalls.p2p.RTCServer
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import io.github.rostgram.core.say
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
) {
    enum class Stage { Calling, Ringing, Keys, Connecting, Talking, Weak, Over }

    val over get() = stage == Stage.Over
}

/** Voice calls. Telegram connects the two phones, the sound is carried by tgcalls and encrypted with the key of the call. */
object Calls {
    val now = MutableStateFlow<Live?>(null)

    private lateinit var context: Context
    private var engine: NTgCalls? = null
    private var running = 0L
    private val early = ArrayDeque<ByteArray>()

    // The engine waits for the network inside its functions.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "calls") }.asCoroutineDispatcher()

    fun open(context: Context) {
        this.context = context.applicationContext
        Td.listen(::take)
    }

    private fun work(block: suspend () -> Unit) = Td.scope.launch(thread) {
        try {
            block()
        } catch (error: Exception) {
            Log.e("Calls", "failed", error)
            val live = now.value ?: return@launch
            close(live, say("Звонок сорвался", "The call failed"))
            Td.call { TdApi.DiscardCall(live.id, true, "", 0, false, 0) }
        } catch (error: UnsatisfiedLinkError) {
            Log.e("Calls", "no engine", error)
            now.value?.let { close(it, say("Звонки на этом телефоне не работают", "Calls do not work on this phone")) }
        }
    }

    /** With Tor on a call would show the address of the phone, so it needs a separate permission. */
    fun allowed(): Boolean = !Prefs.tor || Prefs.callsPastTor

    private fun protocol(): TdApi.CallProtocol {
        val own = NTgCalls.getProtocol()
        return TdApi.CallProtocol(own.udp_p2p && Prefs.callsDirect, own.udp_reflector, own.min_layer, own.max_layer, own.library_versions.toTypedArray())
    }

    fun call(user: Long) {
        if (now.value?.over == false) return
        if (!allowed()) {
            Td.troubles.tryEmit(say("Tor включён, звонки закрыты. Их можно разрешить в настройках Tor", "Tor is on, calls are closed. You can allow them in the Tor settings"))
            return
        }
        now.value = Live(0, user, true, Live.Stage.Calling)
        work {
            ContextUtils.initialize(context)
            try {
                val id = Td.ask(TdApi.CreateCall(user, protocol(), false)).id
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
            Td.ask(TdApi.AcceptCall(live.id, protocol()))
        }
    }

    fun hang() {
        val live = now.value ?: return
        if (live.over) {
            now.value = null
            return
        }
        val seconds = if (live.since > 0) ((System.currentTimeMillis() - live.since) / 1000).toInt() else 0
        close(live, "")
        Td.act { if (live.id != 0) Td.ask(TdApi.DiscardCall(live.id, false, "", seconds, false, running)) }
    }

    fun mute() {
        val muted = !(now.value ?: return).muted
        now.update { it?.copy(muted = muted) }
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

    private fun take(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateCall -> state(update.call)
            is TdApi.UpdateNewCallSignalingData -> work {
                val engine = engine
                if (engine != null && running == update.callId.toLong()) engine.sendSignalingData(running, update.data) else early += update.data
            }
        }
    }

    private fun state(call: TdApi.Call) {
        val live = now.value
        if (live != null && !live.over && live.id != 0 && live.id != call.id) {
            // Already talking: the second one hears that the line is busy.
            if (call.state is TdApi.CallStatePending && !call.isOutgoing) Td.scope.launch { Td.call { TdApi.DiscardCall(call.id, false, "", 0, false, 0) } }
            return
        }
        when (val state = call.state) {
            is TdApi.CallStatePending -> if (call.isOutgoing) {
                now.update { it?.copy(id = call.id, stage = if (state.isReceived) Live.Stage.Ringing else Live.Stage.Calling) }
            } else if (live?.id != call.id || live.over) {
                if (!allowed()) return
                now.value = Live(call.id, call.userId, false, Live.Stage.Ringing)
                service(true)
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
        now.update { it?.copy(stage = Live.Stage.Connecting, emojis = ready.emojis.toList()) }
        work {
            if (running == call.id.toLong()) return@work
            context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_COMMUNICATION
            speaker(now.value?.loud == true)

            val engine = NTgCalls().also { this.engine = it }
            running = call.id.toLong()
            engine.onSignalingData { _, data -> Td.scope.launch { Td.call { TdApi.SendCallSignalingData(call.id, data) } } }
            engine.onConnectionChange { _, info ->
                when (info.state) {
                    ConnectionState.CONNECTED -> now.update {
                        if (it == null || it.over) it else it.copy(stage = Live.Stage.Talking, since = if (it.since == 0L) System.currentTimeMillis() else it.since)
                    }
                    ConnectionState.CONNECTING -> now.update { if (it?.stage == Live.Stage.Talking) it.copy(stage = Live.Stage.Weak) else it }
                    ConnectionState.FAILED, ConnectionState.TIMEOUT -> now.value?.takeIf { !it.over }?.let { live ->
                        close(live, say("Связь оборвалась", "The connection was lost"))
                        Td.scope.launch { Td.call { TdApi.DiscardCall(call.id, true, "", 0, false, running) } }
                    }
                    else -> Unit
                }
            }
            engine.createP2pCall(running)
            val devices = NTgCalls.getMediaDevices()
            fun device(name: String) = AudioDescription(MediaSource.DEVICE, 48000, 2, name, false)
            engine.setStreamSources(running, StreamMode.CAPTURE, MediaDescription(device(devices.microphone.first().metadata), null, null, null))
            engine.setStreamSources(running, StreamMode.PLAYBACK, MediaDescription(device(devices.speaker.first().metadata), null, null, null))
            engine.skipExchange(running, ready.encryptionKey, call.isOutgoing)
            // Straight between the phones only if both allow it: otherwise the other side would learn the address.
            engine.connectP2p(running, ready.servers.map(::server), ready.protocol.libraryVersions.toList(), ready.allowP2p && Prefs.callsDirect, ready.customParameters)
            while (early.isNotEmpty()) engine.sendSignalingData(running, early.removeFirst())
            if (now.value?.muted == true) engine.mute(running)
        }
    }

    private fun server(from: TdApi.CallServer): RTCServer = when (val type = from.type) {
        is TdApi.CallServerTypeTelegramReflector -> RTCServer(from.id, from.ipAddress, from.ipv6Address, from.port, null, null, true, false, type.isTcp, type.peerTag)
        is TdApi.CallServerTypeWebrtc -> RTCServer(from.id, from.ipAddress, from.ipv6Address, from.port, type.username, type.password, type.supportsTurn, type.supportsStun, false, null)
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
