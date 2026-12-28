package io.github.rostgram.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.IBinder
import androidx.core.content.ContextCompat
import io.github.rostgram.Screen
import io.github.rostgram.R
import io.github.rostgram.core.Line
import io.github.rostgram.core.Locks
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Send
import io.github.rostgram.core.Store
import io.github.rostgram.core.Talk
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap

/** Notifications about messages. TDLib decides what deserves one, here it is only drawn. */
object Notes {
    const val CHATS = "chats"
    const val QUIET = "quiet"
    const val RING = "ring"
    const val TALK = "talk"
    const val KEEP = "keep"
    const val REPLY = "reply"
    const val CHAT = "chat"
    const val GROUP = "group"
    const val ACCOUNT = "account"

    private lateinit var context: Context
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val groups = ConcurrentHashMap<Int, TreeMap<Int, TdApi.Notification>>()

    /** The app is on the screen. */
    @Volatile
    var visible = false

    fun open(context: Context) {
        this.context = context.applicationContext
        fun channel(id: String, name: String, importance: Int, change: NotificationChannel.() -> Unit = {}) =
            NotificationChannel(id, name, importance).apply(change)
        manager.createNotificationChannels(listOf(
            channel(CHATS, say("Сообщения", "Messages"), NotificationManager.IMPORTANCE_HIGH),
            channel(QUIET, say("Тихие сообщения", "Silent messages"), NotificationManager.IMPORTANCE_LOW),
            // The sound is played by the call itself, so that it stops at once.
            channel(RING, say("Входящие звонки", "Incoming calls"), NotificationManager.IMPORTANCE_HIGH) { setSound(null, null); enableVibration(false) },
            channel(TALK, say("Идущий звонок", "Ongoing call"), NotificationManager.IMPORTANCE_LOW),
            channel(KEEP, say("Связь в фоне", "Background connection"), NotificationManager.IMPORTANCE_MIN) { setShowBadge(false) },
        ))
        Td.listen(::take)
        Td.listenAll { line, update -> if (line !== Td.active) aside(line, update) }
    }

    /** Texts stay out of notifications, also on a phone with root. */
    private val quiet get() = Prefs.hideNotifications || Prefs.lock || io.github.rostgram.core.Guard.unsafe

    private val places = ConcurrentHashMap<Long, Int>()

    /** The chat was looked at in ghost mode: its notification has done its work. */
    fun hush(chat: Long) {
        val id = places[chat] ?: return
        val last = groups[id]?.lastKey() ?: return
        Td.scope.launch { Td.call { TdApi.RemoveNotificationGroup(id, last) } }
    }

