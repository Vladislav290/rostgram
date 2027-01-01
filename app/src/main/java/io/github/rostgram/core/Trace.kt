package io.github.rostgram.core

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Where else a nickname is taken: public pages of 900 sites are asked, as a browser would do it. Only nicknames, no phone
 * numbers, no leaked data, and no sites about health, faith, politics or intimate life: tools/sites.py leaves them out.
 */
object Trace {
    class Site(val name: String, val check: String, val page: String, val code: Int, val yes: List<String>, val no: List<String>, val kind: Int, val follow: Boolean) {
        fun page(nick: String) = page.replace(HOLE, nick)
    }

    enum class Answer { Found, None, Unknown }

    data class Hit(val site: String, val url: String, val kind: Int)

    data class Report(val nick: String, val time: Long, val total: Int, val done: Int = 0, val silent: Int = 0, val hits: List<Hit> = emptyList(), val running: Boolean = true)

    const val HOLE = "{account}"
    private const val AT_ONCE = 24
    private const val MOST = 300_000
    private const val KEPT = 20
    private const val FILE = "traces"

    val now = MutableStateFlow<Report?>(null)
    val past = MutableStateFlow<List<Report>>(emptyList())
    private var job: Job? = null
    private var vault: Vault? = null

    /** Letters, digits and a few signs: nothing that could change the address. */
    fun fits(nick: String) = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}._-]{1,39}").matches(nick)

    fun sites(text: String): List<Site> = JSONArray(text).let { all ->
        fun JSONArray.texts() = List(length()) { getString(it) }
        List(all.length()) { i ->
            val one = all.getJSONObject(i)
            val check = one.getString("u")
            Site(one.getString("n"), check, one.getString("p").ifEmpty { check }, one.getInt("c"), one.getJSONArray("y").texts(), one.getJSONArray("m").texts(), one.getInt("k"), one.getInt("f") == 1)
        }
    }

    /** What an answer of a site means. A page that says both or neither is not counted as found. */
    fun judge(site: Site, code: Int, text: String): Answer = when {
        code == 404 || code == 410 -> if (site.code == code && site.yes.any { it in text }) Answer.Found else Answer.None
        code == 403 || code == 429 || code >= 500 -> Answer.Unknown
        code != site.code -> Answer.None
        site.no.any { it in text } -> Answer.None
        site.yes.isEmpty() || site.yes.any { it in text } -> Answer.Found
        else -> Answer.None
    }

    private fun ask(site: Site, nick: String): Answer {
        // Through Tor or the server, if one is on. Closed means closed: this throws then.
        val connection = URL(site.check.replace(HOLE, URLEncoder.encode(nick, "UTF-8"))).openConnection(Gate.java()) as HttpURLConnection
        return try {
            connection.connectTimeout = 7000
            connection.readTimeout = 7000
            connection.instanceFollowRedirects = site.follow
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0")
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.7")
            val code = connection.responseCode
            val text = (if (code >= 400) connection.errorStream else connection.inputStream)?.use { String(it.readNBytes(MOST)) }.orEmpty()
            judge(site, code, text)
        } finally {
            connection.disconnect()
        }
    }

    /** Some sites say "yes" to everything. So each one that has found something is asked about a name that nobody has. */
    private fun sure(site: Site, nick: String): Answer = when (val first = ask(site, nick)) {
        Answer.Found -> if (ask(site, "zq" + List(12) { "abcdefghkmnpqrstuvwxyz".random() }.joinToString("")) == Answer.Found) Answer.Unknown else Answer.Found
        else -> first
    }

    fun start(context: Context, nick: String) {
        stop()
        val app = context.applicationContext
        job = Td.scope.launch(Dispatchers.IO.limitedParallelism(AT_ONCE)) {
            val sites = sites(app.assets.open("sites.json").bufferedReader().use { it.readText() }).shuffled()
            now.value = Report(nick, System.currentTimeMillis(), sites.size)
            val gate = Semaphore(AT_ONCE)
            coroutineScope {
                for (site in sites) launch {
                    gate.withPermit {
                        val answer = try {
                            sure(site, nick)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            Answer.Unknown
                        }
                        now.update { report ->
                            report?.copy(
                                done = report.done + 1, silent = report.silent + if (answer == Answer.Unknown) 1 else 0,
                                hits = if (answer == Answer.Found) (report.hits + Hit(site.name, site.page(nick), site.kind)).sortedWith(compareBy({ it.kind }, { it.site.lowercase() })) else report.hits,
                            )
                        }
                    }
                }
            }
            now.update { it?.copy(running = false) }
            now.value?.let { keep(app, it) }
            Td.troubles.tryEmit(say("Отчёт готов", "The report is ready"))
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        now.update { it?.copy(running = false) }
    }

    // ---- reports that were made before, encrypted like the keys

    private fun vault(context: Context) = vault ?: Vault(context).also { vault = it }

    fun load(context: Context) = Td.scope.launch(Dispatchers.IO) {
        if (past.value.isEmpty()) past.value = runCatching { read(String(vault(context).read(FILE) ?: return@launch)) }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun keep(context: Context, report: Report) {
        val old = past.value.ifEmpty { runCatching { vault(context).read(FILE)?.let { read(String(it)) } }.getOrNull().orEmpty() }
        past.value = (listOf(report) + old.filter { !it.nick.equals(report.nick, true) }).take(KEPT)
        runCatching { vault(context).write(FILE, write(past.value).toByteArray()) }
    }

    fun forget(context: Context) {
        past.value = emptyList()
        Td.scope.launch(Dispatchers.IO) { vault(context).forget(FILE) }
    }

    internal fun write(all: List<Report>) = JSONArray(all.map { one ->
        JSONObject().put("nick", one.nick).put("time", one.time).put("total", one.total).put("done", one.done).put("silent", one.silent)
            .put("hits", JSONArray(one.hits.map { JSONObject().put("n", it.site).put("u", it.url).put("k", it.kind) }))
    }).toString()

    internal fun read(text: String): List<Report> = JSONArray(text).let { all ->
        List(all.length()) { i ->
            val one = all.getJSONObject(i)
            val hits = one.getJSONArray("hits")
            Report(one.getString("nick"), one.getLong("time"), one.getInt("total"), one.getInt("done"), one.getInt("silent"), List(hits.length()) { hits.getJSONObject(it).run { Hit(getString("n"), getString("u"), getInt("k")) } }, false)
        }
    }

    fun kind(kind: Int) = when (kind) {
        0 -> say("Общение", "Social")
        1 -> say("Код и техника", "Code and tech")
        2 -> say("Игры", "Games")
        3 -> say("Фото, видео, музыка", "Photos, video, music")
        4 -> say("Дело и покупки", "Business and shopping")
        else -> say("Остальное", "Other")
    }

    private fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** A page for the browser without anything from outside. */
    fun page(report: Report): String = buildString {
        append("<!doctype html><meta charset=utf-8><meta name=viewport content=\"width=device-width\"><title>").append(safe(report.nick)).append("</title>")
        append("<style>:root{color-scheme:light dark}body{font:16px/1.5 system-ui;max-width:680px;margin:40px auto;padding:0 20px}h1{font-size:34px;margin:0}h2{font-size:18px;margin:32px 0 8px}p{opacity:.7}a{display:block;padding:10px 0;border-top:1px solid #8884;color:inherit;overflow-wrap:anywhere}small{display:block;opacity:.6}</style>")
        append("<h1>").append(safe(report.nick)).append("</h1><p>").append(safe(summary(report))).append("<br>").append(safe(warning())).append("</p>")
        for ((kind, hits) in report.hits.groupBy { it.kind }) {
            append("<h2>").append(safe(kind(kind))).append("</h2>")
            for (hit in hits) append("<a href=\"").append(safe(hit.url)).append("\" rel=noreferrer>").append(safe(hit.site)).append("<small>").append(safe(hit.url)).append("</small></a>")
        }
    }

    fun summary(report: Report) = say("Найдено: ${report.hits.size}. Проверено: ${report.done}. Не ответили: ${report.silent}", "Found: ${report.hits.size}. Checked: ${report.done}. No answer: ${report.silent}")
    fun warning() = say("Один ник часто занимают разные люди. Совпадение ещё не значит, что это тот же человек", "Different people often take the same nickname. A match does not mean that it is the same person")
}
