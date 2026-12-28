package io.github.rostgram.ui

import io.github.rostgram.core.Store
import io.github.rostgram.core.Talk
import org.drinkless.tdlib.TdApi

/** Invented people and messages for the pictures. */
object Demo {
    const val ME = 100L
    const val ANNA = 1L
    const val GROUP = -7L

    private val now = (System.currentTimeMillis() / 1000).toInt()
    private fun plain(text: String, vararg entities: TdApi.TextEntity) = TdApi.FormattedText(text, arrayOf(*entities))
    private fun said(text: String, vararg entities: TdApi.TextEntity) = TdApi.MessageText(plain(text, *entities), null, null)

    private fun user(id: Long, first: String, last: String, color: Int, online: Boolean = false) = TdApi.User().apply {
        this.id = id
        firstName = first
        lastName = last
        usernames = TdApi.Usernames(arrayOf("${"abcdefgh"[(id % 8).toInt()]}demo"), emptyArray(), "", emptyArray(), "")
        phoneNumber = ""
        status = if (online) TdApi.UserStatusOnline(now + 300) else TdApi.UserStatusRecently()
        accentColorId = color
        type = TdApi.UserTypeRegular()
    }

    private fun message(id: Long, chat: Long, from: Long, ago: Int, content: TdApi.MessageContent, change: TdApi.Message.() -> Unit = {}) = TdApi.Message().apply {
        this.id = id
        chatId = chat
        senderId = TdApi.MessageSenderUser(from)
        isOutgoing = from == ME
        date = now - ago
        this.content = content
        canBeSaved = true
        change()
    }

    private fun chat(id: Long, type: TdApi.ChatType, title: String, color: Int, order: Long, last: TdApi.Message, unread: Int = 0, pinned: Boolean = false, muted: Boolean = false) = TdApi.Chat().apply {
        this.id = id
        this.type = type
        this.title = title
        accentColorId = color
        lastMessage = last
        unreadCount = unread
        positions = arrayOf(TdApi.ChatPosition(TdApi.ChatListMain(), order, pinned, null))
        chatLists = arrayOf(TdApi.ChatListMain())
        permissions = TdApi.ChatPermissions().apply { canSendBasicMessages = true }
        notificationSettings = TdApi.ChatNotificationSettings().apply { useDefaultMuteFor = !muted; muteFor = if (muted) 9999 else 0 }
        lastReadOutboxMessageId = 1_000_000
        lastReadInboxMessageId = 1_000_000
    }

    private val annas = listOf(
        message(1, ANNA, ANNA, 5400, said("Ты видел, что ночью вышла новая версия?")),
        message(2, ANNA, ME, 5300, said("Да, уже поставил 🌱")),
        message(3, ANNA, ME, 5290, said("Темы из обычного Telegram подхватились сами, даже фон")),
        message(4, ANNA, ANNA, 4100, said("А секретный чат работает?")) { replyTo = null },
        message(5, ANNA, ME, 4000, said("Работает, и поверх ещё фраза. Вот описание: rostgram.example", TdApi.TextEntity(44, 16, TdApi.TextEntityTypeUrl()), TdApi.TextEntity(0, 8, TdApi.TextEntityTypeBold()))) {
            interactionInfo = TdApi.MessageInteractionInfo(0, 0, null, TdApi.MessageReactions(arrayOf(TdApi.MessageReaction(TdApi.ReactionTypeEmoji("❤"), 1, false, null, emptyArray()), TdApi.MessageReaction(TdApi.ReactionTypeEmoji("🔥"), 1, true, null, emptyArray())), false, emptyArray(), false))
        },
        message(6, ANNA, ANNA, 900, TdApi.MessageVoiceNote(TdApi.VoiceNote(17, io.github.rostgram.phone.Wave.pack(List(100) { (Math.abs(Math.sin(it * 0.31) * Math.cos(it * 0.13)) * 31).toInt() }), "audio/ogg", null, file(61)), plain(""), false)),
        message(7, ANNA, ANNA, 60, said("Послушай, это про выходные")),
    )
    private val groups = listOf(
        message(11, GROUP, 2, 7000, said("Кто едет в субботу?")),
        message(12, GROUP, 3, 6900, said("Я! И беру палатку")),
        message(13, GROUP, 3, 6880, said("Только проверю погоду")),
        message(14, GROUP, ME, 6000, said("Еду. Маршрут скину вечером")),
        message(15, GROUP, 4, 5000, said("Собираемся в 8:00 у вокзала, код билета T4-118", TdApi.TextEntity("Собираемся в 8:00 у вокзала, код билета ".length, 6, TdApi.TextEntityTypeCode()))),
        message(16, GROUP, 2, 300, said("🎉")),
    )

