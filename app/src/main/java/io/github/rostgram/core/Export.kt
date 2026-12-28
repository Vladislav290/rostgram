package io.github.rostgram.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import org.json.JSONObject
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A chat as a file to keep: the texts and what else was sent, without the files themselves. */
object Export {
    enum class Form(val end: String, val type: String) { Page("html", "text/html"), Text("txt", "text/plain"), Data("json", "application/json") }

    class Row(val date: Int, val name: String, val own: Boolean, val text: String)

    /** How many messages were read, null while nothing is exported. */
    val count = MutableStateFlow<Int?>(null)

    /** Where the author or Telegram has forbidden to save, this app does not either. */
    fun allowed(chat: TdApi.Chat): Boolean = !chat.hasProtectedContent && chat.type !is TdApi.ChatTypeSecret

    suspend fun chat(chat: TdApi.Chat, form: Form, out: OutputStream) = withContext(Dispatchers.IO) {
        if (!allowed(chat)) throw TdError(0, say("Этот чат нельзя сохранять", "This chat must not be saved"))
        val rows = ArrayList<Row>()
        count.value = 0
        try {
            var from = 0L
            while (true) {
                val part = Td.ask(TdApi.GetChatHistory(chat.id, from, 0, 100, false)).messages.filterNotNull()
                if (part.isEmpty()) break
                for (message in part) if (message.canBeSaved) rows += Row(message.date, Store.name(message.senderId), message.isOutgoing, Words.opened(message).ifEmpty { Words.preview(message) })
                from = part.last().id
                count.value = rows.size
            }
            rows.reverse()
            out.bufferedWriter().use { write(Store.title(chat), rows, form, it) }
            rows.size
        } finally {
            count.value = null
        }
    }

    internal fun write(title: String, rows: List<Row>, form: Form, out: Appendable, zone: ZoneId = ZoneId.systemDefault()) {
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone)
        fun at(row: Row) = time.format(Instant.ofEpochSecond(row.date.toLong()))
        when (form) {
            Form.Text -> rows.forEach { out.append("[${at(it)}] ${it.name}: ${it.text}\n") }
            // One message on a line: such a file can be read piece by piece, however long the chat is.
            Form.Data -> {
                out.append("{\"chat\":${JSONObject.quote(title)},\"messages\":[\n")
                rows.forEachIndexed { i, row ->
                    out.append(JSONObject().put("date", row.date).put("name", row.name).put("own", row.own).put("text", row.text).toString()).append(if (i < rows.lastIndex) ",\n" else "\n")
                }
                out.append("]}\n")
            }
            Form.Page -> {
                out.append("<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>${safe(title)}</title><style>$LOOK</style><h1>${safe(title)}</h1>\n")
                var day = ""
                for (row in rows) {
                    val (date, clock) = at(row).split(' ')
                    if (date != day) out.append("<h2>$date</h2>\n")
                    day = date
                    out.append("<p${if (row.own) " class=own" else ""}><b>${safe(row.name)}</b>${safe(row.text)}<i>$clock</i></p>\n")
                }
            }
        }
    }

    private fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val LOOK = "body{font:16px/1.4 system-ui;max-width:720px;margin:auto;padding:16px;background:#eef4ef;color:#16201a}h2{font-size:13px;text-align:center;color:#5c6b61}" +
        "p{background:#fff;border-radius:18px;padding:10px 14px;margin:6px 20% 6px 0;white-space:pre-wrap;overflow-wrap:anywhere}.own{background:#c9efd6;margin:6px 0 6px 20%}" +
        "b{display:block;font-size:13px;color:#128a58}i{float:right;margin-left:12px;font:12px system-ui;color:#5c6b61}" +
        "@media(prefers-color-scheme:dark){body{background:#0e1511;color:#e3ebe5}p{background:#1c2620}.own{background:#0c5a3a}b{color:#6be3a2}}"
}
