package io.github.rostgram.core

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberToCarrierMapper
import com.google.i18n.phonenumbers.PhoneNumberToTimeZonesMapper
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.IDN
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * What is openly known about a number, a mail address and a site. A number is read on the phone itself, by the plan of
 * numbers: who it belongs to is not in it. Leaked data is not asked, and no site is asked whether somebody is registered.
 */
object Lookup {
    enum class Kind { Nick, Phone, Mail, Site }

    /** One line of the answer; with [url] it can be opened. */
    data class Fact(val title: String, val text: String, val url: String = "")

    class Number(val full: String, val facts: List<Fact>)

    fun guess(text: String): Kind = text.trim().let {
        when {
            mail(it) != null -> Kind.Mail
            Regex("\\+?[\\d ()-]{7,20}").matches(it) -> Kind.Phone
            else -> Kind.Nick
        }
    }

    // ---- a number

    /** Null if there is no such number. A number without "+" is read as one of [region]. */
    fun phone(text: String, region: String = Locale.getDefault().country.ifEmpty { "RU" }): Number? {
        val util = PhoneNumberUtil.getInstance()
        fun parse(from: String, where: String) = try {
            util.parse(from, where).takeIf(util::isValidNumber)
        } catch (_: NumberParseException) {
            null
        }
        // "8 912…" is how a number is written inside Russia, and "7912…" is the same one without its plus.
        val number = parse(text, region) ?: parse("+" + text.filter(Char::isDigit), region) ?: parse(text, "RU") ?: return null
        val tongue = Locale.forLanguageTag(Tongue.code)
        val code = util.getRegionCodeForNumber(number).orEmpty()
        val country = Locale.Builder().setRegion(code.takeIf { it.length == 2 } ?: "").build().getDisplayCountry(tongue)
        val place = PhoneNumberOfflineGeocoder.getInstance().getDescriptionForNumber(number, tongue)
        val carrier = PhoneNumberToCarrierMapper.getInstance().getNameForNumber(number, tongue)
        val zones = PhoneNumberToTimeZonesMapper.getInstance().getTimeZonesForNumber(number).filter { it != "Etc/Unknown" }
        val kind = when (util.getNumberType(number)) {
            PhoneNumberUtil.PhoneNumberType.MOBILE -> say("Мобильный", "Mobile")
            PhoneNumberUtil.PhoneNumberType.FIXED_LINE -> say("Городской", "Landline")
            PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE -> say("Мобильный или городской", "Mobile or landline")
            PhoneNumberUtil.PhoneNumberType.TOLL_FREE -> say("Бесплатная линия", "Toll-free")
            PhoneNumberUtil.PhoneNumberType.PREMIUM_RATE -> say("Платная линия, звонок может стоить дорого", "Premium line, a call can be expensive")
            PhoneNumberUtil.PhoneNumberType.VOIP -> say("Интернет-телефония", "Internet telephony")
            else -> say("Другой", "Another kind")
        }
        val full = util.format(number, PhoneNumberUtil.PhoneNumberFormat.E164)
        return Number(full, listOfNotNull(
            Fact(say("Номер", "Number"), util.format(number, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL)),
            Fact(say("Страна", "Country"), "${flag(code)} $country".trim()).takeIf { country.isNotEmpty() },
            Fact(say("Где выдан", "Where it was given out"), place).takeIf { place.isNotEmpty() && place != country },
            Fact(say("Оператор при выдаче", "Operator at the start"), carrier).takeIf { carrier.isNotEmpty() },
            Fact(say("Вид", "Kind"), kind),
            Fact(say("Часовой пояс", "Time zone"), zones.joinToString()).takeIf { zones.size in 1..3 },
        ))
    }

    private fun flag(code: String) = if (code.length == 2 && code.all { it in 'A'..'Z' }) code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else ""

    fun whatsApp(full: String) = "https://wa.me/${full.filter(Char::isDigit)}"
    fun web(text: String) = "https://duckduckgo.com/?q=" + URLEncoder.encode("\"$text\"", "UTF-8")

    // ---- a mail address

    /** The address in small letters, or null. */
    fun mail(text: String): String? = text.trim().lowercase().takeIf { Regex("[a-z0-9._%+-]{1,64}@[a-z0-9-]+(\\.[a-z0-9-]+)+").matches(it) }