    private fun file(id: Int) = TdApi.File(id, 40_000, 40_000, TdApi.LocalFile("", true, false, false, false, 0, 0, 0), TdApi.RemoteFile("", "", false, true, 40_000))

    fun fill() {
        io.github.rostgram.core.Td.accounts.value = listOf(io.github.rostgram.core.Line(0) to "Влад", io.github.rostgram.core.Line(1) to "Рабочий").map { (line, name) ->
            line.face.value = io.github.rostgram.core.Face(ME + line.slot, name, 3 + line.slot, null)
            line.auth.value = TdApi.AuthorizationStateReady()
            line.unread.value = line.slot * 4
            line
        }
        Store.chats.clear()
        Store.users.clear()
        listOf(user(ME, "Влад", "", 3), user(ANNA, "Анна", "Лесная", 2, true), user(2, "Максим", "", 5), user(3, "Оля", "Р.", 0), user(4, "Тимур", "", 1), user(5, "Мама", "", 6)).forEach { Store.users[it.id] = it }
        Store.pretend(ME)
        io.github.rostgram.core.Td.link.value = TdApi.ConnectionStateReady()
        Store.basics[7] = TdApi.BasicGroup(7, 14, TdApi.ChatMemberStatusMember(0), true, 0)
        Store.supergroups[8] = TdApi.Supergroup().apply { id = 8; memberCount = 48_200; isChannel = true; status = TdApi.ChatMemberStatusMember(0) }
        Store.secrets[9] = TdApi.SecretChat(9, 2, TdApi.SecretChatStateReady(), true, ByteArray(32) { it.toByte() }, 144)
        listOf(
            chat(ANNA, TdApi.ChatTypePrivate(ANNA), "Анна Лесная", 2, 90, annas.last(), 1, true),
            chat(-9, TdApi.ChatTypeSecret(9, 2), "Максим", 5, 80, message(20, -9, 2, 700, said("Ключ совпал, пиши сюда"))),
            chat(GROUP, TdApi.ChatTypeBasicGroup(7), "Поход в субботу", 4, 70, groups.last(), 12),
            chat(-8, TdApi.ChatTypeSupergroup(8, true), "Новости Rust", 1, 60, message(21, -8, 2, 9000, said("Вышла версия 1.98: что нового в компиляторе")) { isOutgoing = false }, 128, muted = true),
            chat(5, TdApi.ChatTypePrivate(5), "Мама", 6, 50, message(22, 5, ME, 20_000, said("Доехал, всё хорошо"))),
            chat(4, TdApi.ChatTypePrivate(4), "Тимур", 1, 40, message(23, 4, 4, 90_000, TdApi.MessageCall(1, false, TdApi.CallDiscardReasonMissed(), 0))),
            chat(ME, TdApi.ChatTypePrivate(ME), "Влад", 3, 30, message(24, ME, ME, 200_000, said("Список: чай, батарейки, лампа"))),
        ).forEach { Store.chats[it.id] = it }
        Talk.pretend = { id -> when (id) { ANNA -> annas; GROUP -> groups; else -> emptyList() } }
    }
}
