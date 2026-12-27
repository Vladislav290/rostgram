package io.github.rostgram.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rostgram.core.Td
import io.github.rostgram.core.say
import org.drinkless.tdlib.TdApi

/** Emoji of the most common kinds; the keyboard has all the others. */
private val emojis = ("😀 😃 😄 😁 😆 😅 😂 🤣 🥲 😊 😇 🙂 😉 😌 😍 🥰 😘 😋 😛 😜 🤪 🤨 🧐 🤓 😎 🥸 🤩 🥳 😏 😒 😞 😔 😟 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 🤗 🤔 🫣 🤭 🫡 🤫 🤥 😶 😐 😑 😬 🙄 😯 😲 🥱 😴 🤤 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😈 👿 🤡 💩 👻 💀 👽 🤖 🎃 " +
    "👍 👎 👌 🤌 🤏 ✌ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 👇 ☝ 👋 🤚 ✋ 🖖 👏 🙌 🫶 👐 🤝 🙏 ✍ 💪 👀 🧠 👅 👄 " +
    "❤ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣ 💕 💞 💓 💗 💖 💘 💝 🔥 ✨ ⭐ 🌟 💫 ⚡ 💥 💯 ✅ ❌ ❓ ❗ 🎉 🎊 🎁 🏆 🥇 " +
    "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🦆 🦉 🐺 🦄 🐝 🦋 🐢 🐍 🐙 🐬 🐳 🌱 🌿 🍀 🌹 🌸 🌻 🌲 🌍 🌙 ☀ ⛅ 🌧 ❄ 🌈 " +
    "🍎 🍌 🍉 🍓 🍒 🍑 🍍 🥑 🍔 🍟 🍕 🌭 🍣 🍜 🍩 🍪 🎂 🍫 🍿 ☕ 🍵 🍺 🍷 🥂 ⚽ 🏀 🎮 🎲 🎸 🎧 🚗 🚚 🏎 ✈ 🚀 🏠 💻 📱 📷 💡 💰 💸 📌 📎 🔒 🔑").split(' ')

/** Emoji, stickers and GIFs where the keyboard was. */
@Composable
fun Panel(chat: Long, onEmoji: (String) -> Unit, onSticker: (TdApi.Sticker) -> Unit, onGif: (TdApi.Animation) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(1) }
    Column(Modifier.fillMaxWidth().height(330.dp).background(MaterialTheme.colorScheme.surfaceContainerLow).navigationBarsPadding()) {
        AnimatedContent(tab, Modifier.weight(1f), label = "panel") { now ->
            when (now) {
                0 -> LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp)) {
                    items(emojis) { Box(Modifier.size(46.dp).press(RoundedCornerShape(14.dp)) { onEmoji(it) }, contentAlignment = Alignment.Center) { Text(it, fontSize = 27.sp) } }
                }
                1 -> Stickers(onSticker)
                else -> Gifs(onGif)
            }
        }
        Row(Modifier.fillMaxWidth().padding(6.dp), Arrangement.Center) {
            listOf(say("Эмодзи", "Emoji"), say("Стикеры", "Stickers"), "GIF").forEachIndexed { i, name ->
                Surface(Modifier.padding(horizontal = 3.dp).press(leaf(50, 24)) { tab = i }, leaf(50, 24), if (tab == i) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, if (tab == i) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) {
                    Text(name, Modifier.padding(horizontal = 18.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun Stickers(onSticker: (TdApi.Sticker) -> Unit) {
    var chosen by rememberSaveable { mutableLongStateOf(0L) }
    val sets by produceState<List<TdApi.StickerSetInfo>?>(null) { value = Td.call { TdApi.GetInstalledStickerSets(TdApi.StickerTypeRegular()) }?.sets?.toList().orEmpty() }
    val recent by produceState<List<TdApi.Sticker>>(emptyList()) {
        val loved = Td.call { TdApi.GetFavoriteStickers() }?.stickers?.toList().orEmpty()
        val last = Td.call { TdApi.GetRecentStickers(false) }?.stickers?.toList().orEmpty()
        value = (loved + last).distinctBy { it.id }
    }
    val shown by produceState<List<TdApi.Sticker>>(emptyList(), chosen) { value = if (chosen == 0L) emptyList() else Td.call { TdApi.GetStickerSet(chosen) }?.stickers?.toList().orEmpty() }
    val list = if (chosen == 0L) recent else shown
    Column(Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Box(Modifier.size(42.dp).press(leaf(50, 20)) { chosen = 0 }.background(if (chosen == 0L) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(Icons.Rounded.EmojiEmotions, say("Недавние", "Recent")) }
            }
            items(sets.orEmpty(), { it.id }) { set ->
                Box(Modifier.size(42.dp).press(leaf(50, 20)) { chosen = set.id }.background(if (chosen == set.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh).padding(6.dp), contentAlignment = Alignment.Center) {
                    set.covers.firstOrNull()?.let { Stick(it, Modifier.fillMaxSize(), moving = false) }
                }
            }
        }
        if (list.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (sets != null && chosen == 0L) Text(say("Здесь будут недавние стикеры", "Recent stickers will be here"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyVerticalGrid(GridCells.Adaptive(76.dp), Modifier.fillMaxSize(), remember(chosen) { androidx.compose.foundation.lazy.grid.LazyGridState() }, contentPadding = PaddingValues(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, { it.id }) { Stick(it, Modifier.fillMaxWidth().press(RoundedCornerShape(14.dp)) { onSticker(it) }, moving = false) }
        }
    }
}

@Composable
private fun Gifs(onGif: (TdApi.Animation) -> Unit) {
    val saved by produceState<List<TdApi.Animation>?>(null) { value = Td.call { TdApi.GetSavedAnimations() }?.animations?.toList().orEmpty() }
    if (saved?.isEmpty() == true) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(say("Сохранённых GIF пока нет", "No saved GIFs yet"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    else LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(120.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalItemSpacing = 6.dp) {
        items(saved.orEmpty(), { it.animation.id }) { gif ->
            Picture(gif.thumbnail?.file, gif.minithumbnail, Modifier.fillMaxWidth().aspectRatio(ratio(gif.width, gif.height)).clip(RoundedCornerShape(16.dp)).press { onGif(gif) })
        }
    }
}
