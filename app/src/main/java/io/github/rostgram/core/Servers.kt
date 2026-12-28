package io.github.rostgram.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/** Which program carries a server. Telegram's own proxies need none, TDLib speaks to them itself. */
enum class Core { SingBox, Xray, Telegram }

/**
 * A server the person has added: a link of any common VPN app, a WireGuard or OpenVPN file, or a proxy of Telegram.
 * [raw] is the only thing that is kept, all the rest is read from it.
 */
class Server(val raw: String, val name: String, val kind: String, val core: Core, val host: String, internal val make: (address: String) -> JSONObject)

/** Reads servers and writes the settings for the programs. Knows nothing of Android, so all of it is tested. */
object Servers {
    class Unreadable(message: String) : Exception(message)

    /** Everything that can be found in a text: links line by line, a subscription in base64, or one whole file. */
    fun read(text: String): List<Server> {
        val clean = text.trim()
        if (clean.contains("[Interface]")) return listOf(wireguard(clean))
        if (Regex("(?m)^\\s*remote\\s+\\S+").containsMatchIn(clean) && clean.contains("<ca>")) return listOf(openvpn(clean))
        val lines = if ("://" in clean) clean else decode(clean)?.takeIf { "://" in it } ?: return emptyList()
        return lines.split(Regex("\\s+(?=[a-z0-9]+://)|[\\r\\n]+")).mapNotNull { line -> runCatching { one(line.trim()) }.getOrNull() }
    }

