package io.github.rostgram.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The free servers of Riseup, the same that the Bitmask app uses. No account: the server hands out a certificate that
 * is the same kind for everybody and lives for a month.
 */
object Bitmask {
    val cities = listOf("Amsterdam", "Paris", "Montreal", "Miami")
    private const val HOME = "https://api.black.riseup.net/3"
    private const val DAY = 86_400_000L

    private fun fetch(path: String): String = (URL("$HOME/$path").openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection).run {
        connectTimeout = 15_000
        readTimeout = 15_000
        try {
            check(responseCode == 200) { "$responseCode" }
            inputStream.bufferedReader().use { it.readText() }
        } finally {
            disconnect()
        }
    }

    /** The way to the servers of a city. What was fetched before is used while it is fresh, or if Riseup itself is blocked. */
    suspend fun way(city: String, authority: String, vault: Vault): JSONObject = withContext(Dispatchers.IO) {
        val old = runCatching { JSONObject(String(vault.read("bitmask")!!)) }.getOrNull()
        val age = System.currentTimeMillis() - (old?.optLong("at") ?: 0)
        val data = if (old != null && age < 14 * DAY) old else try {
            JSONObject().put("at", System.currentTimeMillis()).put("pass", fetch("cert")).put("list", fetch("config/eip-service.json")).also { vault.write("bitmask", it.toString().toByteArray()) }
        } catch (error: Exception) {
            if (old == null || age > 28 * DAY) throw error
            old
        }
        way(city, authority, data.getString("pass"), JSONObject(data.getString("list")))
    }

    internal fun way(city: String, authority: String, pass: String, list: JSONObject): JSONObject {
        fun part(name: String) = Regex("(?s)-----BEGIN [A-Z ]*$name-----.*?-----END [A-Z ]*$name-----").find(pass)?.value ?: error("no $name")
        val all = list.getJSONArray("gateways").let { gates -> (0 until gates.length()).map(gates::getJSONObject) }
        val near = all.filter { it.optString("location") == city }.ifEmpty { all }.map { it.getString("ip_address") }.shuffled().take(3)
        val tls = JSONObject().put("certificate", org.json.JSONArray(listOf(authority))).put("client_certificate", org.json.JSONArray(listOf(part("CERTIFICATE")))).put("client_key", org.json.JSONArray(listOf(part("PRIVATE KEY"))))
            .put("remote_certificate_tls", "server").put("version_min", "1.2")
        // UDP is faster, TCP gets through where UDP is cut.
        return Servers.ovpn(near.map { Triple(it, 1194, "udp") } + near.map { Triple(it, 80, "tcp") }, tls, listOf("AES-256-GCM"), "SHA512")
    }
}
