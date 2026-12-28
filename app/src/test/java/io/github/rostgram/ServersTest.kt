package io.github.rostgram

import io.github.rostgram.core.Bitmask
import io.github.rostgram.core.Core
import io.github.rostgram.core.Servers
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/** Every kind of server. tools/check-servers.ps1 gives the written files to the real sing-box and Xray. */
class ServersTest {
    private val id = "11111111-2222-4333-8444-555555555555"
    private val key = "SbVKOEMjK0sIlbwg4akyBg5mL5KZwwB-ed4eEE7YnRc"
    private val folder = File("build/servers").apply { mkdirs() }

    private fun check(name: String, link: String, core: Core = Core.SingBox): JSONObject {
        val server = Servers.read(link).single()
        assertEquals(core, server.core)
        val way = server.make("192.0.2.7")
        val whole = if (core == Core.Xray) Servers.xray(way, 19160, "rost", "secret") else Servers.singBox(way, 19160, "rost", "secret")
        File(folder, "$name.${if (core == Core.Xray) "xray" else "singbox"}.json").writeText(whole.toString(1))
        return way
    }

    @Test
    fun links() {
        val reality = check("reality", "vless://$id@example.com:443?type=tcp&security=reality&pbk=$key&fp=chrome&sni=www.example.org&sid=6ba85179e30d4fc2&flow=xtls-rprx-vision#%D0%A1%D0%B5%D1%80%D0%B2%D0%B5%D1%80")
        assertEquals("192.0.2.7", reality.getString("server"))
        assertEquals("www.example.org", reality.getJSONObject("tls").getString("server_name"))
        assertEquals("Сервер", Servers.one("vless://$id@example.com:443?security=tls#%D0%A1%D0%B5%D1%80%D0%B2%D0%B5%D1%80")!!.name)
        val socket = check("vless-ws", "vless://$id@example.com:8443?type=ws&security=tls&path=%2Fchat%3Fed%3D2048&host=cdn.example.org")
        assertEquals("/chat", socket.getJSONObject("transport").getString("path"))
        assertEquals("cdn.example.org", socket.getJSONObject("tls").getString("server_name"))
        check("vless-grpc", "vless://$id@example.com:443?type=grpc&security=reality&pbk=$key&serviceName=grpc&sni=a.example")
        check("trojan", "trojan://p%40ss@example.com:443?sni=a.example&alpn=h2,http/1.1#t")
        check("ss", "ss://" + Base64.getEncoder().withoutPadding().encodeToString("aes-256-gcm:pa:ss".toByteArray()) + "@example.com:8388#s").let { assertEquals("pa:ss", it.getString("password")) }
        check("ss-old", "ss://" + Base64.getEncoder().encodeToString("aes-256-gcm:pass@example.com:8388".toByteArray()) + "#old").let { assertEquals(8388, it.getInt("server_port")) }
        check("hysteria", "hy2://pass@example.com:443?sni=a.example&obfs=salamander&obfs-password=x&insecure=1")
        check("hysteria-ports", "hysteria2://pass@example.com:443?mport=20000-30000&sni=a.example")
        check("tuic", "tuic://$id:pass@example.com:443?sni=a.example&alpn=h3&congestion_control=bbr")
        check("anytls", "anytls://pass@example.com:443?sni=a.example")
        check("socks", "socks5://name:word@example.com:1080")
        check("openconnect", "openconnect://name:word@vpn.example.com")
        val vmess = JSONObject().put("v", "2").put("ps", "имя").put("add", "example.com").put("port", "443").put("id", id).put("aid", "0").put("net", "ws").put("path", "/a").put("host", "h.example").put("tls", "tls")
        check("vmess", "vmess://" + Base64.getEncoder().encodeToString(vmess.toString().toByteArray()))
    }

    @Test
    fun xray() {
        val way = check("xhttp", "vless://$id@example.com:443?type=xhttp&security=reality&pbk=$key&sni=a.example&sid=ab&path=%2Fx&mode=auto&encryption=none", Core.Xray)
        assertEquals("/x", way.getJSONObject("streamSettings").getJSONObject("xhttpSettings").getString("path"))
        check("xhttp-tls", "trojan://pass@example.com:443?type=xhttp&security=tls&sni=a.example&host=b.example&path=%2Fx", Core.Xray)
    }

    @Test
    fun files() {
        val private = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val conf = "[Interface]\nPrivateKey = $private\nAddress = 10.0.0.2/32, fd00::2\nDNS = 1.1.1.1\n\n[Peer]\nPublicKey = $private\nEndpoint = example.com:51820\nAllowedIPs = 0.0.0.0/0, ::/0\n"
        check("wireguard", conf)
        assertThrows(Servers.Unreadable::class.java) { Servers.read(conf.replace("DNS", "Jc = 4\nDNS")) }
        val authority = File("src/main/assets/riseup.crt").readText().trim()
        check("openvpn", "client\nremote example.com 443 tcp\ncipher AES-256-GCM\nauth SHA256\nremote-cert-tls server\n<ca>\n$authority\n</ca>\n")
    }

    @Test
    fun telegram() {
        val server = Servers.read("tg://proxy?server=1.2.3.4&port=443&secret=ee00").single()
        assertEquals(Core.Telegram, server.core)
        assertEquals("ee00", server.make("").getString("secret"))
        assertEquals("SOCKS5", Servers.read("https://t.me/socks?server=1.2.3.4&port=1080").single().kind)
    }

    @Test
    fun subscriptions() {
        val links = "trojan://a@one.example:443\nnonsense\nvless://$id@two.example:443?security=tls\nssr://what"
        assertEquals(listOf("one.example", "two.example"), Servers.read(Base64.getEncoder().encodeToString(links.toByteArray())).map { it.host })
        assertTrue(Servers.read("hello there").isEmpty())
        // Names with a space come from people who type them.
        assertEquals(listOf("Мой сервер", "два"), Servers.read("trojan://a@one.example:443#Мой сервер trojan://b@two.example:443#два").map { it.name })
        assertNull(Servers.one("https://example.com"))
    }

    @Test
    fun bitmask() {
        val list = JSONObject("""{"gateways":[{"location":"Paris","ip_address":"192.0.2.1"},{"location":"Miami","ip_address":"192.0.2.2"}]}""")
        val way = Bitmask.way("Paris", "CA", "-----BEGIN RSA PRIVATE KEY-----\nk\n-----END RSA PRIVATE KEY-----\n-----BEGIN CERTIFICATE-----\nc\n-----END CERTIFICATE-----", list)
        val servers = way.getJSONArray("servers")
        assertEquals(2, servers.length())
        assertEquals("192.0.2.1", servers.getJSONObject(0).getString("server"))
        assertTrue(way.getJSONObject("tls").getJSONArray("client_key").getString(0).startsWith("-----BEGIN RSA PRIVATE KEY"))
    }
}
