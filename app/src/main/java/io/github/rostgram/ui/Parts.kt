package io.github.rostgram.ui

import androidx.compose.foundation.combinedClickable
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.rostgram.core.ByteKey
import io.github.rostgram.core.FileState
import io.github.rostgram.core.Files
import io.github.rostgram.core.Store
import io.github.rostgram.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi

/** Everything that can be pressed gives way a little under the finger. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.press(shape: Shape? = null, enabled: Boolean = true, onLong: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.965f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
        .let { if (shape != null) it.clip(shape) else it }
        .combinedClickable(touch, androidx.compose.material3.ripple(), enabled, role = Role.Button, onLongClick = onLong, onClick = onClick)
}

/** Follows a file and, if asked, brings it. */
@Composable
fun fileState(file: TdApi.File?, load: Boolean = true, priority: Int = 8): FileState? {
    if (file == null) return null
    val state by remember(file.id) { Files.state(file) }.collectAsStateWithLifecycle()
    LaunchedEffect(file.id, load) { if (load) Files.load(file.id, priority) }
    return state
}

@Composable
fun mini(data: ByteKey?): androidx.compose.ui.graphics.ImageBitmap? {
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, data) {
        value = data?.let { withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(it.data, 0, it.data.size)?.asImageBitmap() } }
    }
    return picture
}

fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotBlank() }
    fun first(word: String): String {
        val code = word.codePointAt(0)
        return if (Character.isLetterOrDigit(code)) String(Character.toChars(code)) else ""
    }
    return (words.firstOrNull()?.let(::first).orEmpty() + words.drop(1).lastOrNull()?.let(::first).orEmpty()).uppercase().ifEmpty { name.take(2).takeIf { it.isNotBlank() } ?: "?" }
}

@Composable
fun Avatar(name: String, photo: Int, mini: ByteKey?, color: Int, size: Dp, modifier: Modifier = Modifier, saved: Boolean = false, shape: Shape = leaf()) {
    val dark = LocalDark.current
    Box(modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        val hue = floatArrayOf(25f, 55f, 300f, 145f, 205f, 250f, 350f)[Math.floorMod(color, 7)]
        val brush = remember(color, dark, saved) {
            Brush.linearGradient(listOf(Palette.tone(Palette.Tint(hue, 0.12f), if (dark) 44f else 62f), Palette.tone(Palette.Tint((hue + 35) % 360, 0.13f), if (dark) 32f else 50f)))
        }
        if (saved) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Bookmark, null, Modifier.size(size * 0.46f), MaterialTheme.colorScheme.onPrimaryContainer)
            }
            return@Box
        }
        Box(Modifier.fillMaxSize().background(brush), contentAlignment = Alignment.Center) {
            if (photo == 0) Text(initials(name), color = Color.White, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (photo != 0) {
            mini(mini)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            val state by remember(photo) { Files.state(photo) }.collectAsStateWithLifecycle()
            LaunchedEffect(photo) { Files.load(photo, 16) }
            state.path?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}

@Composable
fun ChatAvatar(chat: TdApi.Chat, size: Dp, modifier: Modifier = Modifier) {
    val mini = remember(chat.photo?.small?.id) { chat.photo?.minithumbnail?.data?.let(::ByteKey) }
    Avatar(Store.title(chat), chat.photo?.small?.id ?: 0, mini, chat.accentColorId, size, modifier, saved = Store.person(chat)?.id == Store.me && Store.me != 0L)
}

@Composable
fun UserAvatar(user: TdApi.User?, size: Dp, modifier: Modifier = Modifier) {
    val mini = remember(user?.profilePhoto?.id) { user?.profilePhoto?.minithumbnail?.data?.let(::ByteKey) }
    Avatar(Store.name(user), user?.profilePhoto?.small?.id ?: 0, mini, user?.accentColorId ?: 0, size, modifier)
}

/** A number that rolls when it changes. */
@Composable
fun Count(value: Int, quiet: Boolean, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(value) {
        scale.snapTo(1.25f)
        scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
    }
    Surface(
        modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        shape = leaf(50, 18),
        color = if (quiet) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
        contentColor = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary,
    ) {
        Box((if (quiet) Modifier else Modifier.background(accentBrush())).widthIn(min = 22.dp).height(22.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(value, label = "count", transitionSpec = {
                val up = targetState > initialState
                (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith (slideOutVertically { if (up) -it else it } + fadeOut()) using SizeTransform(clip = false)
            }) { Text(if (it > 9999) "${it / 1000}K" else "$it", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

/** The bar of the inner screens. */
@Composable
fun TopLine(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, say("Назад", "Back")) } else Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Rows of settings stand in groups: the outer corners are round, the inner ones are small. */
@Composable
fun Group(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
        if (title != null) Text(title, Modifier.padding(start = 14.dp, top = 6.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.clip(RoundedCornerShape(Style.now.group.dp)), verticalArrangement = Arrangement.spacedBy(3.dp), content = content)
    }
}

@Composable
fun Line(
    title: String,
    text: String? = null,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.secondaryContainer,
    onTint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick: (() -> Unit)? = null,
    arrow: Boolean = false,
    end: @Composable (() -> Unit)? = null,
) {
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.size(40.dp).clip(leaf(50, 20)).background(tint), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), onTint) }
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (!text.isNullOrEmpty()) Text(text, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (end != null) {
                Spacer(Modifier.width(12.dp))
                end()
            } else if (arrow) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Toggle(title: String, text: String? = null, icon: ImageVector? = null, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) =
    Line(title, text, icon, onClick = if (enabled) ({ change(!on) }) else null) { Switch(on, null, enabled = enabled) }

/** Shown when there is nothing to show. */
@Composable
fun Empty(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(leaf(50, 14)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(42.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, Modifier.padding(top = 22.dp), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

val NoInsets = WindowInsets(0, 0, 0, 0)
val Round = CircleShape
