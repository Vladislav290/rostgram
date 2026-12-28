package io.github.rostgram.ui

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player as Media
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieConstants
import io.github.rostgram.core.ByteKey
import io.github.rostgram.core.FileState
import io.github.rostgram.core.Files
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.Words
import io.github.rostgram.core.say
import io.github.rostgram.phone.Player
import io.github.rostgram.phone.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.zip.GZIPInputStream

/** A picture that is first a blurred stamp and then itself. */
@Composable
fun Picture(file: TdApi.File?, stamp: TdApi.Minithumbnail?, modifier: Modifier, load: Boolean = true, fit: ContentScale = ContentScale.Crop): FileState? {
    val state = fileState(file, load, 12)
    val key = remember(file?.id) { stamp?.data?.let(::ByteKey) }
    Box(modifier) {
        if (state?.path == null || fit == ContentScale.Crop) mini(key)?.let { Image(it, null, Modifier.fillMaxSize().blur(6.dp), contentScale = fit) }
        state?.path?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = fit) }
    }
    return state
}

/** The best size of a photo for a chat, and the biggest one for the whole screen. */
fun TdApi.Photo.size(side: Int): TdApi.PhotoSize? = sizes.filter { maxOf(it.width, it.height) >= side }.minByOrNull { it.width * it.height } ?: sizes.maxByOrNull { it.width * it.height }

/** The round button on something that is still on its way. */
@Composable
fun Progress(state: FileState?, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, size: Int = 52, back: Color = Color.Black.copy(alpha = 0.45f), tint: Color = Color.White, onClick: () -> Unit) {
    val part by animateFloatAsState(state?.part ?: 0f, label = "file")
    Box(modifier.size(size.dp).clip(Round).background(back).press(Round, onClick = onClick), contentAlignment = Alignment.Center) {
        if (state?.moving == true) {
            CircularWavyProgressIndicator({ part.coerceAtLeast(0.03f) }, Modifier.size((size - 8).dp), color = tint, trackColor = tint.copy(alpha = 0.2f))
            Icon(Icons.Rounded.Close, say("Остановить", "Stop"), Modifier.size((size * 0.42f).dp), tint)
        } else Icon(if (state?.path == null) Icons.Rounded.Download else icon, null, Modifier.size((size * 0.52f).dp), tint)
    }
}

fun toggleLoad(state: FileState?) {
    if (state == null) return
    if (state.moving) Files.stop(state.id) else Files.load(state.id, 24)
}

/** Stickers: still ones, vector animations, and the first frame of the ones that are videos. */
@Composable
fun Stick(sticker: TdApi.Sticker, modifier: Modifier = Modifier, moving: Boolean = true) {
    val state = fileState(sticker.sticker, priority = 10)
    val thumb = fileState(sticker.thumbnail?.file, load = sticker.format !is TdApi.StickerFormatWebp && state?.path == null || sticker.format is TdApi.StickerFormatWebm)
    val shape = modifier.aspectRatio((sticker.width.toFloat() / maxOf(sticker.height, 1)).coerceIn(0.4f, 2.5f).takeIf { sticker.width > 0 } ?: 1f)
    Box(shape, contentAlignment = Alignment.Center) {
        val path = state?.path
        when {
            path != null && sticker.format is TdApi.StickerFormatTgs -> {
                val animation by produceState<com.airbnb.lottie.LottieComposition?>(null, path) {
                    value = withContext(Dispatchers.Default) {
                        runCatching { LottieCompositionFactory.fromJsonInputStreamSync(GZIPInputStream(File(path).inputStream()), path).value }.getOrNull()
                    }
                }
                if (animation == null) thumb?.path?.let { AsyncImage(it, null, Modifier.fillMaxSize()) }
                if (moving && !Prefs.still) LottieAnimation(animation, Modifier.fillMaxSize(), iterations = LottieConstants.IterateForever)
                else LottieAnimation(animation, { 0f }, Modifier.fillMaxSize())
            }
            path != null && sticker.format is TdApi.StickerFormatWebp -> AsyncImage(path, sticker.emoji, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            thumb?.path != null -> AsyncImage(thumb.path, sticker.emoji, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else -> Text(sticker.emoji, style = MaterialTheme.typography.displaySmall, modifier = Modifier.graphicsLayer { alpha = 0.35f })
        }
    }
}

/** A video from a file. A silent one goes round and round, like a GIF. */
@OptIn(UnstableApi::class)
@Composable
fun Film(path: String, modifier: Modifier, silent: Boolean, playing: Boolean = true, onPlayer: (ExoPlayer) -> Unit = {}, onEnd: () -> Unit = {}) {
    val context = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(path))))
            repeatMode = if (silent) Media.REPEAT_MODE_ONE else Media.REPEAT_MODE_OFF
            volume = if (silent) 0f else 1f
            if (!silent) setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            prepare()
        }
    }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    DisposableEffect(player) {
        val listener = object : Media.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Media.STATE_ENDED) onEnd()
            }
        }
        player.addListener(listener)
        onPlayer(player)
        onDispose { player.release() }
    }
    AndroidView({ TextureView(it).also(player::setVideoTextureView) }, modifier)
}

