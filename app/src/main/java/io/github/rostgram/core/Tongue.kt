package io.github.rostgram.core

import android.content.Context
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The languages. Russian and English stand in the code, the other three are in assets/words.txt:
 * English | Ukrainian | Belarusian | German, where {} is a value.
 */
object Tongue {
    val codes = listOf("", "ru", "uk", "be", "en", "de")
    val names = listOf("Auto", "Рус", "Укр", "Бел", "Eng", "Deu")

    private lateinit var context: Context
    private val made = ConcurrentHashMap<String, String>()

    private class Pattern(val regex: Regex, val words: List<String>)

    private val table: Map<String, List<String>> by lazy {
        context.assets.open("words.txt").bufferedReader().useLines { lines ->
            lines.map { it.split('|') }.filter { it.size == 4 }.associate { it[0] to it.drop(1) }
        }
    }
    private val patterns by lazy {
        table.filterKeys { "{}" in it }.map { (key, words) -> Pattern(Regex(key.split("{}").joinToString("(.*)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL), words) }
            // The longer the fixed part, the surer the match.
            .sortedByDescending { it.regex.pattern.length }
    }

    fun open(context: Context) {
        this.context = context.applicationContext
    }

    val code: String
        get() = codes.getOrElse(Prefs.language) { "" }.ifEmpty { Locale.getDefault().language }.let { if (it == "kk") "ru" else if (it in codes) it else "en" }

    fun say(ru: String, en: String): String {
        val code = code
        val column = when (code) {
            "ru" -> return ru
            "uk" -> 0
            "be" -> 1
            "de" -> 2
            else -> return en
        }
        table[en]?.let { return it[column] }
        if (made.size > 300) made.clear()
        return made.getOrPut("$code$en") {
            patterns.firstNotNullOfOrNull { one ->
                one.regex.matchEntire(en)?.let { found ->
                    var i = 0
                    Regex("\\{\\}").replace(one.words[column]) { found.groupValues[++i] }
                }
            } ?: if (column == 2) en else ru
        }
    }

    private val forms = mapOf(
        "подписчик" to listOf("підписник|підписники|підписників", "падпісчык|падпісчыкі|падпісчыкаў", "Abonnent|Abonnenten"),
        "участник" to listOf("учасник|учасники|учасників", "удзельнік|удзельнікі|удзельнікаў", "Mitglied|Mitglieder"),
        "день" to listOf("день|дні|днів", "дзень|дні|дзён", "Tag|Tage"),
        "неделю" to listOf("тиждень|тижні|тижнів", "тыдзень|тыдні|тыдняў", "Woche|Wochen"),
        "месяц" to listOf("місяць|місяці|місяців", "месяц|месяцы|месяцаў", "Monat|Monate"),
        "голос" to listOf("голос|голоси|голосів", "голас|галасы|галасоў", "Stimme|Stimmen"),
        "файл" to listOf("файл|файли|файлів", "файл|файлы|файлаў", "Datei|Dateien"),
    )

    fun many(count: Int, one: String, few: String, lots: String, en: String, enMany: String): String {
        val words = when (code) {
            "ru" -> listOf(one, few, lots)
            "uk" -> forms[one]?.get(0)?.split('|')
            "be" -> forms[one]?.get(1)?.split('|')
            "de" -> forms[one]?.get(2)?.split('|')
            else -> null
        } ?: listOf(en, enMany)
        val tens = count % 100
        return "$count " + when {
            words.size == 2 -> if (count == 1) words[0] else words[1]
            tens in 11..14 -> words[2]
            count % 10 == 1 -> words[0]
            count % 10 in 2..4 -> words[1]
            else -> words[2]
        }
    }
}
