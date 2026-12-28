package io.github.rostgram.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Chats sealed with a phrase, on top of Telegram: the server sees only a set of letters. The same as in Veilgram for
 * Windows. Files are not sealed, so they are not sent into such chats.
 */
object Phrases {
    class Entry(val key: ByteArray, val since: Int)

    /** What was inside: the text, and whether it was written by the one who sent it. */
    class Opened(val text: TdApi.FormattedText, val foreign: Boolean)

    const val SHORTEST = 8
    private const val PREFIX = "\uD83D\uDD10veil1:"
    private const val PART = 2800

    private lateinit var vault: Vault
    private val chats = ConcurrentHashMap<Long, Entry>()

    /** Grows when a phrase is set or taken away, so that open chats are drawn again. */
    var version by mutableIntStateOf(0)
        private set

    private var file = "phrases"
    private fun file(slot: Int) = if (slot == 0) "phrases" else "phrases$slot"

    /** Every account has phrases of its own. */
    fun open(vault: Vault, slot: Int = 0) {
        this.vault = vault
        file = file(slot)
        chats.clear()
        version++
        val saved = runCatching { vault.read(file) }.getOrNull() ?: return
        val json = JSONObject(String(saved))
        for (id in json.keys()) {
            val entry = json.getJSONObject(id)
            chats[id.toLong()] = Entry(java.util.Base64.getDecoder().decode(entry.getString("key")), entry.getInt("since"))
        }
    }

    private fun save() {
        vault.write(file, dump().toString().toByteArray())
        version++
    }

    fun dump(): JSONObject = JSONObject().apply { for ((id, entry) in chats) put(id.toString(), JSONObject().put("key", java.util.Base64.getEncoder().encodeToString(entry.key)).put("since", entry.since)) }

    /** What is here already wins: it is newer than the copy. */
    fun load(from: JSONObject) {
        for (id in from.keys()) from.getJSONObject(id).let { chats.putIfAbsent(id.toLong(), Entry(java.util.Base64.getDecoder().decode(it.getString("key")), it.getInt("since"))) }
        save()
    }

    fun entry(chat: Long): Entry? = chats[chat]
    fun isSealed(text: String) = text.startsWith(PREFIX)
    fun fingerprint(chat: Long): String? = entry(chat)?.let { Rost.fingerprint(it.key) }

    /** Both sides have to come to the same letters. */
    fun salt(type: TdApi.ChatType, me: Long): String = "veilgram-chat-v1:" + when (type) {
        is TdApi.ChatTypePrivate -> "u:${minOf(type.userId, me)}:${maxOf(type.userId, me)}"
        is TdApi.ChatTypeSecret -> "u:${minOf(type.userId, me)}:${maxOf(type.userId, me)}"
        is TdApi.ChatTypeSupergroup -> "c:${type.supergroupId}"
        is TdApi.ChatTypeBasicGroup -> "g:${type.basicGroupId}"
        else -> error("unknown chat")
    }

    /** Slow on purpose, not for the main thread. */
    fun set(chat: Long, type: TdApi.ChatType, me: Long, phrase: String): Boolean {
        val key = Rost.derive(phrase, salt(type, me)) ?: return false
        chats[chat] = Entry(key, (System.currentTimeMillis() / 1000).toInt())
        save()
        return true
    }

    fun forget(chat: Long) {
        if (chats.remove(chat) != null) save()
    }

    fun clear() {
        chats.clear()
        save()
    }

    /** The phrases of an account that is not on the screen. */
    fun erase(slot: Int) {
        if (file(slot) != file) vault.forget(file(slot))
    }

    fun random(): String {
        val letters = "abcdefghijkmnpqrstuvwxyz23456789"
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return bytes.map { letters[it.toInt() and 31] }.chunked(4).joinToString("-") { it.joinToString("") }
    }

    /** The messages to send instead of this one: a long text does not fit into a single sealed one. */
    fun seal(chat: Long, me: Long, text: TdApi.FormattedText): List<String>? {
        val entry = entry(chat) ?: return null
        return split(text).map { part ->
            val json = JSONObject().put("s", me.toString()).put("t", part.text).put("g", tags(part))
            Rost.seal(entry.key, json.toString().toByteArray()) ?: return null
        }
    }