    /** What the owner has written about themselves on Gravatar for everybody to see. Empty if there is nothing. */
    fun gravatar(mail: String): List<Fact> {
        val hash = MessageDigest.getInstance("SHA-256").digest(mail.toByteArray()).joinToString("") { "%02x".format(it) }
        return gravatarFacts(get("https://gravatar.com/$hash.json") ?: return emptyList())
    }

    internal fun gravatarFacts(json: String): List<Fact> {
        val one = JSONObject(json).optJSONArray("entry")?.optJSONObject(0) ?: return emptyList()
        val page = one.optString("profileUrl").takeIf { it.startsWith("https://") }.orEmpty()
        val accounts = one.optJSONArray("accounts")
        return listOfNotNull(
            Fact("Gravatar", one.optString("displayName").ifEmpty { one.optString("preferredUsername") }, page).takeIf { it.text.isNotEmpty() },
            Fact(say("О себе", "About"), one.optString("aboutMe")).takeIf { it.text.isNotEmpty() },
        ) + List(accounts?.length() ?: 0) { accounts!!.getJSONObject(it) }.mapNotNull { account ->
            account.optString("url").takeIf { it.startsWith("https://") }?.let { Fact(account.optString("name").ifEmpty { account.optString("shortname") }, it.removePrefix("https://"), it) }
        }
    }

    // ---- a site

    /** The bare name of a site out of anything that was pasted, or null. */
    fun domain(text: String): String? = runCatching { IDN.toASCII(text.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.")) }.getOrNull()
        ?.takeIf { it.length <= 253 && Regex("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}").matches(it) }

    /** When a site was registered and where: a shop that is two weeks old is a reason to think. */
    fun site(domain: String): List<Fact> = siteFacts(get("https://rdap.org/domain/$domain") ?: return emptyList(), System.currentTimeMillis())

    internal fun siteFacts(json: String, now: Long): List<Fact> {
        val all = JSONObject(json)
        val events = all.optJSONArray("events") ?: JSONArray()
        fun time(what: String) = (0 until events.length()).map(events::getJSONObject).firstOrNull { it.optString("eventAction") == what }
            ?.let { runCatching { java.time.OffsetDateTime.parse(it.getString("eventDate")).toLocalDate() }.getOrNull() }
        val born = time("registration")
        val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        val days = born?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }
        val entities = all.optJSONArray("entities") ?: JSONArray()
        // Only the company that sold the name. People who own it are not shown, even where the register does.
        val seller = (0 until entities.length()).map(entities::getJSONObject).firstOrNull { "registrar" in it.optJSONArray("roles")?.toString().orEmpty() }?.optJSONArray("vcardArray")?.optJSONArray(1)
            ?.let { card -> (0 until card.length()).map(card::getJSONArray).firstOrNull { it.optString(0) == "fn" }?.optString(3) }
        val servers = all.optJSONArray("nameservers")?.let { list -> List(list.length()) { list.getJSONObject(it).optString("ldhName").lowercase() } }.orEmpty()
        return listOfNotNull(
            born?.let { Fact(say("Зарегистрирован", "Registered"), "$it") },
            if (days != null && days in 0..90) Fact(say("Осторожно", "Careful"), say("Сайту всего $days дн. Мошеннические сайты обычно совсем новые", "The site is only $days days old. Sites of cheats are usually very new")) else null,
            time("expiration")?.let { Fact(say("Оплачен до", "Paid until"), "$it") },
            seller?.takeIf { it.isNotEmpty() }?.let { Fact(say("Регистратор", "Registrar"), it) },
            servers.takeIf { it.isNotEmpty() }?.let { Fact(say("Серверы имён", "Name servers"), it.take(4).joinToString("\n")) },
        )
    }

    /** Through Tor or the server, if one is on. Null if there is no such page; anything else that goes wrong is thrown. */
    private fun get(address: String): String? {
        var url = URL(address)
        repeat(5) {
            val connection = url.openConnection(Gate.java()) as HttpURLConnection
            try {
                connection.connectTimeout = 12_000
                connection.readTimeout = 12_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0")
                connection.setRequestProperty("Accept", "application/rdap+json, application/json")
                when (val code = connection.responseCode) {
                    200 -> return connection.inputStream.use { String(it.readNBytes(500_000)) }
                    404, 400 -> return null
                    in 300..399 -> url = URL(url, connection.getHeaderField("Location") ?: return null).also { if (it.protocol != "https") throw java.io.IOException("not safe") }
                    else -> throw java.io.IOException("HTTP $code")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw java.io.IOException("too many redirects")
    }
}
