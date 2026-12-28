package io.github.rostgram.core

import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Looks for root rights on the phone, also for those that last only until a restart. Whoever has them can read the
 * chats of any app out of its memory, so the person should know. A root that hides itself well is not found.
 */
object Guard {
    /** Typed in to switch the warning off, so that nobody does it by accident. It is no secret, README names it. */
    const val CODE = "7384"

    /** What was found, empty if nothing. */
    val signs = MutableStateFlow<List<String>>(emptyList())

    val unsafe: Boolean get() = signs.value.isNotEmpty() && !Prefs.rootAccepted

    private val programs = listOf("su", "magisk", "magiskpolicy", "ksud", "apd", "resetprop", "daemonsu", "busybox")
    private val folders = listOf("/system/bin", "/system/xbin", "/system/sbin", "/sbin", "/vendor/bin", "/product/bin", "/su/bin", "/data/local", "/data/local/bin", "/data/local/xbin", "/data/local/tmp", "/debug_ramdisk", "/dev")

    /** Again each time the app comes to the screen: a temporary root can appear at any moment. */
    fun look() = Td.scope.launch(Dispatchers.IO) {
        signs.value = signs(::there, runCatching { File("/proc/self/mounts").readText() }.getOrDefault(""), ::property, runCatching { File("/sys/fs/selinux/enforce").readText().trim() }.getOrDefault(""))
    }

    private fun there(path: String): Boolean = try {
        Os.access(path, OsConstants.F_OK)
    } catch (_: Exception) {
        false
    }

    private fun property(name: String): String = runCatching {
        ProcessBuilder("/system/bin/getprop", name).redirectErrorStream(true).start().run { inputStream.bufferedReader().readText().trim().also { waitFor() } }
    }.getOrDefault("")

    /** Without the phone, so that the tests can check it. Nothing is started as root and no list of apps is read. */
    internal fun signs(there: (String) -> Boolean, mounts: String, property: (String) -> String, enforce: String): List<String> = buildList {
        folders.flatMap { folder -> programs.map { "$folder/$it" } }.firstOrNull { path -> there(path) && !path.endsWith("/busybox") }?.let { add(it) }
        val lines = mounts.lineSequence().map { it.lowercase() }
        lines.firstOrNull { line ->
            val part = line.split(' ')
            val source = part.getOrElse(0) { "" }
            val place = part.getOrElse(1) { "" }
            source in setOf("ksu", "magisk", "apatch", "kernelsu") || "/data/adb" in line || "magisk" in place ||
                source == "overlay" && listOf("/system", "/vendor", "/product").any { place == it || place.startsWith("$it/bin") } && "workdir=/data" in line
        }?.let { add(it.split(' ').take(2).joinToString(" ")) }
        if (enforce == "0") add("SELinux: permissive")
        if (property("ro.debuggable") == "1" && property("ro.secure") == "0") add("ro.secure=0")
        if (property("ro.build.tags").contains("test-keys")) add("test-keys")
        if (property("service.adb.root") == "1") add("adb root")
    }
}

/** The own number, as the person wants to see it. Nothing changes in Telegram. */
object Phone {
    fun shown(user: org.drinkless.tdlib.TdApi.User?): String {
        val real = user?.phoneNumber.orEmpty()
        if (real.isEmpty() || user?.id != Store.me) return if (real.isEmpty()) "" else "+$real"
        return when (Prefs.phoneMode) {
            1 -> "+" + "•".repeat(real.length.coerceIn(4, 12))
            2 -> Prefs.phoneText.trim().ifEmpty { "+" + "•".repeat(8) }
            else -> "+$real"
        }
    }
}
