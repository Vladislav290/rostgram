package io.github.rostgram.core

import org.drinkless.tdlib.TdApi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What messages, people and times are called. */
object Words {
    fun service(content: TdApi.MessageContent): Boolean = when (content) {
        is TdApi.MessageBasicGroupChatCreate, is TdApi.MessageSupergroupChatCreate, is TdApi.MessageChatChangeTitle,
        is TdApi.MessageChatChangePhoto, is TdApi.MessageChatDeletePhoto, is TdApi.MessageChatAddMembers,
        is TdApi.MessageChatJoinByLink, is TdApi.MessageChatJoinByRequest, is TdApi.MessageChatDeleteMember,
        is TdApi.MessageChatUpgradeTo, is TdApi.MessageChatUpgradeFrom, is TdApi.MessagePinMessage,
        is TdApi.MessageScreenshotTaken, is TdApi.MessageChatSetBackground, is TdApi.MessageChatSetTheme,
        is TdApi.MessageChatSetMessageAutoDeleteTime, is TdApi.MessageChatBoost, is TdApi.MessageForumTopicCreated,
        is TdApi.MessageForumTopicEdited, is TdApi.MessageContactRegistered, is TdApi.MessageCustomServiceAction,
        is TdApi.MessageVideoChatStarted, is TdApi.MessageVideoChatEnded, is TdApi.MessageVideoChatScheduled,
        is TdApi.MessageInviteVideoChatParticipants, is TdApi.MessageGameScore, is TdApi.MessageBotWriteAccessAllowed,
        is TdApi.MessageExpiredPhoto, is TdApi.MessageExpiredVideo, is TdApi.MessageExpiredVideoNote, is TdApi.MessageExpiredVoiceNote,
        -> true
        else -> false
    }

    /** The text of a message, if it has one that can be read, copied and edited. */
    fun text(content: TdApi.MessageContent?): TdApi.FormattedText? = when (content) {
        is TdApi.MessageText -> content.text
        is TdApi.MessagePhoto -> content.caption
        is TdApi.MessageVideo -> content.caption
        is TdApi.MessageAnimation -> content.caption
        is TdApi.MessageDocument -> content.caption
        is TdApi.MessageAudio -> content.caption
        is TdApi.MessageVoiceNote -> content.caption
        else -> null
    }

    private fun author(message: TdApi.Message) = Store.name(message.senderId)

    /** The text with the phrase of the chat taken off. */
    fun opened(message: TdApi.Message): String {
        val text = text(message.content)?.text.orEmpty()
        if (!Phrases.isSealed(text)) return text
        val sender = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
        return Phrases.open(message.chatId, sender, text)?.text?.text ?: say("🔐 Зашифровано фразой", "🔐 Sealed with a phrase")
    }

    /** One line for the list of chats, replies and notifications. */
    fun preview(message: TdApi.Message): String {
        if (message.selfDestructType != null) return say("Исчезающее сообщение", "Disappearing message")
        val caption = opened(message).replace('\n', ' ').trim()
        fun with(name: String) = if (caption.isEmpty()) name else "$name, $caption"
        return when (val content = message.content) {
            is TdApi.MessageText -> caption
            is TdApi.MessagePhoto -> with(say("Фото", "Photo"))
            is TdApi.MessageVideo -> with(say("Видео", "Video"))
            is TdApi.MessageAnimation -> with("GIF")
            is TdApi.MessageDocument -> with(content.document.fileName.ifEmpty { say("Файл", "File") })
            is TdApi.MessageAudio -> with(listOf(content.audio.performer, content.audio.title).filter { it.isNotEmpty() }.joinToString(" – ").ifEmpty { say("Музыка", "Music") })
            is TdApi.MessageVoiceNote -> with(say("Голосовое, ${clock(content.voiceNote.duration)}", "Voice message, ${clock(content.voiceNote.duration)}"))
            is TdApi.MessageVideoNote -> say("Кружок, ${clock(content.videoNote.duration)}", "Video message, ${clock(content.videoNote.duration)}")
            is TdApi.MessageSticker -> say("${content.sticker.emoji} Стикер", "${content.sticker.emoji} Sticker").trim()
            is TdApi.MessageAnimatedEmoji -> content.emoji
            is TdApi.MessageDice -> content.emoji
            is TdApi.MessageCall -> call(content, message.isOutgoing)
            is TdApi.MessageLocation, is TdApi.MessageLiveLocation, is TdApi.MessageVenue -> say("Место на карте", "Location")
            is TdApi.MessageContact -> say("Контакт: ${content.contact.firstName}", "Contact: ${content.contact.firstName}")
            is TdApi.MessagePoll -> say("Опрос: ${content.poll.question.text}", "Poll: ${content.poll.question.text}")
            is TdApi.MessageStory -> say("История", "Story")
            is TdApi.MessageGame -> content.game.title
            else -> action(message)
        }
    }

