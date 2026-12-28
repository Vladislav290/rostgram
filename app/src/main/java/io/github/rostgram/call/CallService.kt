package io.github.rostgram.call

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import io.github.rostgram.Screen
import io.github.rostgram.R
import io.github.rostgram.core.Store
import io.github.rostgram.core.say
import io.github.rostgram.phone.Notes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps a call alive when the app is not on the screen, rings and shows the buttons. */
class CallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var near: PowerManager.WakeLock? = null
    private var follower: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val live = Calls.now.value
        // The system wants the notification even if the call has already ended.
        show(live)
        if (live == null || live.over) {
            stopSelf()
            return START_NOT_STICKY
        }
        follower?.cancel()
        follower = scope.launch {
            Calls.now.collect { now ->
                if (now == null || now.over) {
                    silence()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    show(now)
                    if (!now.outgoing && now.stage == Live.Stage.Ringing) ring() else silence()
                    if (now.stage != Live.Stage.Ringing || now.outgoing) hold(!now.loud)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun show(live: Live?) {
        val ringing = live != null && !live.outgoing && live.stage == Live.Stage.Ringing
        val notification = note(this, live)
        val microphone = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && !ringing
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or if (microphone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            startForeground(NOTE, notification, type)
        } catch (_: SecurityException) {
            // The microphone is not given to an app in the background: it will be after the person opens it.
            startForeground(NOTE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        }
    }

    private fun ring() = Bell.ring(this)

    private fun silence() = Bell.silence(this)

    /** The screen goes dark at the ear. */
    private fun hold(on: Boolean) {
        val power = getSystemService(PowerManager::class.java)
        if (on && near == null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            near = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "rostgram:call").apply { acquire(4 * 3_600_000L) }
        } else if (!on) {
            near?.takeIf { it.isHeld }?.release()
            near = null
        }
    }

    override fun onDestroy() {
        silence()
        hold(false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTE = 7

        /** When the service may not start: a notification that opens the call over everything. */
        fun ring(context: Context, live: Live) {
            context.getSystemService(NotificationManager::class.java).notify(NOTE, note(context, live))
            if (!live.outgoing && live.stage == Live.Stage.Ringing) Bell.ring(context)
        }

        fun quiet(context: Context) {
            Bell.silence(context)
            context.getSystemService(NotificationManager::class.java).cancel(NOTE)
        }

        private fun note(context: Context, live: Live?): Notification {
            val ringing = live != null && !live.outgoing && live.stage == Live.Stage.Ringing
            val name = live?.let { it.name.ifEmpty { Store.name(Store.users[it.user]) } }.orEmpty().ifEmpty { "RostGram" }
            val person = Person.Builder().setName(name).setImportant(true).build()
            val screen = PendingIntent.getActivity(context, 1, Intent(context, Screen::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            val hang = PendingIntent.getBroadcast(context, 3, Intent(CallButtons.HANG).setClass(context, CallButtons::class.java), PendingIntent.FLAG_IMMUTABLE)
            // The answer opens the app: only there the microphone can be asked for.
            val answer = PendingIntent.getActivity(context, 2, Intent(context, Screen::class.java).setAction(Screen.ANSWER).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(context, if (ringing) Notes.RING else Notes.TALK)
                .setSmallIcon(R.drawable.ic_note)
                .setContentIntent(screen)
                .setContentText(if (ringing) say("Входящий звонок", "Incoming call") else say("Идёт звонок", "Ongoing call"))
                .setStyle(if (ringing) Notification.CallStyle.forIncomingCall(person, hang, answer) else Notification.CallStyle.forOngoingCall(person, hang))
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .apply {
                    // Without a service Android shows such a notification only if it can open the screen.
                    setFullScreenIntent(screen, ringing)
                    live?.since?.takeIf { it > 0 }?.let { setWhen(it).setUsesChronometer(true).setShowWhen(true) }
                }
                .build()
        }
    }
}

/** The ringtone of the phone and its vibration. */
private object Bell {
    private var player: MediaPlayer? = null

    @Synchronized
    fun ring(context: Context) {
        if (player != null) return
        player = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
            isLooping = true
            runCatching {
                setDataSource(context, RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE))
                prepare()
                start()
            }
        }
        context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 500, 300, 500, 1100), 0),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build(),
        )
    }

    @Synchronized
    fun silence(context: Context) {
        val old = player ?: return
        player = null
        context.getSystemService(VibratorManager::class.java).defaultVibrator.cancel()
        runCatching { old.stop() }
        old.release()
    }
}
class CallButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == HANG) Calls.hang()
    }

    companion object {
        const val HANG = "io.github.rostgram.HANG"
    }
}
