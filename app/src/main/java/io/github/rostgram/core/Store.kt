package io.github.rostgram.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap

/** One line of the list of chats, ready to be drawn. */
@Immutable
data class ChatRow(
    val id: Long,
    val title: String,
    val preview: String,
    val author: String,
    val draft: Boolean,
    val typing: String,
    val time: Int,
    val unread: Int,
    val mentions: Int,
    val marked: Boolean,
    val muted: Boolean,
    val pinned: Boolean,
    val secret: Boolean,
    val sealed: Boolean,
    val online: Boolean,
    val verified: Boolean,
    val outgoing: Boolean,
    val read: Boolean,
    val sending: Boolean,
    val photo: Int,
    val mini: ByteKey?,
    val color: Int,
    val order: Long,
)

/** Bytes that are compared by what is inside: a small picture from the server. */
@Immutable
class ByteKey(val data: ByteArray) {
    private val hash = data.contentHashCode()
    override fun hashCode() = hash
    override fun equals(other: Any?) = other is ByteKey && other.hash == hash && other.data.contentEquals(data)
}

@Immutable
data class Folder(val id: Int, val name: String) {
    val list: TdApi.ChatList
        get() = when (id) {
            MAIN -> TdApi.ChatListMain()
            ARCHIVE -> TdApi.ChatListArchive()
            else -> TdApi.ChatListFolder(id)
        }

    companion object {
        const val MAIN = 0
        const val ARCHIVE = -1
    }
}

fun TdApi.ChatList.key(): Int = when (this) {
    is TdApi.ChatListMain -> Folder.MAIN
    is TdApi.ChatListArchive -> Folder.ARCHIVE
    is TdApi.ChatListFolder -> chatFolderId
    else -> Int.MIN_VALUE
}

/**
 * What was read in ghost mode. The server and the other side do not hear of it, but the number at the chat has to go:
 * for each chat it is remembered how many of the unread messages the person has already seen.
 */
object Peeked {
    private val counts: ConcurrentHashMap<String, Int> by lazy {
        ConcurrentHashMap(Prefs.peeked.split(';').mapNotNull { one -> one.substringAfter('=', "").toIntOrNull()?.let { one.substringBefore('=') to it } }.toMap())
    }

    private fun key(chat: Long) = "${Td.active.slot}/$chat"
    private fun save() {
        Prefs.peeked = counts.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    fun left(chat: Long, unread: Int): Int = (unread - (counts[key(chat)] ?: 0)).coerceAtLeast(0)

    fun all(chat: Long, unread: Int) {
        if (unread <= 0 || counts.put(key(chat), unread) == unread) return
        save()
        Store.touch()
    }

    /** Some of them were really read, here or on another device. */
    fun trim(chat: Long, unread: Int) {
        val old = counts[key(chat)] ?: return
        if (unread >= old) return
        if (unread > 0) counts[key(chat)] = unread else counts.remove(key(chat))
        save()
    }

    /** The account is gone. */
    fun forget(slot: Int) {
        if (counts.keys.removeIf { it.startsWith("$slot/") }) save()
    }
}

/** Everything TDLib has told so far. It is written on TDLib's thread only and read from anywhere. */
object Store {
    val users = ConcurrentHashMap<Long, TdApi.User>()
    val chats = ConcurrentHashMap<Long, TdApi.Chat>()
    val supergroups = ConcurrentHashMap<Long, TdApi.Supergroup>()
    val basics = ConcurrentHashMap<Long, TdApi.BasicGroup>()
    val secrets = ConcurrentHashMap<Int, TdApi.SecretChat>()
    private val typing = ConcurrentHashMap<Long, ConcurrentHashMap<Long, Pair<TdApi.ChatAction, Long>>>()

    @Volatile
    var me = 0L
        private set

    val folders = MutableStateFlow(listOf(Folder(Folder.MAIN, "")))
    private val lists = ConcurrentHashMap<Int, MutableStateFlow<List<ChatRow>>>()
    private val loaded = ConcurrentHashMap<Int, Boolean>()

    /** Grows with each change of a person or a chat; the open screens look at it. */
    val pulse = MutableStateFlow(0)