    /** One link. Throws when it is of a known kind but cannot be used. */
    fun one(link: String): Server? {
        val scheme = link.substringBefore("://", "").lowercase()
        return when (scheme) {
            "vless" -> vless(link)
            "vmess" -> vmess(link)
            "trojan" -> trojan(link)
            "ss" -> shadowsocks(link)
            "hysteria2", "hy2" -> hysteria(link)
            "tuic" -> tuic(link)
            "anytls" -> anytls(link)
            "socks", "socks5" -> socks(link)
            "openconnect" -> openconnect(link)
            "bitmask" -> Server(link, "Bitmask · ${text(link.substringAfter("://"))}", "Bitmask", Core.SingBox, "") { error("made by Bitmask") }
            "tg" -> if (link.startsWith("tg://proxy") || link.startsWith("tg://socks")) telegram(link) else null
            "https", "http" -> if (Regex("https?://(t|telegram)\\.me/(proxy|socks)\\?.+").matches(link)) telegram(link) else null
            else -> null
        }
    }

    // ---- settings of the programs

    /** The whole file for sing-box. The door is on this phone only and has a password, so other apps cannot use it. */
    fun singBox(way: JSONObject, port: Int, user: String, password: String): JSONObject {
        way.put("tag", "out")
        val endpoint = way.getString("type") in setOf("wireguard", "openvpn-client", "openconnect")
        return JSONObject()
            .put("log", JSONObject().put("level", "error"))
            .put("dns", JSONObject().put("servers", list(JSONObject().put("type", "https").put("tag", "dns").put("server", "1.1.1.1").put("detour", "out"))).put("strategy", "prefer_ipv4"))
            .put("inbounds", list(JSONObject().put("type", "socks").put("listen", "127.0.0.1").put("listen_port", port).put("users", list(JSONObject().put("username", user).put("password", password)))))
            .put(if (endpoint) "endpoints" else "outbounds", list(way))
            .put("route", JSONObject().put("final", "out").put("auto_detect_interface", false))
    }

    fun xray(way: JSONObject, port: Int, user: String, password: String): JSONObject = JSONObject()
        .put("log", JSONObject().put("loglevel", "error").put("access", "none"))
        .put("inbounds", list(JSONObject().put("listen", "127.0.0.1").put("port", port).put("protocol", "socks").put("settings", JSONObject().put("auth", "password").put("udp", false).put("accounts", list(JSONObject().put("user", user).put("pass", password))))))
        .put("outbounds", list(way))

    // ---- links

    private class Link(link: String) {
        private val head = link.substringBefore('#')
        val name = if ('#' in link) text(link.substringAfter('#')) else ""
        private val uri = URI(head.substringBefore('?').replace(" ", "%20").removeSuffix("/"))
        val user = text(uri.rawUserInfo ?: uri.rawAuthority.orEmpty().substringBeforeLast('@', ""))
        val host = (uri.host ?: uri.rawAuthority.orEmpty().substringAfterLast('@').substringBeforeLast(':')).trim('[', ']')
        val port = (uri.port.takeIf { it > 0 } ?: uri.rawAuthority.orEmpty().substringAfterLast(':').substringBefore(',').substringBefore('-').toIntOrNull()) ?: 443
        val asked = head.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=').lowercase() to text(it.substringAfter('=')) }
        operator fun get(vararg names: String) = names.firstNotNullOfOrNull { asked[it]?.ifEmpty { null } }
        fun title() = name.ifEmpty { host }

        init {
            require(host.isNotEmpty() && port in 1..65535) { "no address" }
        }
    }

    private fun vless(raw: String): Server {
        val link = Link(raw)
        val network = network(link["type"])
        val strong = link["encryption"]?.takeIf { it != "none" }
        // Only Xray speaks XHTTP and the encryption inside VLESS.
        if (network == "xhttp" || strong != null) return Server(raw, link.title(), if (network == "xhttp") "VLESS XHTTP" else "VLESS", Core.Xray, link.host) { address ->
            JSONObject().put("protocol", "vless").put("settings", JSONObject().put("address", address).put("port", link.port).put("id", link.user).put("encryption", strong ?: "none").put("flow", link["flow"].orEmpty()))
                .put("streamSettings", stream(link, network))
        }
        return Server(raw, link.title(), if (link["security"] == "reality") "VLESS Reality" else "VLESS", Core.SingBox, link.host) { address ->
            base("vless", address, link.port).put("uuid", link.user).put("flow", link["flow"]).put("packet_encoding", "xudp").put("tls", tls(link, link["security"])).put("transport", transport(link, network))
        }
    }

    private fun trojan(raw: String): Server {
        val link = Link(raw)
        val network = network(link["type"])
        if (network == "xhttp") return Server(raw, link.title(), "Trojan XHTTP", Core.Xray, link.host) { address ->
            JSONObject().put("protocol", "trojan").put("settings", JSONObject().put("address", address).put("port", link.port).put("password", link.user)).put("streamSettings", stream(link, network))
        }
        return Server(raw, link.title(), "Trojan", Core.SingBox, link.host) { address ->
            base("trojan", address, link.port).put("password", link.user).put("tls", tls(link, link["security"] ?: "tls")).put("transport", transport(link, network))
        }
    }

    private fun vmess(raw: String): Server {
        val json = JSONObject(decode(raw.substringAfter("://")) ?: throw Unreadable("vmess"))
        fun value(key: String) = json.opt(key)?.toString()?.trim()?.ifEmpty { null }
        val host = value("add") ?: throw Unreadable("vmess")
        // The same words as in the other links, so that they are read in one place.
        val query = listOf("type" to value("net"), "path" to value("path"), "host" to value("host"), "sni" to value("sni"), "alpn" to value("alpn"), "fp" to value("fp"), "servicename" to value("path"), "headertype" to value("type"))
            .filter { it.second != null }.joinToString("&") { "${it.first}=${java.net.URLEncoder.encode(it.second!!, "UTF-8").replace("+", "%20")}" }
        val link = Link("vmess://x@${if (':' in host) "[$host]" else host}:${value("port") ?: "443"}?$query")
        val network = network(link["type"])
        val security = if (value("tls") == "tls") "tls" else "none"
        if (network == "xhttp") return Server(raw, value("ps") ?: host, "VMess XHTTP", Core.Xray, host) { address ->
            JSONObject().put("protocol", "vmess").put("settings", JSONObject().put("address", address).put("port", link.port).put("id", value("id")).put("security", value("scy") ?: "auto"))
                .put("streamSettings", stream(link, network, security))
        }
        return Server(raw, value("ps") ?: host, "VMess", Core.SingBox, host) { address ->
            base("vmess", address, link.port).put("uuid", value("id")).put("security", value("scy") ?: "auto").put("alter_id", value("aid")?.toIntOrNull() ?: 0).put("tls", tls(link, security)).put("transport", transport(link, network))
        }
    }

    private fun shadowsocks(raw: String): Server {
        val body = raw.substringAfter("://")
        // The old form hides everything in base64, the new one only the password.
        val whole = if ('@' in body.substringBefore('#')) raw else "ss://" + (decode(body.substringBefore('#').substringBefore('?')) ?: throw Unreadable("ss")).let { it.substringBeforeLast('@').let(java.net.URLEncoder::encode) + "@" + it.substringAfterLast('@') } + (if ('#' in body) "#" + body.substringAfter('#') else "")
        val link = Link(whole)
        val secret = if (':' in link.user) link.user else decode(link.user) ?: throw Unreadable("ss")
        val plugin = link["plugin"]
        return Server(raw, link.title(), "Shadowsocks", Core.SingBox, link.host) { address ->
            base("shadowsocks", address, link.port).put("method", secret.substringBefore(':')).put("password", secret.substringAfter(':')).apply {
                if (plugin != null) put("plugin", plugin.substringBefore(';').replace("simple-obfs", "obfs-local")).put("plugin_opts", plugin.substringAfter(';', ""))
            }
        }
    }

    private fun hysteria(raw: String): Server {
        val link = Link(raw)
        return Server(raw, link.title(), "Hysteria 2", Core.SingBox, link.host) { address ->
            base("hysteria2", address, link.port).put("password", link.user).put("tls", tls(link, "tls", quic = true)).apply {
                link["mport"]?.let { ports -> remove("server_port"); put("server_ports", JSONArray(ports.split(',').map { if ('-' in it) it.replace('-', ':') else "$it:$it" })) }
                link["obfs-password"]?.let { put("obfs", JSONObject().put("type", link["obfs"] ?: "salamander").put("password", it)) }
            }
        }
    }

    private fun tuic(raw: String): Server {
        val link = Link(raw)
        return Server(raw, link.title(), "TUIC", Core.SingBox, link.host) { address ->
            base("tuic", address, link.port).put("uuid", link.user.substringBefore(':')).put("password", link.user.substringAfter(':', "")).put("congestion_control", link["congestion_control"] ?: "bbr").put("tls", tls(link, "tls", quic = true))
        }
    }

    private fun anytls(raw: String): Server {
        val link = Link(raw)
        return Server(raw, link.title(), "AnyTLS", Core.SingBox, link.host) { address -> base("anytls", address, link.port).put("password", link.user).put("tls", tls(link, "tls")) }
    }

    private fun socks(raw: String): Server {
        val link = Link(raw)
        val secret = if (':' in link.user || link.user.isEmpty()) link.user else decode(link.user) ?: link.user
        return Server(raw, link.title(), "SOCKS5", Core.SingBox, link.host) { address ->
            base("socks", address, link.port).apply { if (secret.isNotEmpty()) put("username", secret.substringBefore(':')).put("password", secret.substringAfter(':', "")) }
        }
    }

    /** openconnect://name:password@server?flavor=anyconnect, the networks of companies. */
    private fun openconnect(raw: String): Server {
        val link = Link(raw)
        return Server(raw, link.title(), "OpenConnect", Core.SingBox, link.host) { address ->
            JSONObject().put("type", "openconnect").put("server", if (link.port == 443) address else "$address:${link.port}").put("flavor", link["flavor"] ?: "anyconnect")
                .put("username", link.user.substringBefore(':')).put("password", link.user.substringAfter(':', "")).put("auth_group", link["group"]).put("tls", JSONObject().put("server_name", link.host))
        }
    }

    private fun telegram(raw: String): Server {
        val asked = raw.substringAfter('?').substringBefore('#').split('&').associate { it.substringBefore('=') to text(it.substringAfter('=', "")) }
        val host = asked["server"].orEmpty()
        val port = asked["port"]?.toIntOrNull() ?: 0
        if (host.isEmpty() || port !in 1..65535) throw Unreadable("proxy")
        val secret = asked["secret"]
        return Server(raw, host, if (secret != null) "MTProto" else "SOCKS5", Core.Telegram, host) {
            JSONObject().put("server", host).put("port", port).put("secret", secret).put("user", asked["user"].orEmpty()).put("pass", asked["pass"].orEmpty())
        }
    }

    // ---- files

    private fun wireguard(text: String): Server {
        var part = ""
        val own = HashMap<String, String>()
        val peer = HashMap<String, String>()
        for (line in text.lines().map { it.substringBefore('#').trim() }) {
            if (line.startsWith("[")) part = line.lowercase() else if ('=' in line) (if (part == "[peer]") peer else own)[line.substringBefore('=').trim().lowercase()] = line.substringAfter('=').trim()
        }
        if (own.keys.any { it in setOf("jc", "jmin", "s1", "h1", "i1") }) throw Unreadable("AmneziaWG")
        val point = peer["endpoint"] ?: throw Unreadable("WireGuard")
        val host = point.substringBeforeLast(':').trim('[', ']')
        val port = point.substringAfterLast(':').toInt()
        fun many(value: String?) = JSONArray(value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() })
        return Server(text, host, "WireGuard", Core.SingBox, host) { address ->
            JSONObject().put("type", "wireguard").put("mtu", own["mtu"]?.toIntOrNull() ?: 1280).put("private_key", own.getValue("privatekey"))
                .put("address", JSONArray(many(own["address"]).let { all -> (0 until all.length()).map { all.getString(it) }.map { if ('/' in it) it else if (':' in it) "$it/128" else "$it/32" } }))
                .put("peers", list(JSONObject().put("address", address).put("port", port).put("public_key", peer.getValue("publickey")).put("pre_shared_key", peer["presharedkey"])
                    .put("allowed_ips", many(peer["allowedips"] ?: "0.0.0.0/0")).put("persistent_keepalive_interval", peer["persistentkeepalive"]?.toIntOrNull() ?: 25)
                    .apply { peer["reserved"]?.let { put("reserved", JSONArray(it.trim('[', ']').split(',').map { one -> one.trim().toInt() })) } }))
        }
    }