    private fun take(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateActiveNotifications -> for (group in update.groups) {
                if (group.type is TdApi.NotificationGroupTypeCalls) continue
                groups[group.id] = TreeMap(group.notifications.associateBy { it.id })
            }
            is TdApi.UpdateNotificationGroup -> {
                if (update.type is TdApi.NotificationGroupTypeCalls) return
                val all = groups.getOrPut(update.notificationGroupId) { TreeMap() }
                update.removedNotificationIds.forEach(all::remove)
                update.addedNotifications.forEach { all[it.id] = it }
                if (update.totalCount == 0 || all.isEmpty()) {
                    groups.remove(update.notificationGroupId)
                    manager.cancel(TAG, update.notificationGroupId)
                } else {
                    places[update.chatId] = update.notificationGroupId
                    val loud = update.notificationSoundId != 0L && update.addedNotifications.any { !it.isSilent }
                    draw(update.notificationGroupId, update.chatId, all.values.toList(), loud && update.addedNotifications.isNotEmpty())
                }
            }
            is TdApi.UpdateAuthorizationState -> if (update.authorizationState is TdApi.AuthorizationStateClosed) {
                groups.keys.forEach { manager.cancel(TAG, it) }
                groups.clear()
                places.clear()
            }
        }
    }

    /** Accounts that are not on the screen: their chats are not kept in the memory, so the name is asked for. */
    private fun aside(line: Line, update: TdApi.Update) {
        val tag = "$TAG${line.slot}"
        if ((update as? TdApi.UpdateAuthorizationState)?.authorizationState is TdApi.AuthorizationStateClosed) {
            manager.activeNotifications.filter { it.tag == tag }.forEach { manager.cancel(tag, it.id) }
            return
        }
        if (update !is TdApi.UpdateNotificationGroup || update.type is TdApi.NotificationGroupTypeCalls) return
        val id = update.notificationGroupId
        if (update.totalCount == 0) return manager.cancel(tag, id)
        val last = update.addedNotifications.lastOrNull() ?: return
        Td.scope.launch {
            val chat = Td.call(line) { TdApi.GetChat(update.chatId) } ?: return@launch
            val closed = quiet
            val message = (last.type as? TdApi.NotificationTypeNewMessage)?.message
            val text = if (closed || message == null || chat.type is TdApi.ChatTypeSecret) say("Новое сообщение", "New message") else Words.preview(message)
            val open = Intent(context, Screen::class.java).setAction("chat.${line.slot}.${update.chatId}").putExtra(CHAT, update.chatId).putExtra(ACCOUNT, line.slot).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val loud = update.notificationSoundId != 0L && !last.isSilent
            val note = Notification.Builder(context, if (loud) CHATS else QUIET)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle(if (closed) "RostGram" else chat.title)
                .setContentText(text)
                .setSubText(line.face.value?.name.takeIf { !closed })
                .setNumber(update.totalCount)
                .setWhen(last.date * 1000L).setShowWhen(true)
                .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build()
            runCatching { manager.notify(tag, id, note) }
        }
    }

    private fun draw(id: Int, chatId: Long, all: List<TdApi.Notification>, loud: Boolean) {
        if (visible && Talk.isOpen(chatId)) return
        val chat = Store.chats[chatId] ?: return
        val secret = chat.type is TdApi.ChatTypeSecret
        val hidden = quiet || secret || Locks.has(chatId)
        val group = chat.type is TdApi.ChatTypeBasicGroup || chat.type is TdApi.ChatTypeSupergroup
        val title = if (quiet) "RostGram" else Store.title(chat)
        val photo = chat.photo?.small?.local?.takeIf { it.isDownloadingCompleted && !hidden }?.path?.let(BitmapFactory::decodeFile)?.let(::round)

        val style = Notification.MessagingStyle(Person.Builder().setName(say("Ты", "You")).build())
        if (group) style.setConversationTitle(title).isGroupConversation = true
        for (one in all.takeLast(8)) {
            val message = (one.type as? TdApi.NotificationTypeNewMessage)?.message
            val text = when {
                hidden -> say("Новое сообщение", "New message")
                message != null -> Words.preview(message)
                one.type is TdApi.NotificationTypeNewSecretChat -> say("Новый секретный чат", "A new secret chat")
                else -> say("Новое сообщение", "New message")
            }
            val name = if (group && !hidden && message != null) Store.name(message.senderId) else title
            style.addMessage(text, one.date * 1000L, Person.Builder().setName(name.ifEmpty { title }).apply { photo?.let { setIcon(Icon.createWithBitmap(it)) } }.build())
        }
        val open = Intent(context, Screen::class.java).setAction("chat.$chatId").putExtra(CHAT, chatId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val note = Notification.Builder(context, if (loud) CHATS else QUIET)
            .setSmallIcon(R.drawable.ic_note)
            .setStyle(style)
            .setLargeIcon(photo)
            .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(!loud)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        // Whatever is typed into a notification passes through the system, so not for secret chats.
        if (!hidden && Store.writable(chat)) {
            val press = PendingIntent.getBroadcast(context, id, Intent(context, NoteButtons::class.java).setAction("reply.$chatId").putExtra(CHAT, chatId).putExtra(GROUP, id), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            note.addAction(
                Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_note), say("Ответить", "Reply"), press)
                    .addRemoteInput(RemoteInput.Builder(REPLY).setLabel(say("Ответ", "Answer")).build()).build(),
            )
        }
        runCatching { manager.notify(TAG, id, note.build()) }
    }

    private fun round(source: android.graphics.Bitmap): android.graphics.Bitmap {
        val size = minOf(source.width, source.height)
        val result = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.BitmapShader(source, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        android.graphics.Canvas(result).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return result
    }

    private const val TAG = "chats"
}

class NoteButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notes.REPLY)?.toString()?.trim().orEmpty()
        val chat = intent.getLongExtra(Notes.CHAT, 0)
        if (text.isEmpty() || chat == 0L) return
        val waiting = goAsync()
        Td.act {
            try {
                Send.text(chat, text)
                Store.chats[chat]?.lastMessage?.id?.let { last -> if (!Prefs.ghost) Td.call { TdApi.ViewMessages(chat, longArrayOf(last), TdApi.MessageSourceNotification(), true) } }
            } finally {
                context.getSystemService(NotificationManager::class.java).cancel("chats", intent.getIntExtra(Notes.GROUP, 0))
                waiting.finish()
            }
        }
    }
}

/** There are no push messages through Google here: the app itself stays connected, if the person wants that. */
class KeepService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 5, Intent(this, Screen::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, Notes.KEEP)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(say("RostGram на связи", "RostGram is connected"))
            .setContentText(say("Это уведомление можно скрыть, связь останется", "You can hide this notification, the connection stays"))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        return START_STICKY
    }

    companion object {
        private const val NOTE = 6

        fun follow(context: Context) {
            val intent = Intent(context, KeepService::class.java)
            // From the background the system can refuse: then it starts when the app is opened.
            runCatching {
                if (Background.now == Background.Always && Td.accounts.value.any { it.ready }) ContextCompat.startForegroundService(context, intent) else context.stopService(intent)
            }
        }
    }
}

/** After a restart of the phone or an update of the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Background.now != Background.Always || !Prefs.greeted) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, KeepService::class.java)) }
    }
}