    private val dirty = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        Td.listen(::take)
        Td.scope.launch {
            for (unit in dirty) {
                for ((folder, flow) in lists) flow.value = rows(folder)
                pulse.value++
                // Hundreds of updates come at once after the start: they are drawn together.
                delay(40)
            }
        }
        Td.scope.launch {
            while (true) {
                delay(3000)
                val now = System.currentTimeMillis()
                var changed = false
                for (people in typing.values) changed = people.values.removeIf { it.second < now } || changed
                if (changed) touch()
            }
        }
    }

    /** For the pictures made by the tests. */
    internal fun pretend(id: Long) {
        me = id
    }

    fun touch() {
        dirty.trySend(Unit)
    }

    fun list(folder: Int): StateFlow<List<ChatRow>> = lists.getOrPut(folder) { MutableStateFlow(rows(folder)) }

    /** Asks for the next part of a list; the chats themselves come as updates. */
    fun more(folder: Folder) {
        if (loaded.putIfAbsent(folder.id, true) != null) return
        Td.scope.launch {
            try {
                Td.ask(TdApi.LoadChats(folder.list, 40))
                loaded.remove(folder.id)
            } catch (error: TdError) {
                // 404 means that there is nothing more.
                if (error.code != 404) loaded.remove(folder.id)
            }
        }
    }