    fun open(chat: Long, sender: Long, text: String): Opened? {
        val entry = entry(chat) ?: return null
        if (!isSealed(text)) return null
        val json = runCatching { JSONObject(String(Rost.unseal(entry.key, text) ?: return null)) }.getOrNull() ?: return null
        val inside = json.optString("t")
        return Opened(TdApi.FormattedText(inside, entities(json.optJSONArray("g"), inside.length)), sender != 0L && json.optString("s") != sender.toString())
    }

    // The names of the styles are the ones that the desktop app uses in its input field.
    private fun name(type: TdApi.TextEntityType): String? = when (type) {
        is TdApi.TextEntityTypeBold -> "**"
        is TdApi.TextEntityTypeItalic -> "__"
        is TdApi.TextEntityTypeUnderline -> "^^"
        is TdApi.TextEntityTypeStrikethrough -> "~~"
        is TdApi.TextEntityTypeCode -> "`"
        is TdApi.TextEntityTypePre -> "```"
        is TdApi.TextEntityTypeSpoiler -> "||"
        is TdApi.TextEntityTypeTextUrl -> type.url
        else -> null
    }

    private fun tags(text: TdApi.FormattedText) = JSONArray().apply {
        for (entity in text.entities) name(entity.type)?.let { put(JSONArray().put(entity.offset).put(entity.length).put(it)) }
    }

    private fun entities(tags: JSONArray?, size: Int): Array<TdApi.TextEntity> {
        val result = mutableListOf<TdApi.TextEntity>()
        for (i in 0 until (tags?.length() ?: 0)) {
            val tag = tags!!.optJSONArray(i) ?: continue
            val offset = tag.optInt(0, -1)
            val length = tag.optInt(1)
            if (offset < 0 || length <= 0 || offset > size - length) continue
            // A few styles on the same letters come as one name.
            for (one in tag.optString(2).split('\\')) {
                val type = when {
                    one == "**" -> TdApi.TextEntityTypeBold()
                    one == "__" -> TdApi.TextEntityTypeItalic()
                    one == "^^" -> TdApi.TextEntityTypeUnderline()
                    one == "~~" -> TdApi.TextEntityTypeStrikethrough()
                    one == "`" -> TdApi.TextEntityTypeCode()
                    one.startsWith("```") -> TdApi.TextEntityTypePre()
                    one == "||" -> TdApi.TextEntityTypeSpoiler()
                    one.startsWith("http://") || one.startsWith("https://") -> TdApi.TextEntityTypeTextUrl(one)
                    else -> continue
                }
                result += TdApi.TextEntity(offset, length, type)
            }
        }
        return result.toTypedArray()
    }

    /** 4096 letters of a message hold 3 KB, the rest is for the envelope. */
    internal fun split(text: TdApi.FormattedText): List<TdApi.FormattedText> {
        val result = mutableListOf<TdApi.FormattedText>()
        val all = text.text
        var from = 0
        while (from < all.length) {
            var till = from
            var bytes = 0
            var space = 0
            while (till < all.length) {
                val pair = all[till].isHighSurrogate() && till + 1 < all.length
                bytes += when {
                    pair -> 4
                    all[till] < ' ' -> 6
                    all[till] == '"' || all[till] == '\\' || all[till] == '/' -> 2
                    all[till].code < 0x80 -> 1
                    all[till].code < 0x800 -> 2
                    else -> 3
                }
                if (bytes > PART) break
                till += if (pair) 2 else 1
                if (all[till - 1].isWhitespace()) space = till
            }
            if (till < all.length && space > from) till = space
            val part = all.substring(from, till)
            if (part.isNotBlank()) {
                val inside = text.entities.mapNotNull {
                    val left = maxOf(it.offset, from)
                    val right = minOf(it.offset + it.length, till)
                    if (left < right) TdApi.TextEntity(left - from, right - left, it.type) else null
                }
                result += TdApi.FormattedText(part, inside.toTypedArray())
            }
            from = till
        }
        return result
    }
}