@Composable
fun Voice(message: TdApi.Message, file: TdApi.File, seconds: Int, wave: ByteArray, color: Color, accent: Color, onAccent: Color, heard: Boolean) {
    val context = LocalContext.current
    val state = fileState(file)
    val now by Player.now.collectAsStateWithLifecycle()
    val own = now?.takeIf { it.id == message.id }
    val levels = remember(wave) { Wave.fit(Wave.unpack(wave).ifEmpty { List(40) { 6 } }, 42) }
    Row(Modifier.widthIn(min = 230.dp), verticalAlignment = Alignment.CenterVertically) {
        Progress(state, if (own?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, size = 48, back = accent, tint = onAccent) {
            val path = state?.path
            if (path == null) toggleLoad(state) else {
                Player.toggle(context, message.id, path)
                if (!message.isOutgoing && !heard && !Prefs.ghost) Td.scope.launch { Td.call { TdApi.OpenMessageContent(message.chatId, message.id) } }
            }
        }
        Column(Modifier.padding(start = 12.dp).weight(1f, false)) {
            Canvas(Modifier.height(30.dp).widthIn(min = 160.dp).fillMaxWidth().pointerInput(own != null) { if (own != null) detectTapGestures { Player.seek(it.x / size.width) } }) {
                val step = size.width / levels.size
                levels.forEachIndexed { i, level ->
                    val high = (4 + level / 31f * 26).dp.toPx()
                    val played = own != null && i / levels.size.toFloat() <= own.part
                    drawRoundRect(accent.copy(alpha = if (played || own == null && !heard) 1f else 0.38f), Offset(i * step + step * 0.18f, (size.height - high) / 2), Size(step * 0.64f, high), CornerRadius(step))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Words.clock(if (own != null) own.seconds else seconds), style = MaterialTheme.typography.labelMedium, color = color)
                if (own != null) Text("${own.speed}×".replace(".0", ""), Modifier.padding(start = 10.dp).press(RoundedCornerShape(8.dp)) { Player.speed() }.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelLarge, color = accent)
            }
        }
    }
}

/** A round video. */
@Composable
fun Circle(message: TdApi.Message, note: TdApi.VideoNote) {
    val state = fileState(note.video, priority = 10)
    var playing by remember { mutableStateOf(false) }
    val size by androidx.compose.animation.core.animateDpAsState(if (playing) 270.dp else 210.dp, androidx.compose.animation.core.spring(0.7f, 300f), label = "circle")
    Box(Modifier.size(size).clip(Round).press(Round) {
        if (state?.path == null) toggleLoad(state) else {
            playing = !playing
            if (!message.isOutgoing && !Prefs.ghost) Td.scope.launch { Td.call { TdApi.OpenMessageContent(message.chatId, message.id) } }
        }
    }, contentAlignment = Alignment.Center) {
        Picture(note.thumbnail?.file, note.minithumbnail, Modifier.fillMaxSize())
        val path = state?.path
        if (path != null && playing) Film(path, Modifier.fillMaxSize(), silent = false, onEnd = { playing = false })
        else Progress(state, Icons.Rounded.PlayArrow) { if (path == null) toggleLoad(state) else playing = true }
    }
}

@Composable
fun FileLine(name: String, size: Long, file: TdApi.File, color: Color, soft: Color, accent: Color, onAccent: Color, open: (String) -> Unit) {
    val state = fileState(file, load = false)
    Row(Modifier.widthIn(min = 200.dp), verticalAlignment = Alignment.CenterVertically) {
        Progress(state, Icons.AutoMirrored.Rounded.InsertDriveFile, size = 48, back = accent, tint = onAccent) { state?.path?.let(open) ?: toggleLoad(state) }
        Column(Modifier.padding(start = 12.dp)) {
            Text(name.ifEmpty { say("Файл", "File") }, color = color, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val total = Words.size(maxOf(size, state?.size ?: 0))
            Text(if (state?.moving == true) say("${(state.part * 100).toInt()}% из $total", "${(state.part * 100).toInt()}% of $total") else total, color = soft, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun CallLine(message: TdApi.Message, content: TdApi.MessageCall, color: Color, accent: Color, onAccent: Color, again: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(end = 18.dp)) { Text(Words.call(content, message.isOutgoing), color = color, style = MaterialTheme.typography.titleSmall) }
        Box(Modifier.size(42.dp).press(leaf(50, 20), onClick = again).background(accent), contentAlignment = Alignment.Center) {
            Icon(if (content.isVideo) Icons.Rounded.VideoCall else Icons.Rounded.Call, say("Перезвонить", "Call back"), Modifier.size(20.dp), onAccent)
        }
    }
}

/** A photo or a video on the whole screen. Two fingers make it bigger, a pull down closes it. */
@Composable
fun Viewer(chat: Long, id: Long) {
    val message by produceState<TdApi.Message?>(null, id) { value = Td.call { TdApi.GetMessage(chat, id) } }
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    val pull = remember { Animatable(0f) }
    var bars by remember { mutableStateOf(true) }
    val content = message?.content
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - (Math.abs(pull.value) / 1200f).coerceIn(0f, 0.7f)))) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, scale, _ ->
                        zoom = (zoom * scale).coerceIn(1f, 6f)
                        if (zoom > 1.02f) shift += pan else {
                            shift = Offset.Zero
                            scope.launch {
                                pull.snapTo(pull.value + pan.y)
                                if (Math.abs(pull.value) > 420) Way.back()
                            }
                        }
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.1f) 1f else 2.6f; shift = Offset.Zero }) { bars = !bars } }
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y + pull.value },
            contentAlignment = Alignment.Center,
        ) {
            when (content) {
                is TdApi.MessagePhoto -> {
                    val state = Picture(content.photo.size(4000)?.photo, content.photo.minithumbnail, Modifier.fillMaxSize(), fit = ContentScale.Fit)
                    if (state?.path == null) Progress(state, Icons.Rounded.Download) { toggleLoad(state) }
                }
                is TdApi.MessageVideo -> Movie(content.video, bars)
                is TdApi.MessageAnimation -> fileState(content.animation.animation)?.path?.let { Film(it, Modifier.aspectRatio(ratio(content.animation.width, content.animation.height)), silent = true) }
                else -> Unit
            }
        }
        androidx.compose.animation.AnimatedVisibility(bars, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).statusBarsPadding().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(Way::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, say("Назад", "Back"), tint = Color.White) }
                    message?.let { Text("${Words.date(it.date)}, ${Words.hour(it.date)}", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium) }
                    val file = when (content) {
                        is TdApi.MessagePhoto -> content.photo.size(4000)?.photo
                        is TdApi.MessageVideo -> content.video.video
                        else -> null
                    }
                    if (message?.canBeSaved == true && file != null) {
                        val state = fileState(file)
                        val context = LocalContext.current
                        IconButton({ state?.path?.let { path -> Td.act { Shelf.gallery(context, path, content is TdApi.MessageVideo) } } }, enabled = state?.path != null) { Icon(Icons.Rounded.Download, say("Сохранить", "Save"), tint = Color.White) }
                    }
                }
            }
        }
    }
    LaunchedEffect(pull.value) {
        delay(120)
        if (Math.abs(pull.value) in 1f..420f) pull.animateTo(0f)
    }
}