    private fun take(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> when (update.authorizationState) {
                is TdApi.AuthorizationStateReady -> Td.scope.launch {
                    me = Td.call { TdApi.GetMe() }?.id ?: 0L
                    more(Folder(Folder.MAIN, ""))
                    more(Folder(Folder.ARCHIVE, ""))
                    touch()
                }
                is TdApi.AuthorizationStateClosed -> clear()
            }
            is TdApi.UpdateOption -> if (update.name == "my_id") (update.value as? TdApi.OptionValueInteger)?.let { me = it.value }
            is TdApi.UpdateUser -> users[update.user.id] = update.user
            is TdApi.UpdateUserStatus -> users[update.userId]?.status = update.status
            is TdApi.UpdateSupergroup -> supergroups[update.supergroup.id] = update.supergroup
            is TdApi.UpdateBasicGroup -> basics[update.basicGroup.id] = update.basicGroup
            is TdApi.UpdateSecretChat -> secrets[update.secretChat.id] = update.secretChat
            is TdApi.UpdateNewChat -> chats[update.chat.id] = update.chat
            is TdApi.UpdateChatTitle -> chats[update.chatId]?.title = update.title
            is TdApi.UpdateChatPhoto -> chats[update.chatId]?.photo = update.photo
            is TdApi.UpdateChatPermissions -> chats[update.chatId]?.permissions = update.permissions
            is TdApi.UpdateChatLastMessage -> chats[update.chatId]?.let {
                it.lastMessage = update.lastMessage
                it.positions = update.positions
            }
            is TdApi.UpdateChatPosition -> chats[update.chatId]?.let { chat ->
                val key = update.position.list.key()
                chat.positions = chat.positions.filter { it.list.key() != key }.plus(update.position).filter { it.order != 0L }.toTypedArray()
            }
            is TdApi.UpdateChatReadInbox -> chats[update.chatId]?.let {
                it.lastReadInboxMessageId = update.lastReadInboxMessageId
                it.unreadCount = update.unreadCount
                Peeked.trim(update.chatId, update.unreadCount)
            }
            is TdApi.UpdateChatReadOutbox -> chats[update.chatId]?.lastReadOutboxMessageId = update.lastReadOutboxMessageId
            is TdApi.UpdateChatDraftMessage -> chats[update.chatId]?.let {
                it.draftMessage = update.draftMessage
                it.positions = update.positions
            }
            is TdApi.UpdateChatUnreadMentionCount -> chats[update.chatId]?.unreadMentionCount = update.unreadMentionCount
            is TdApi.UpdateMessageMentionRead -> chats[update.chatId]?.unreadMentionCount = update.unreadMentionCount
            is TdApi.UpdateChatNotificationSettings -> chats[update.chatId]?.notificationSettings = update.notificationSettings
            is TdApi.UpdateChatBlockList -> chats[update.chatId]?.blockList = update.blockList
            is TdApi.UpdateChatIsMarkedAsUnread -> chats[update.chatId]?.isMarkedAsUnread = update.isMarkedAsUnread
            is TdApi.UpdateChatMessageAutoDeleteTime -> chats[update.chatId]?.messageAutoDeleteTime = update.messageAutoDeleteTime
            is TdApi.UpdateChatHasProtectedContent -> chats[update.chatId]?.hasProtectedContent = update.hasProtectedContent
            is TdApi.UpdateMessageContent -> chats[update.chatId]?.lastMessage?.takeIf { it.id == update.messageId }?.content = update.newContent
            is TdApi.UpdateChatFolders -> {
                val own = update.chatFolders.map { Folder(it.id, it.name.text.text) }.toMutableList()
                own.add(update.mainChatListPosition.coerceIn(0, own.size), Folder(Folder.MAIN, ""))
                folders.value = own
            }
            is TdApi.UpdateChatAction -> {
                val who = (update.senderId as? TdApi.MessageSenderUser)?.userId ?: return
                val people = typing.getOrPut(update.chatId) { ConcurrentHashMap() }
                if (update.action is TdApi.ChatActionCancel) people.remove(who) else people[who] = update.action to System.currentTimeMillis() + 6000
            }
            is TdApi.UpdateNewMessage -> {
                (update.message.senderId as? TdApi.MessageSenderUser)?.let { typing[update.message.chatId]?.remove(it.userId) }
                // A picture from a friend is brought before the chat is opened.
                chats[update.message.chatId]?.let { if (!update.message.isOutgoing && person(it) != null && !muted(it)) Files.ahead(update.message, 2) }
            }
            else -> return
        }
        touch()
    }

    private fun clear() {
        me = 0
        users.clear()
        chats.clear()
        supergroups.clear()
        basics.clear()
        secrets.clear()
        typing.clear()
        loaded.clear()
        folders.value = listOf(Folder(Folder.MAIN, ""))
    }

    private fun rows(folder: Int): List<ChatRow> = chats.values.mapNotNull { chat ->
        val place = chat.positions.firstOrNull { it.list.key() == folder && it.order != 0L } ?: return@mapNotNull null
        row(chat, place.order, place.isPinned)
    }.sortedWith(compareByDescending<ChatRow> { it.order }.thenByDescending { it.id })

    fun row(chat: TdApi.Chat, order: Long = 0, pinned: Boolean = false): ChatRow {
        val last = chat.lastMessage
        val person = person(chat)
        val draft = (chat.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text.orEmpty()
        val group = chat.type is TdApi.ChatTypeBasicGroup || (chat.type as? TdApi.ChatTypeSupergroup)?.isChannel == false
        return ChatRow(
            id = chat.id,
            title = title(chat),
            preview = if (Locks.has(chat.id)) say("Чат закрыт", "The chat is locked") else draft.ifEmpty { last?.let(Words::preview).orEmpty() },
            author = if (draft.isEmpty() && group && last != null && !Words.service(last.content)) {
                if (last.isOutgoing) say("Ты", "You") else name(last.senderId).substringBefore(' ')
            } else "",
            draft = draft.isNotEmpty() && !Locks.has(chat.id),
            typing = action(chat.id, group),
            time = last?.date ?: 0,
            unread = Peeked.left(chat.id, chat.unreadCount),
            mentions = chat.unreadMentionCount,
            marked = chat.isMarkedAsUnread,
            muted = muted(chat),
            pinned = pinned,
            secret = chat.type is TdApi.ChatTypeSecret,
            sealed = Phrases.entry(chat.id) != null,
            online = person?.status is TdApi.UserStatusOnline && person.type !is TdApi.UserTypeBot && person.id != me,
            verified = (person?.verificationStatus ?: (chat.type as? TdApi.ChatTypeSupergroup)?.let { supergroups[it.supergroupId]?.verificationStatus })?.isVerified == true,
            outgoing = last?.isOutgoing == true && person?.id != me,
            read = last != null && last.id <= chat.lastReadOutboxMessageId,
            sending = last?.sendingState != null,
            photo = chat.photo?.small?.id ?: 0,
            mini = chat.photo?.minithumbnail?.data?.let(::ByteKey),
            color = chat.accentColorId,
            order = order,
        )
    }

    fun muted(chat: TdApi.Chat): Boolean = !chat.notificationSettings.useDefaultMuteFor && chat.notificationSettings.muteFor > 0

    /** The other person of a private or a secret chat. */
    fun person(chat: TdApi.Chat): TdApi.User? = when (val type = chat.type) {
        is TdApi.ChatTypePrivate -> users[type.userId]
        is TdApi.ChatTypeSecret -> users[type.userId]
        else -> null
    }

    fun title(chat: TdApi.Chat): String {
        val person = person(chat)
        return when {
            person?.id == me && me != 0L -> say("Избранное", "Saved messages")
            person?.type is TdApi.UserTypeDeleted -> say("Удалённый аккаунт", "Deleted account")
            else -> chat.title
        }
    }

    fun name(user: TdApi.User?): String = when {
        user == null -> ""
        user.type is TdApi.UserTypeDeleted -> say("Удалённый аккаунт", "Deleted account")
        else -> "${user.firstName} ${user.lastName}".trim()
    }

    fun name(sender: TdApi.MessageSender?): String = when (sender) {
        is TdApi.MessageSenderUser -> name(users[sender.userId])
        is TdApi.MessageSenderChat -> chats[sender.chatId]?.title.orEmpty()
        else -> ""
    }

    private fun action(chat: Long, group: Boolean): String {
        val now = System.currentTimeMillis()
        val (who, what) = typing[chat]?.entries?.firstOrNull { it.value.second > now } ?: return ""
        val word = when (what.first) {
            is TdApi.ChatActionRecordingVoiceNote -> say("записывает голосовое", "is recording")
            is TdApi.ChatActionRecordingVideoNote, is TdApi.ChatActionRecordingVideo -> say("записывает видео", "is recording a video")
            is TdApi.ChatActionChoosingSticker -> say("выбирает стикер", "is choosing a sticker")
            is TdApi.ChatActionUploadingPhoto, is TdApi.ChatActionUploadingVideo, is TdApi.ChatActionUploadingDocument -> say("отправляет файл", "is sending a file")
            else -> say("печатает", "is typing")
        }
        return if (group) "${name(users[who]).substringBefore(' ')} $word" else word
    }

    /** The small text under the name of a chat. */
    fun status(chat: TdApi.Chat): String {
        val group = chat.type is TdApi.ChatTypeBasicGroup || chat.type is TdApi.ChatTypeSupergroup
        action(chat.id, group).ifEmpty { null }?.let { return it }
        return when (val type = chat.type) {
            is TdApi.ChatTypeBasicGroup -> people(basics[type.basicGroupId]?.memberCount ?: 0, false)
            is TdApi.ChatTypeSupergroup -> people(supergroups[type.supergroupId]?.memberCount ?: 0, type.isChannel)
            else -> person(chat)?.takeIf { it.id != me }?.let(Words::seen).orEmpty()
        }
    }

    private fun people(count: Int, channel: Boolean) = when {
        count <= 0 -> if (channel) say("канал", "channel") else say("группа", "group")
        channel -> many(count, "подписчик", "подписчика", "подписчиков", "subscriber", "subscribers")
        else -> many(count, "участник", "участника", "участников", "member", "members")
    }

    /** Whether the person can write here at all. */
    fun writable(chat: TdApi.Chat): Boolean {
        val status = when (val type = chat.type) {
            is TdApi.ChatTypeSecret -> return secrets[type.secretChatId]?.state is TdApi.SecretChatStateReady
            is TdApi.ChatTypePrivate -> return users[type.userId]?.type !is TdApi.UserTypeDeleted && chat.blockList == null
            is TdApi.ChatTypeBasicGroup -> basics[type.basicGroupId]?.takeIf { it.isActive }?.status ?: return false
            is TdApi.ChatTypeSupergroup -> {
                val group = supergroups[type.supergroupId] ?: return false
                if (type.isChannel) {
                    return group.status is TdApi.ChatMemberStatusCreator || (group.status as? TdApi.ChatMemberStatusAdministrator)?.rights?.canPostMessages == true
                }
                group.status
            }
            else -> return false
        }
        return when (status) {
            is TdApi.ChatMemberStatusCreator, is TdApi.ChatMemberStatusAdministrator -> true
            is TdApi.ChatMemberStatusMember -> chat.permissions.canSendBasicMessages
            is TdApi.ChatMemberStatusRestricted -> status.isMember && status.permissions.canSendBasicMessages && chat.permissions.canSendBasicMessages
            else -> false
        }
    }

    /** Whether there is a button to join instead of the field. */
    fun joinable(chat: TdApi.Chat): Boolean {
        val group = supergroups[(chat.type as? TdApi.ChatTypeSupergroup)?.supergroupId ?: return false] ?: return false
        return group.status is TdApi.ChatMemberStatusLeft || (group.status as? TdApi.ChatMemberStatusRestricted)?.isMember == false
    }
}
