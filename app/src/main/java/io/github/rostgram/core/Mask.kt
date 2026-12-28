package io.github.rostgram.core

import java.security.SecureRandom

/**
 * What Telegram is told about the phone. Nothing of it is true: every account gets an invented phone and keeps it, so
 * that the list of devices stays calm. The name of the app itself is the real one.
 */
object Mask {
    data class Told(val model: String, val system: String, val language: String)

    private val models = listOf(
        "Samsung SM-A546B", "Samsung SM-S911B", "Samsung SM-A346E", "Samsung SM-M556B", "Google Pixel 7a", "Google Pixel 8", "Google Pixel 6",
        "Xiaomi 2201117TG", "Xiaomi 23049PCD8G", "Redmi 23021RAAEG", "motorola edge 40", "motorola moto g84 5G", "Nokia G42 5G", "OnePlus CPH2493",
        "realme RMX3771", "OPPO CPH2531", "Sony XQ-DC54", "Nothing A063", "HONOR REA-NX9", "vivo V2250",
    )
    private val systems = listOf("Android 13", "Android 14", "Android 15")

    fun of(slot: Int): Told {
        if (!Prefs.mask) return Told(Prefs.deviceName.ifBlank { "Android" }, "Android", java.util.Locale.getDefault().language.ifEmpty { "en" })
        val (model, system) = numbers(slot)
        return Told(models[Math.floorMod(model, models.size)], systems[Math.floorMod(system, systems.size)], "en")
    }

    /** Another phone for this account, told at the next start. */
    fun renew(slot: Int) {
        val old = of(slot)
        do write(slot) while (of(slot) == old)
    }

    private fun numbers(slot: Int): Pair<Int, Int> {
        val line = Prefs.masks.split(';').firstOrNull { it.startsWith("$slot=") } ?: write(slot)
        val (model, system) = line.substringAfter('=').split(',').map { it.toIntOrNull() ?: 0 }.let { it.getOrElse(0) { 0 } to it.getOrElse(1) { 0 } }
        return model to system
    }

    private fun write(slot: Int): String {
        val random = SecureRandom()
        val line = "$slot=${random.nextInt(models.size)},${random.nextInt(systems.size)}"
        Prefs.masks = (Prefs.masks.split(';').filter { it.isNotEmpty() && !it.startsWith("$slot=") } + line).joinToString(";")
        return line
    }

    fun forget(slot: Int) {
        Prefs.masks = Prefs.masks.split(';').filter { it.isNotEmpty() && !it.startsWith("$slot=") }.joinToString(";")
    }
}