    fun call(content: TdApi.MessageCall, outgoing: Boolean): String = when (content.discardReason) {
        is TdApi.CallDiscardReasonMissed -> if (outgoing) say("Звонок отменён", "Cancelled call") else say("Пропущенный звонок", "Missed call")
        is TdApi.CallDiscardReasonDeclined -> say("Звонок отклонён", "Declined call")
        else -> {
            val kind = if (outgoing) say("Исходящий звонок", "Outgoing call") else say("Входящий звонок", "Incoming call")
            if (content.duration > 0) "$kind, ${clock(content.duration)}" else kind
        }
    }

    /** A line about an event: who came, who left, what has changed. */
    fun action(message: TdApi.Message): String {
        val who = author(message)
        return when (val content = message.content) {
            is TdApi.MessageBasicGroupChatCreate -> say("$who: группа «${content.title}» создана", "$who created the group “${content.title}”")
            is TdApi.MessageSupergroupChatCreate -> say("Создано: «${content.title}»", "“${content.title}” was created")
            is TdApi.MessageChatChangeTitle -> say("Новое название: «${content.title}»", "The new name is “${content.title}”")
            is TdApi.MessageChatChangePhoto -> say("Новая фотография", "The photo was changed")
            is TdApi.MessageChatDeletePhoto -> say("Фотография удалена", "The photo was removed")
            is TdApi.MessageChatAddMembers -> {
                val names = content.memberUserIds.joinToString { Store.name(Store.users[it]) }
                if ((message.senderId as? TdApi.MessageSenderUser)?.userId == content.memberUserIds.singleOrNull()) say("$names теперь в группе", "$names joined")
                else say("$who приглашает: $names", "$who added $names")
            }
            is TdApi.MessageChatJoinByLink, is TdApi.MessageChatJoinByRequest -> say("$who теперь в группе", "$who joined")
            is TdApi.MessageChatDeleteMember -> say("${Store.name(Store.users[content.userId])} больше не в группе", "${Store.name(Store.users[content.userId])} left")
            is TdApi.MessageChatUpgradeTo, is TdApi.MessageChatUpgradeFrom -> say("Группа стала супергруппой", "The group became a supergroup")
            is TdApi.MessagePinMessage -> say("$who закрепляет сообщение", "$who pinned a message")
            is TdApi.MessageScreenshotTaken -> say("$who: снимок экрана", "$who took a screenshot")
            is TdApi.MessageChatSetMessageAutoDeleteTime -> if (content.messageAutoDeleteTime == 0) say("Автоудаление выключено", "Auto-delete is off")
            else say("Сообщения исчезают через ${timer(content.messageAutoDeleteTime)}", "Messages disappear after ${timer(content.messageAutoDeleteTime)}")
            is TdApi.MessageContactRegistered -> say("$who теперь в Telegram", "$who is on Telegram now")
            is TdApi.MessageCustomServiceAction -> content.text
            is TdApi.MessageForumTopicCreated -> say("Тема «${content.name}» создана", "The topic “${content.name}” was created")
            is TdApi.MessageVideoChatStarted -> say("Начался видеочат", "A video chat has started")
            is TdApi.MessageVideoChatEnded -> say("Видеочат закончился", "The video chat has ended")
            is TdApi.MessageExpiredPhoto -> say("Фото исчезло", "The photo has expired")
            is TdApi.MessageExpiredVideo, is TdApi.MessageExpiredVideoNote -> say("Видео исчезло", "The video has expired")
            is TdApi.MessageExpiredVoiceNote -> say("Голосовое исчезло", "The voice message has expired")
            is TdApi.MessageChatSetBackground -> say("$who меняет фон", "$who changed the background")
            is TdApi.MessageChatSetTheme -> say("$who меняет тему", "$who changed the theme")
            else -> say("RostGram такое ещё не показывает", "RostGram cannot show this yet")
        }
    }