fun ratio(width: Int, height: Int) = if (width > 0 && height > 0) (width.toFloat() / height).coerceIn(0.4f, 3f) else 1f

@Composable
private fun Movie(video: TdApi.Video, bars: Boolean) {
    val state = fileState(video.video, priority = 28)
    var playing by remember { mutableStateOf(true) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var part by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val path = state?.path
        if (path == null) {
            Picture(video.thumbnail?.file, video.minithumbnail, Modifier.fillMaxWidth().aspectRatio(ratio(video.width, video.height)), fit = ContentScale.Fit)
            Progress(state, Icons.Rounded.PlayArrow, size = 68) { toggleLoad(state) }
            return@Box
        }
        Film(path, Modifier.aspectRatio(ratio(video.width, video.height)), silent = false, playing = playing, onPlayer = { player = it }, onEnd = { playing = false; player?.seekTo(0) })
        LaunchedEffect(player) {
            while (isActive) {
                player?.let { if (it.duration > 0) part = it.currentPosition.toFloat() / it.duration }
                delay(50)
            }
        }
        if (bars) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Progress(state, if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow) { playing = !playing }
            Slider(part, { part = it; player?.let { one -> one.seekTo((one.duration * it).toLong()) } }, Modifier.weight(1f))
            Text(Words.clock((video.duration * part).toInt()), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}
