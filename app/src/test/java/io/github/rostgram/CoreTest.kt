package io.github.rostgram

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Rost
import io.github.rostgram.core.Send
import io.github.rostgram.core.Words
import io.github.rostgram.core.many
import io.github.rostgram.phone.Wave
import io.github.rostgram.ui.Looks
import io.github.rostgram.ui.Palette
import io.github.rostgram.ui.bigEmoji
import io.github.rostgram.ui.initials
import io.github.rostgram.ui.point
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreTest {
    @Before
    fun russian() = Locale.setDefault(Locale.forLanguageTag("ru"))

    private fun text(value: String, vararg entities: TdApi.TextEntity) = TdApi.FormattedText(value, arrayOf(*entities))

    @Test
    fun `texts stay readable in every theme`() {
        for (one in Looks.all) for (dark in listOf(false, true)) for (black in listOf(false, true)) {
            if (black && !dark) continue
            val scheme = Palette.scheme(one.seed, dark, black)
            val chat = Looks.of(scheme, dark).chat
            val pairs = mapOf(
                "text" to (scheme.onSurface to scheme.surface), "soft text" to (scheme.onSurfaceVariant to scheme.surfaceContainerHighest),
                "button" to (scheme.onPrimary to scheme.primary), "container" to (scheme.onPrimaryContainer to scheme.primaryContainer),
                "link" to (scheme.primary to scheme.surface), "error" to (scheme.onErrorContainer to scheme.errorContainer),
                "their text" to (chat.onTheirs to chat.theirs), "my text" to (chat.onMine to chat.mine),
                "their link" to (chat.theirsAccent to chat.theirs), "my link" to (chat.mineAccent to chat.mine),
                "their time" to (chat.theirsSoft to chat.theirs), "my time" to (chat.mineSoft to chat.mine),
            )
            for ((name, pair) in pairs) {
                val contrast = Palette.contrast(pair.first, pair.second)
                assertTrue("${one.id} dark=$dark black=$black $name: $contrast", contrast >= 4.45f)
            }
        }
    }

    @Test
    fun `a tone has the asked lightness`() {
        for (hue in 0 until 360 step 30) for (tone in listOf(10f, 40f, 80f, 95f)) {
            val light = Palette.tone(Palette.Tint(hue.toFloat(), 0.15f), tone).luminance()
            val star = if (light > 0.008856f) 116 * Math.cbrt(light.toDouble()).toFloat() - 16 else 903.3f * light
            assertEquals("hue $hue", tone, star, 1.2f)
        }
    }

    @Test
    fun `a theme of another app is taken over and repaired`() {
        // White text on a nearly white bubble: as it is, it could not be read.
        val bad = "windowBackgroundWhite=#ff101418\nwindowBackgroundWhiteBlackText=#fff0f0f0\nchat_inBubble=#fff4f4f4\nchat_messageTextIn=#ffffffff\nchat_outBubble=#ff2b5278\nchats_actionBackground=#ff00aa88\n"
        val look = Looks.imported(Rost.theme(bad.toByteArray())!!, null)!!
        assertTrue(look.dark)
        assertEquals(Color(0xFF101418), look.scheme.surface)
        assertEquals(Color(0xFF2B5278), look.chat.mine)
        assertTrue(Palette.contrast(look.chat.onTheirs, look.chat.theirs) >= 4.5f)
        assertTrue(Palette.contrast(look.chat.onMine, look.chat.mine) >= 4.5f)
        assertTrue(Palette.contrast(look.scheme.onPrimary, look.scheme.primary) >= 4.5f)
        val desktop = Looks.imported(Rost.theme("windowBg: #ffffff;\nwindowFg: #111111;\nwindowBgActive: #aa3366;\nmsgOutBg: windowBgActive;".toByteArray())!!, null)!!
        assertFalse(desktop.dark)
        assertEquals(Color(0xFFAA3366), desktop.chat.mine)
        assertNull(Rost.theme("просто текст".toByteArray()))
    }

    @Test
    fun `both people come to the same key`() {
        val mine = Phrases.salt(TdApi.ChatTypePrivate(5), 9)
        val theirs = Phrases.salt(TdApi.ChatTypePrivate(9), 5)
        assertEquals("veilgram-chat-v1:u:5:9", mine)
        assertEquals(mine, theirs)
        assertEquals("veilgram-chat-v1:c:77", Phrases.salt(TdApi.ChatTypeSupergroup(77, false), 5))
        assertArrayEquals(Rost.derive("correct  horse ", mine), Rost.derive("correct horse", theirs))
    }

    @Test
    fun `a sealed text comes back whole`() {
        val key = Rost.derive("correct horse", "veilgram-chat-v1:u:1:2")!!
        val data = "{\"t\":\"привет 🌱\"}".toByteArray()
        val sealed = Rost.seal(key, data)!!
        assertTrue(Phrases.isSealed(sealed))
        assertArrayEquals(data, Rost.unseal(key, sealed))
        assertNull(Rost.unseal(key, sealed.dropLast(3) + "AAA"))
        assertEquals(19, Rost.fingerprint(key)!!.length)
    }

    @Test
    fun `a long sealed text fits into messages`() {
        val long = "Слово 🌱 \"кавычки\" ".repeat(900)
        val parts = Phrases.split(text(long, TdApi.TextEntity(0, long.length, TdApi.TextEntityTypeBold())))
        assertEquals(long, parts.joinToString("") { it.text })
        val key = ByteArray(32) { it.toByte() }
        for (part in parts) {
            val json = org.json.JSONObject().put("s", "1234567890").put("t", part.text).put("g", org.json.JSONArray().put(org.json.JSONArray().put(0).put(part.text.length).put("**")))
            assertTrue(Rost.seal(key, json.toString().toByteArray())!!.length <= 4096)
            assertEquals(0, part.entities.single().offset)
            assertEquals(part.text.length, part.entities.single().length)
        }
    }

    @Test
    fun `a long open text is cut between words`() {
        val long = "слово ".repeat(1500)
        val parts = Send.parts(text(long, TdApi.TextEntity(4090, 20, TdApi.TextEntityTypeItalic())))
        assertEquals(long, parts.joinToString("") { it.text })
        assertTrue(parts.all { it.text.length <= 4096 && !it.text.startsWith(" ") })
        assertEquals(20, parts.sumOf { part -> part.entities.sumOf { it.length } })
        assertEquals(1, Send.parts(text("коротко")).size)
    }

    @Test
    fun `the shape of a voice survives packing`() {
        val levels = List(100) { it * 7 % 32 }
        val packed = Wave.pack(levels)
        assertEquals(63, packed.size)
        assertEquals(levels, Wave.unpack(packed).take(100))
        assertEquals(listOf(9, 9), Wave.fit(listOf(1, 9, 9, 2), 2))
        assertEquals(42, Wave.fit(listOf(5), 42).size)
        assertEquals(listOf(0, 0), Wave.fit(emptyList(), 2))
    }

    @Test
    fun `places are read from text and links`() {
        assertEquals(52.2297 to 21.0122, point("52.2297, 21.0122"))
        assertEquals(52.2297 to 21.0122, point("https://www.google.com/maps/@52.2297,21.0122,15z"))
        assertEquals(-33.85 to 151.2, point("-33,85; 151,2"))
        assertNull(point("привет"))
        assertNull(point("95.5, 10.1"))
    }

    @Test
    fun `small words`() {
        assertEquals("1 чат", many(1, "чат", "чата", "чатов", "chat", "chats"))
        assertEquals("3 чата", many(3, "чат", "чата", "чатов", "chat", "chats"))
        assertEquals("12 чатов", many(12, "чат", "чата", "чатов", "chat", "chats"))
        assertEquals("22 чата", many(22, "чат", "чата", "чатов", "chat", "chats"))
        assertEquals("1:05", Words.clock(65))
        assertEquals("1:01:05", Words.clock(3665))
        assertEquals("ИП", initials("Иван Петров"))
        assertEquals("А", initials("Анна 🌱"))
        assertEquals(1, bigEmoji("🌱"))
        assertEquals(2, bigEmoji("👨‍👩‍👧❤️"))
        assertEquals(0, bigEmoji("🌱🌱🌱🌱"))
        assertEquals(0, bigEmoji("ок 🌱"))
        assertEquals(0, bigEmoji("12"))
    }

    @Test
    fun `an update is offered only when it is newer`() {
        assertTrue(Updates.newer("0.10.0", "0.9.9"))
        assertFalse(Updates.newer("0.1.0", "0.1.0"))
        assertFalse(Updates.newer("0.1.0", "0.2"))
    }

    @Test
    fun `the app asks for nothing it should not have`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val asked = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!.toSet()
        for (word in listOf("CONTACTS", "LOCATION", "PHONE_STATE", "PHONE_NUMBERS", "SMS", "CALL_LOG", "CAMERA", "QUERY_ALL_PACKAGES", "READ_EXTERNAL", "AD_ID", "GET_ACCOUNTS")) {
            assertTrue("asks for $word: $asked", asked.none { it.contains(word) })
        }
        assertNotNull(asked)
    }

    @Test
    fun `bridges are read as the bot sends them`() {
        val text = "Your bridges:\n\nobfs4 1.2.3.4:443 ABCDEF cert=x iat-mode=0\nBridge webtunnel [2001:db8::1]:443 ABC url=https://a.b/c\nhello there my friend\nobfs4 1.2.3.4:443 ABCDEF cert=x iat-mode=0"
        val found = io.github.rostgram.core.TorLink.bridges(text)
        org.junit.Assert.assertEquals(2, found.size)
        org.junit.Assert.assertTrue(found[1].startsWith("webtunnel "))
    }

    @Test
    fun `every text has all the languages`() {
        val lines = java.io.File("src/main/assets/words.txt").readLines()
        org.junit.Assert.assertTrue(lines.size > 400)
        lines.forEach { line ->
            val parts = line.split('|')
            org.junit.Assert.assertEquals(line, 4, parts.size)
            val holes = parts.map { it.split("{}").size }
            org.junit.Assert.assertEquals(line, 1, holes.distinct().size)
        }
    }

    @Test
    fun `a call without extra parameters gets an empty list of them`() {
        val fix = io.github.rostgram.call.Calls::parameters
        for (nothing in listOf(null, "", "  ", "null", "[]", "{\"cut")) org.junit.Assert.assertEquals("{}", fix(nothing))
        org.junit.Assert.assertEquals("{\"network_use_mtproto\":true}", fix(" {\"network_use_mtproto\":true} "))
    }

    @Test
    fun `everything that is said has a translation`() {
        val known = java.io.File("src/main/assets/words.txt").readLines().map { it.substringBefore('|') }.toSet()
        val said = Regex("""\bsay\("(?:[^"\\]|\\.)*",\s*"((?:[^"\\]|\\.)*)"\)""")
        val missing = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            said.findAll(file.readText()).map { it.groupValues[1] }.filter { '$' !in it && '\\' !in it }
        }.filter { it !in known }.toSet()
        org.junit.Assert.assertEquals(emptySet<String>(), missing)
    }

    @Test
    fun `root is seen and a clean phone is left in peace`() {
        val guard = io.github.rostgram.core.Guard
        val stock = "/dev/block/dm-0 / erofs ro 0 0\noverlay /vendor/lib overlay ro,lowerdir=/x 0 0\n/dev/block/dm-9 /data f2fs rw 0 0\nadb /dev/usb-ffs/adb functionfs rw 0 0"
        val clean = { name: String -> if (name == "ro.secure") "1" else if (name == "ro.build.tags") "release-keys" else "0" }
        org.junit.Assert.assertEquals(emptyList<String>(), guard.signs({ false }, stock, clean, "1"))
        org.junit.Assert.assertEquals(emptyList<String>(), guard.signs({ it == "/system/bin/busybox" }, stock, clean, ""))
        org.junit.Assert.assertEquals(listOf("/data/local/tmp/ksud"), guard.signs({ it == "/data/local/tmp/ksud" }, stock, clean, "1"))
        org.junit.Assert.assertEquals(1, guard.signs({ false }, "$stock\nKSU /system overlay ro 0 0", clean, "1").size)
        org.junit.Assert.assertEquals(listOf("SELinux: permissive"), guard.signs({ false }, stock, clean, "0"))
    }

    @Test
    fun `a copy opens only with its password`() {
        val inside = org.json.JSONObject().put("settings", org.json.JSONObject().put("corner", 9))
        val file = io.github.rostgram.core.Backup.lock("correct horse", inside)
        org.junit.Assert.assertFalse(String(file).contains("corner"))
        org.junit.Assert.assertEquals(9, io.github.rostgram.core.Backup.unlock("correct horse", file).getJSONObject("settings").getInt("corner"))
        org.junit.Assert.assertThrows(io.github.rostgram.core.TdError::class.java) { io.github.rostgram.core.Backup.unlock("wrong horse", file) }
        org.junit.Assert.assertThrows(io.github.rostgram.core.TdError::class.java) { io.github.rostgram.core.Backup.unlock("correct horse", "hello".toByteArray()) }
    }

    @Test
    fun `a chat becomes a file in every form`() {
        val rows = listOf(io.github.rostgram.core.Export.Row(0, "Анна", false, "a < b & \"c\""), io.github.rostgram.core.Export.Row(90_000, "Я", true, "две\nстроки"))
        fun make(form: io.github.rostgram.core.Export.Form) = StringBuilder().also { io.github.rostgram.core.Export.write("Чат", rows, form, it, java.time.ZoneOffset.UTC) }.toString()
        org.junit.Assert.assertTrue(make(io.github.rostgram.core.Export.Form.Text).startsWith("[1970-01-01 00:00] Анна: a < b"))
        org.junit.Assert.assertEquals(2, org.json.JSONObject(make(io.github.rostgram.core.Export.Form.Data)).getJSONArray("messages").length())
        val page = make(io.github.rostgram.core.Export.Form.Page)
        org.junit.Assert.assertTrue("a &lt; b &amp; &quot;c&quot;" in page && "<h2>1970-01-02</h2>" in page && "class=own" in page)
    }
}
