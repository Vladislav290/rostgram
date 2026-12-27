package io.github.rostgram.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.Locale
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Two languages for now; everything the person reads goes through here. */
fun say(ru: String, en: String): String =
    if (Locale.getDefault().language in setOf("ru", "uk", "be", "kk")) ru else en

/** "1 чат, 2 чата, 5 чатов". */
fun many(count: Int, one: String, few: String, lots: String, en: String, enMany: String): String {
    val tens = count % 100
    return "$count " + when {
        Locale.getDefault().language !in setOf("ru", "uk", "be", "kk") -> if (count == 1) en else enMany
        tens in 11..14 -> lots
        count % 10 == 1 -> one
        count % 10 in 2..4 -> few
        else -> lots
    }
}

/** Settings. The screens follow every change by themselves. */
object Prefs {
    private lateinit var store: SharedPreferences

    fun open(context: Context) {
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
    var callsDirect by flag("calls_direct", false)

    // Tor
    var tor by flag("tor", false)
    var callsPastTor by flag("calls_past_tor", false)

    // Look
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

    // Work
    var keepOnline by flag("keep_online", true)
    var autoPhotos by flag("auto_photos", true)
    var greeted by flag("greeted", false)

    private fun flag(key: String, normal: Boolean) = Kept(normal, { store.getBoolean(key, normal) }) { putBoolean(key, it) }
    private fun number(key: String, normal: Int) = Kept(normal, { store.getInt(key, normal) }) { putInt(key, it) }
    private fun text(key: String, normal: String) = Kept(normal, { store.getString(key, normal) ?: normal }) { putString(key, it) }

    private class Kept<T>(normal: T, private val read: () -> T, private val write: SharedPreferences.Editor.(T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var value by mutableStateOf(normal)
        private var known = false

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
