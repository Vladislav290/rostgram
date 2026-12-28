package io.github.rostgram.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Chats that open only with a finger, a face or the code of the phone. Their texts are shown nowhere else. */
object Locks {
    /** Those that were opened since the app came to the screen. */
    private var opened by mutableStateOf(emptySet<Long>())

    private fun key(chat: Long) = "${Td.active.slot}/$chat"

    fun has(chat: Long): Boolean = Prefs.lockedChats.split(';').contains(key(chat))
    fun closed(chat: Long): Boolean = chat !in opened && has(chat)

    fun open(chat: Long) {
        opened = opened + chat
    }

    fun set(chat: Long, on: Boolean) {
        Prefs.lockedChats = (Prefs.lockedChats.split(';').filter { it.isNotEmpty() && it != key(chat) } + if (on) listOf(key(chat)) else emptyList()).joinToString(";")
        opened = opened + chat
        Store.touch()
    }

    /** The app has left the screen, or another account is on it. */
    fun shut() {
        opened = emptySet()
    }
}
