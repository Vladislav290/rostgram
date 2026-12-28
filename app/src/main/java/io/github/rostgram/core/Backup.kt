package io.github.rostgram.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * A copy of what Telegram does not keep: settings, servers and the phrases of chats, closed with a password (scrypt,
 * AES-256-GCM). The account itself is not inside: whoever has the file and the password must not be able to sign in.
 */
object Backup {
    const val SHORTEST = 8

    suspend fun make(password: String): ByteArray = withContext(Dispatchers.Default) {
        val inside = JSONObject().put("settings", Prefs.dump()).put("servers", JSONArray(Tunnel.kept.value.map { JSONObject().put("raw", it.raw).put("from", it.from) }))
            .put("me", Store.me).put("phrases", Phrases.dump())
        lock(password, inside)
    }

    internal fun lock(password: String, inside: JSONObject): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val key = Rost.derive(password, "rostgram-backup:$salt") ?: error("scrypt")
        return JSONObject().put("rostgram", 1).put("salt", salt).put("data", Rost.seal(key, inside.toString().toByteArray()) ?: error("aes")).toString().toByteArray()
    }

    internal fun unlock(password: String, file: ByteArray): JSONObject {
        val outside = runCatching { JSONObject(String(file)).also { check(it.getInt("rostgram") == 1) } }.getOrElse { throw TdError(0, say("Это не копия RostGram", "This is not a copy of RostGram")) }
        val key = Rost.derive(password, "rostgram-backup:${outside.getString("salt")}") ?: error("scrypt")
        return JSONObject(String(Rost.unseal(key, outside.getString("data")) ?: throw TdError(0, say("Пароль не подошёл", "The password is wrong"))))
    }

    /** Phrases come back only into the account that they were made in: chats of others have the same numbers. */
    suspend fun restore(password: String, file: ByteArray): Boolean = withContext(Dispatchers.Default) {
        val inside = unlock(password, file)
        Prefs.load(inside.getJSONObject("settings"))
        inside.getJSONArray("servers").let { all -> Tunnel.restore((0 until all.length()).map(all::getJSONObject).map { Tunnel.Kept(it.getString("raw"), it.optString("from")) }) }
        val same = inside.optLong("me") == Store.me
        if (same) Phrases.load(inside.getJSONObject("phrases"))
        same
    }
}