    fun seen(user: TdApi.User): String = when {
        user.id == 777000L -> say("служебные сообщения", "service messages")
        user.type is TdApi.UserTypeBot -> say("бот", "bot")
        else -> when (val status = user.status) {
            is TdApi.UserStatusOnline -> say("в сети", "online")
            is TdApi.UserStatusOffline -> say("в сети ${ago(status.wasOnline)}", "last seen ${ago(status.wasOnline)}")
            is TdApi.UserStatusRecently -> say("в сети недавно", "last seen recently")
            is TdApi.UserStatusLastWeek -> say("в сети на этой неделе", "last seen within a week")
            is TdApi.UserStatusLastMonth -> say("в сети в этом месяце", "last seen within a month")
            else -> say("в сети давно", "last seen a long time ago")
        }
    }

    private fun ago(time: Int): String {
        val passed = System.currentTimeMillis() / 1000 - time
        return when {
            passed < 60 -> say("только что", "just now")
            passed < 3600 -> say("${passed / 60} мин назад", "${passed / 60} min ago")
            day(time) == 0 -> say("сегодня в ${hour(time)}", "today at ${hour(time)}")
            day(time) == 1 -> say("вчера в ${hour(time)}", "yesterday at ${hour(time)}")
            else -> format("d MMM", time)
        }
    }

    /** How many nights have passed since then. */
    private fun day(time: Int): Int {
        fun midnight(millis: Long) = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return Math.round((midnight(System.currentTimeMillis()) - midnight(time * 1000L)) / 86_400_000.0).toInt()
    }

    private fun format(pattern: String, time: Int) = SimpleDateFormat(pattern, Locale.forLanguageTag(Tongue.code)).format(Date(time * 1000L))
    fun hour(time: Int): String = format("HH:mm", time)

    /** For the list of chats: an hour, a day of the week or a date. */
    fun short(time: Int): String = when {
        time == 0 -> ""
        day(time) <= 0 -> hour(time)
        day(time) < 7 -> format("EE", time)
        else -> format("dd.MM.yy", time)
    }

    /** Between the days of a chat. */
    fun date(time: Int): String = when (day(time)) {
        0 -> say("Сегодня", "Today")
        1 -> say("Вчера", "Yesterday")
        else -> format(if (day(time) < 300) "d MMMM" else "d MMMM yyyy", time)
    }

    fun sameDay(a: Int, b: Int) = day(a) == day(b)
    fun clock(seconds: Int): String = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

    fun timer(seconds: Int): String = when {
        seconds < 60 -> say("$seconds с", "$seconds s")
        seconds < 3600 -> say("${seconds / 60} мин", "${seconds / 60} min")
        seconds < 86_400 -> say("${seconds / 3600} ч", "${seconds / 3600} h")
        seconds < 604_800 -> many(seconds / 86_400, "день", "дня", "дней", "day", "days")
        seconds < 2_592_000 -> many(seconds / 604_800, "неделю", "недели", "недель", "week", "weeks")
        else -> many(seconds / 2_592_000, "месяц", "месяца", "месяцев", "month", "months")
    }

    fun size(bytes: Long): String = when {
        bytes < 1024 -> say("$bytes Б", "$bytes B")
        bytes < 1024 * 1024 -> say("${bytes / 1024} КБ", "${bytes / 1024} KB")
        bytes < 1024L * 1024 * 1024 -> "%.1f ".format(bytes / 1048576.0) + say("МБ", "MB")
        else -> "%.2f ".format(bytes / 1073741824.0) + say("ГБ", "GB")
    }
}
