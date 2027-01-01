package io.github.rostgram.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Everything the person reads goes through here, see Tongue. */
fun say(ru: String, en: String): String = Tongue.say(ru, en)

/** "1 чат, 2 чата, 5 чатов". */
fun many(count: Int, one: String, few: String, lots: String, en: String, enMany: String): String = Tongue.many(count, one, few, lots, en, enMany)

/** Settings. The screens follow every change by themselves. */
object Prefs {
    private lateinit var store: SharedPreferences
    private val all = java.util.concurrent.CopyOnWriteArrayList<Kept<*>>()

    fun open(context: Context) {
        Tongue.open(context)
        store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    // Privacy
    var ghost by flag("ghost", false)
    var ghostTyping by flag("ghost_typing", true)
    var cleanLinks by flag("clean_links", true)
    var previews by flag("previews", false)
    var secureScreen by flag("secure_screen", false)
    var lock by flag("lock", false)
    var hideNotifications by flag("hide_notifications", false)
    var deviceName by text("device_name", "Android")
    var mask by flag("mask", true) // Telegram hears of an invented phone, see Mask
    var masks by text("masks", "")
    var callsDirect by flag("calls_direct", false)
    var phoneMode by number("phone_mode", 0) // the own number on this phone: 0 as it is, 1 hidden, 2 phoneText
    var phoneText by text("phone_text", "")
    var rootAccepted by flag("root_accepted", false) // the person knows about root, see Guard

    // Tor
    var tor by flag("tor", false)
    var torWay by number("tor_way", 0) // an ordinal of TorLink.Way
    var torBridges by text("tor_bridges", "")
    var callsPastTor by flag("calls_past_tor", false)

    // Own servers, see Tunnel
    var tunnel by flag("tunnel", false)
    var tunnelAuto by flag("tunnel_auto", true) // when one server fails the next is tried

    // Look
    var language by number("language", 0) // a place in Tongue.codes
    var palette by text("palette", "sprout")
    var seed by number("seed", 0)
    var mode by number("mode", 0) // 0 as the system, 1 light, 2 dark
    var black by flag("black", false)
    var imported by text("imported", "")
    var textSize by number("text_size", 16)
    var lineGap by number("line_gap", 0)
    var letterGap by number("letter_gap", 0)
    var corner by number("corner", 22)
    var hertz by number("hertz", 0) // 0 as the system
    var calm by flag("calm", false)
    var icon by number("icon", 0) // an ordinal of AppIcon
    var iconColor by flag("icon_color", false)
    var style by number("style", 0) // an ordinal of Style
    var moveScreens by number("move_screens", 0) // 0 slide, 1 depth, 2 dissolve, 3 none
    var moveBubbles by flag("move_bubbles", true) // new messages jump out of their corner
    var moveLists by flag("move_lists", true) // the list of chats comes in line by line
    var moveBack by flag("move_back", true) // the background of a chat turns with every message
    var moveBurst by flag("move_burst", true) // hearts and confetti
    var ready by text("ready", "") // ready answers, one in a line
    var chroma by number("chroma", 1) // the rainbow above the message field: 0 never, 1 now and then, 2 always

    // Accounts: the numbers of their folders, and the one on the screen
    var accounts by text("accounts", "0")
    var account by number("account", 0)
    var inside by flag("inside", false) // signed in the last time: the chats are shown at once, not the page for signing in
    var peeked by text("peeked", "")
    var lockedChats by text("locked_chats", "") // see Locks

    // Work
    var background by number("background", 1) // an ordinal of Background
    var autoPhotos by flag("auto_photos", true)
    var greeted by flag("greeted", false)
    var keepDays by number("keep_days", 0) // files not opened for so many days are removed, 0 never
    var saveButton by flag("save_button", true) // "To saved messages" in the menu of a message
    var saver by number("saver", 0) // 0 together with the phone, 1 always, 2 never

    /** The battery saver of the phone, App keeps it fresh. */
    var phoneSaves by mutableStateOf(false)
    val saving get() = saver == 1 || saver == 0 && phoneSaves
    val still get() = calm || saving
    val photosNow get() = autoPhotos && !saving
    val hertzNow get() = if (saving) 60 else hertz

    // They belong to this phone and its accounts, or would open or close the network on another one.
    private val own = setOf("accounts", "account", "peeked", "masks", "locked_chats", "tor", "tunnel", "root_accepted", "greeted", "icon", "imported", "inside")

    /** For the copy: names and values as they are, only without what belongs to this phone. */
    fun dump(): org.json.JSONObject = org.json.JSONObject(store.all.filterKeys { it !in own })

    fun load(from: org.json.JSONObject) {
        store.edit {
            for (key in from.keys()) if (key !in own) when (val value = from.get(key)) {
                is Boolean -> putBoolean(key, value)
                is Number -> putInt(key, value.toInt())
                is String -> putString(key, value)
            }
        }
        all.forEach { it.again() }
    }

    private fun flag(key: String, normal: Boolean) = Kept(normal, { store.getBoolean(key, normal) }) { putBoolean(key, it) }
    private fun number(key: String, normal: Int) = Kept(normal, { store.getInt(key, normal) }) { putInt(key, it) }
    private fun text(key: String, normal: String) = Kept(normal, { store.getString(key, normal) ?: normal }) { putString(key, it) }

    private class Kept<T>(normal: T, private val read: () -> T, private val write: SharedPreferences.Editor.(T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var value by mutableStateOf(normal)
        private var known = false

        init {
            all += this
        }

        fun again() {
            known = true
            value = read()
        }

        override fun getValue(thisRef: Any?, property: KProperty<*>): T {
            if (!known) {
                known = true
                value = read()
            }
            return value
        }

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            known = true
            this.value = value
            store.edit { write(value) }
        }
    }
}
