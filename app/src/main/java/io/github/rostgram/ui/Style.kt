package io.github.rostgram.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.say

/** How the app is laid out. The colours come from the theme and fit every layout. */
enum class Style(
    /** Size of the photos in the list of chats, dp. */
    val avatar: Int,
    /** Space above and below a chat, dp. */
    val gap: Int,
    /** Corners of a chat and of a group of settings, dp. */
    val corner: Int,
    val group: Int,
    /** Every chat lies on a card of its own. */
    val card: Boolean,
    /** Lines of the last message. */
    val lines: Int,
    /** A bar at the bottom instead of the round button. */
    val bar: Boolean,
) {
    Sprout(56, 10, 22, 26, false, 1, false),
    Compact(42, 6, 8, 12, false, 1, false),
    Cards(58, 14, 26, 32, true, 2, true);

    fun title() = when (this) {
        Sprout -> say("Росток", "Sprout")
        Compact -> say("Плотный", "Compact")
        Cards -> say("Карточки", "Cards")
    }

    companion object {
        val now get() = entries.getOrElse(Prefs.style) { Sprout }
    }
}

@Composable
fun BottomBar() = NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
    @Composable
    fun one(icon: ImageVector, name: String, chosen: Boolean = false, go: () -> Unit) = NavigationBarItem(chosen, go, { Icon(icon, null) }, label = { Text(name) })
    one(Icons.Rounded.Forum, say("Чаты", "Chats"), true) { }
    one(Icons.Rounded.Archive, say("Архив", "Archive")) { Way.go(Place.Archive) }
    one(Icons.Rounded.Edit, say("Написать", "Write")) { Way.go(Place.New) }
    one(Icons.Rounded.Settings, say("Настройки", "Settings")) { Way.go(Place.Settings) }
}