    private fun openvpn(text: String): Server {
        fun block(name: String) = Regex("(?s)<$name>(.*?)</$name>").find(text)?.groupValues?.get(1)?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }?.joinToString("\n")
        val lines = text.replace(Regex("(?s)<([\\w-]+)>.*?</\\1>"), "").lines().map { it.trim() }.filter { it.isNotEmpty() && it[0] !in "#;" }.map { it.split(Regex("\\s+")) }
        fun value(name: String) = lines.firstOrNull { it[0] == name }?.getOrNull(1)
        val common = value("proto") ?: "udp"
        val remote = lines.first { it[0] == "remote" }
        val port = remote.getOrNull(2)?.toIntOrNull() ?: value("port")?.toIntOrNull() ?: 1194
        if (lines.any { it[0] == "auth-user-pass" } && block("auth-user-pass") == null) throw Unreadable("OpenVPN: login")
        return Server(text, remote[1], "OpenVPN", Core.SingBox, remote[1]) { address ->
            val tls = JSONObject().put("certificate", list(block("ca"))).put("version_min", value("tls-version-min") ?: "1.2").put("remote_certificate_tls", if (value("remote-cert-tls") == "server") "server" else null)
            block("cert")?.let { tls.put("client_certificate", list(it)).put("client_key", list(block("key"))) }
            for ((name, type) in listOf("tls-crypt-v2" to "tls_crypt_v2", "tls-crypt" to "tls_crypt", "tls-auth" to "tls_auth")) block(name)?.let { key ->
                tls.put("control_wrap", JSONObject().put("type", type).put("key", list(key)).apply { if (type == "tls_auth") put("direction", if (value("key-direction") == "0") "server" else "client") })
            }
            val ciphers = (value("data-ciphers") ?: value("cipher") ?: "AES-256-GCM:AES-128-GCM").split(':')
            ovpn(listOf(Triple(address, port, if ((remote.getOrNull(3) ?: common).startsWith("tcp")) "tcp" else "udp")), tls, ciphers, value("auth")).apply {
                block("auth-user-pass")?.lines()?.let { put("username", it[0]).put("password", it.getOrElse(1) { "" }) }
            }
        }
    }

    internal fun ovpn(servers: List<Triple<String, Int, String>>, tls: JSONObject, ciphers: List<String>, auth: String?): JSONObject = JSONObject().put("type", "openvpn-client")
        .put("servers", JSONArray(servers.map { JSONObject().put("server", it.first).put("server_port", it.second).put("network", it.third) }))
        .put("tls", tls).put("data_ciphers", JSONArray(ciphers)).put("auth", auth).put("ping_interval", "10s").put("ping_restart", "30s")

    // ---- parts that the links have in common

    private fun base(type: String, address: String, port: Int) = JSONObject().put("type", type).put("server", address).put("server_port", port)

    private fun network(name: String?) = when (val low = name?.lowercase()) {
        null, "", "raw", "none" -> "tcp"
        "splithttp" -> "xhttp"
        "h2" -> "http"
        else -> low
    }

    private fun tls(link: Link, security: String?, quic: Boolean = false): JSONObject? {
        if (security != "tls" && security != "reality") return null
        val result = JSONObject().put("enabled", true).put("server_name", link["sni", "peer"] ?: link["host"] ?: link.host)
        if (link["allowinsecure", "insecure", "allow_insecure"] in setOf("1", "true")) result.put("insecure", true)
        link["alpn"]?.let { result.put("alpn", JSONArray(it.split(','))) }
        // Looks like a browser: a plain hello of Go is easy to tell.
        if (!quic) result.put("utls", JSONObject().put("enabled", true).put("fingerprint", link["fp"] ?: "chrome"))
        if (security == "reality") result.put("reality", JSONObject().put("enabled", true).put("public_key", link["pbk"]).put("short_id", link["sid"].orEmpty()))
        return result
    }

    private fun transport(link: Link, network: String): JSONObject? = when (network) {
        "tcp" -> if (link["headertype"] == "http") JSONObject().put("type", "http").put("path", link["path"] ?: "/").put("host", JSONArray(link["host"].orEmpty().split(',').filter { it.isNotEmpty() })) else null
        "ws" -> {
            val path = link["path"] ?: "/"
            val early = Regex("[?&]ed=(\\d+)").find(path)?.groupValues?.get(1)?.toIntOrNull()
            JSONObject().put("type", "ws").put("path", path.substringBefore("?ed=")).put("headers", link["host"]?.let { JSONObject().put("Host", it) })
                .apply { if (early != null) put("max_early_data", early).put("early_data_header_name", "Sec-WebSocket-Protocol") }
        }
        "grpc" -> JSONObject().put("type", "grpc").put("service_name", link["servicename"].orEmpty())
        "httpupgrade" -> JSONObject().put("type", "httpupgrade").put("path", link["path"] ?: "/").put("host", link["host"])
        "http" -> JSONObject().put("type", "http").put("path", link["path"] ?: "/").put("host", JSONArray(link["host"].orEmpty().split(',').filter { it.isNotEmpty() }))
        else -> throw Unreadable(network)
    }

    private fun stream(link: Link, network: String, security: String = link["security"] ?: "none"): JSONObject {
        val name = link["sni", "peer"] ?: link["host"] ?: link.host
        val result = JSONObject().put("network", network).put("security", security)
        if (security == "reality") result.put("realitySettings", JSONObject().put("serverName", name).put("fingerprint", link["fp"] ?: "chrome").put("publicKey", link["pbk"]).put("shortId", link["sid"].orEmpty()).put("spiderX", link["spx"].orEmpty()))
        if (security == "tls") result.put("tlsSettings", JSONObject().put("serverName", name).put("fingerprint", link["fp"] ?: "chrome").apply { link["alpn"]?.let { put("alpn", JSONArray(it.split(','))) } })
        when (network) {
            "xhttp" -> result.put("xhttpSettings", JSONObject().put("path", link["path"] ?: "/").put("host", link["host"]).put("mode", link["mode"] ?: "auto").put("extra", link["extra"]?.let { runCatching { JSONObject(it) }.getOrNull() }))
            "ws" -> result.put("wsSettings", JSONObject().put("path", link["path"] ?: "/").put("host", link["host"]))
            "grpc" -> result.put("grpcSettings", JSONObject().put("serviceName", link["servicename"].orEmpty()))
            "httpupgrade" -> result.put("httpupgradeSettings", JSONObject().put("path", link["path"] ?: "/").put("host", link["host"]))
        }
        return result
    }

    private fun list(vararg one: Any?) = JSONArray(one.toList())
    private fun text(value: String): String = runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)

    private fun decode(value: String): String? = runCatching {
        val clean = value.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/').trimEnd('=')
        String(Base64.getDecoder().decode(clean + "=".repeat((4 - clean.length % 4) % 4)))
    }.getOrNull()
}
