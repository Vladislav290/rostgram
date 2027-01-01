package io.github.rostgram.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.util.TreeMap

/** A message as it stands among the others. */
@Immutable
data class Bubble(
    val message: TdApi.Message,
    /** Grows when something inside the message changes: TDLib's own objects are not compared. */
    val version: Int,
    /** The one above is from the same person and close in time. */
    val joinsAbove: Boolean,
    val joinsBelow: Boolean,
    /** The day starts with this message. */
    val day: Boolean,
    val read: Boolean,
    val gone: Boolean,
) {
    val id get() = message.id
}

/** An open chat: its messages, new ones and old ones. */
class Talk(val chat: Long) {
    private val all = TreeMap<Long, TdApi.Message>(reverseOrder())
    private val versions = HashMap<Long, Int>()
    private val gone = HashSet<Long>()
    private val loading = Mutex()

    /** From the newest to the oldest. */
    val bubbles = MutableStateFlow<List<Bubble>>(emptyList())
    val ready = MutableStateFlow(false)

    /** False after a jump into the past, while there are newer messages that are not loaded. */
    val atEnd = MutableStateFlow(true)
    val pinned = MutableStateFlow<TdApi.Message?>(null)

    @Volatile
    private var oldest = false
    private val listener = ::take

    fun open() {
        open += this
        pretend?.let { messages ->
            synchronized(all) {
                messages(chat).forEach(::put)
                publish()
            }
            ready.value = true
            return
        }
        Td.scope.launch {
            Td.call { TdApi.OpenChat(chat) }
            older()
            ready.value = true
            pinned.value = Td.call { TdApi.GetChatPinnedMessage(chat) }
        }
    }

    fun close() {
        open -= this
        Td.scope.launch { Td.call { TdApi.CloseChat(chat) } }
    }

    private fun take(update: TdApi.Update) {
        synchronized(all) {
            when (update) {
                is TdApi.UpdateNewMessage -> if (update.message.chatId == chat && atEnd.value) put(update.message) else return
                is TdApi.UpdateMessageSendSucceeded -> if (update.message.chatId == chat) swap(update.oldMessageId, update.message) else return
                is TdApi.UpdateMessageSendFailed -> if (update.message.chatId == chat) {
                    swap(update.oldMessageId, update.message)
                    Td.troubles.tryEmit(TdError(update.error.code, update.error.message).human)
                } else return
                is TdApi.UpdateMessageContent -> change(update.chatId, update.messageId) { content = update.newContent } || return
                is TdApi.UpdateMessageEdited -> change(update.chatId, update.messageId) {
                    editDate = update.editDate
                    replyMarkup = update.replyMarkup
                } || return
                is TdApi.UpdateMessageInteractionInfo -> change(update.chatId, update.messageId) { interactionInfo = update.interactionInfo } || return
                is TdApi.UpdateMessageIsPinned -> {
                    change(update.chatId, update.messageId) { isPinned = update.isPinned }
                    if (update.chatId == chat) Td.scope.launch { pinned.value = Td.call { TdApi.GetChatPinnedMessage(chat) } }
                }
                is TdApi.UpdateMessageContentOpened -> change(update.chatId, update.messageId) {
                    (content as? TdApi.MessageVoiceNote)?.isListened = true
                    (content as? TdApi.MessageVideoNote)?.isViewed = true
                } || return
                is TdApi.UpdateDeleteMessages -> {
                    if (update.chatId != chat || !update.isPermanent || update.fromCache) return
                    for (id in update.messageIds) if (all.containsKey(id)) gone += id
                    // They fall apart first and are taken out after that.
                    Td.scope.launch {
                        delay(320)
                        synchronized(all) {
                            for (id in update.messageIds) if (gone.remove(id)) all.remove(id)
                            publish()
                        }
                    }
                }
                is TdApi.UpdateChatReadOutbox -> if (update.chatId != chat) return
                else -> return
            }
            publish()
        }
    }

    private fun put(message: TdApi.Message) {
        all[message.id] = message
        if (pretend == null) Files.ahead(message)
        versions.merge(message.id, 1, Int::plus)
    }

    private fun swap(old: Long, message: TdApi.Message) {
        all.remove(old)
        versions.remove(old)
        put(message)
    }

    private inline fun change(where: Long, id: Long, what: TdApi.Message.() -> Unit): Boolean {
        if (where != chat) return false
        val message = all[id] ?: return false
        message.what()
        versions.merge(id, 1, Int::plus)
        return true
    }

    /** Draws everything again, for example after a phrase was typed in. */
    fun refresh() = synchronized(all) {
        for (id in all.keys) versions.merge(id, 1, Int::plus)
        publish()
    }

    private fun publish() {
        val readTill = Store.chats[chat]?.lastReadOutboxMessageId ?: 0L
        val list = all.values.toList()
        bubbles.value = List(list.size) { i ->
            val message = list[i]
            val above = list.getOrNull(i + 1)
            val below = list.getOrNull(i - 1)
            Bubble(
                message = message,
                version = versions[message.id] ?: 0,
                joinsAbove = above != null && joins(above, message),
                joinsBelow = below != null && joins(message, below),
                day = above == null || !Words.sameDay(above.date, message.date),
                read = message.id <= readTill,
                gone = message.id in gone,
            )
        }
    }

    private fun joins(a: TdApi.Message, b: TdApi.Message): Boolean =
        !Words.service(a.content) && !Words.service(b.content) && a.isOutgoing == b.isOutgoing && who(a) == who(b) &&
            b.date - a.date < 600 && Words.sameDay(a.date, b.date)

    private fun who(message: TdApi.Message) = when (val sender = message.senderId) {
        is TdApi.MessageSenderUser -> sender.userId
        is TdApi.MessageSenderChat -> sender.chatId
        else -> 0L
    }

    /** The next part of the past. TDLib gives what it has at once, so the first answers can be very short. */
    suspend fun older() = loading.withLock {
        if (oldest) return@withLock
        var got = 0
        while (got < 30) {
            val from = synchronized(all) { all.lastEntry()?.key ?: 0L }
            val part = Td.call { TdApi.GetChatHistory(chat, from, 0, 50, false) } ?: break
            val fresh = synchronized(all) {
                val new = part.messages.filter { it != null && !all.containsKey(it.id) }
                new.forEach(::put)
                if (new.isNotEmpty()) publish()
                new.size
            }
            if (fresh == 0) {
                oldest = true
                break
            }
            got += fresh
        }
    }

    /** The next part towards today, after a jump into the past. */
    suspend fun newer() = loading.withLock {
        if (atEnd.value) return@withLock
        val from = synchronized(all) { all.firstEntry()?.key ?: 0L }
        val part = Td.call { TdApi.GetChatHistory(chat, from, -40, 41, false) } ?: return@withLock
        synchronized(all) {
            val new = part.messages.filter { it != null && !all.containsKey(it.id) }
            new.forEach(::put)
            val last = Store.chats[chat]?.lastMessage?.id ?: 0L
            if (new.isEmpty() || all.containsKey(last)) atEnd.value = true
            publish()
        }
    }

    /** Makes sure that a message is loaded. False if it does not exist any more. */
    suspend fun reach(id: Long): Boolean {
        if (synchronized(all) { all.containsKey(id) }) return true
        return loading.withLock {
            val part = Td.call { TdApi.GetChatHistory(chat, id, -20, 45, false) }?.messages.orEmpty().filterNotNull()
            if (part.none { it.id == id }) return@withLock false
            synchronized(all) {
                all.clear()
                part.forEach(::put)
                oldest = false
                atEnd.value = all.containsKey(Store.chats[chat]?.lastMessage?.id ?: 0L)
                publish()
            }
            true
        }
    }

    /** Back to the newest messages. */
    suspend fun toEnd() {
        if (atEnd.value) return
        loading.withLock {
            synchronized(all) {
                all.clear()
                oldest = false
                atEnd.value = true
            }
        }
        older()
    }

    /** Tells the other side that the messages were read, unless the person hides it. */
    fun seen(ids: List<Long>, force: Boolean = false) {
        if (ids.isEmpty()) return
        if (Prefs.ghost && !force) {
            // Nobody hears of it, but the person has seen everything down to the newest one.
            val newest = synchronized(all) { all.values.firstOrNull { !it.isOutgoing }?.id }
            if (atEnd.value && newest in ids) {
                Peeked.all(chat, Store.chats[chat]?.unreadCount ?: 0)
                io.github.rostgram.phone.Notes.hush(chat)
            }
            return
        }
        Td.scope.launch { Td.call { TdApi.ViewMessages(chat, ids.toLongArray(), TdApi.MessageSourceChatHistory(), false) } }
    }

    companion object {
        /** For the pictures made by the tests: messages without a server. */
        internal var pretend: ((Long) -> List<TdApi.Message>)? = null

        private val open = java.util.concurrent.CopyOnWriteArrayList<Talk>()

        fun start() = Td.listen { update -> for (talk in open) talk.listener(update) }

        /** Notifications of the chat on the screen are not needed. */
        fun isOpen(chat: Long) = open.any { it.chat == chat }
    }
}
