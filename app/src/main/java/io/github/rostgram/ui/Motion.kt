package io.github.rostgram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import io.github.rostgram.core.Prefs
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The accent of the theme as light that falls on a surface, instead of one flat colour. The text on it stays readable. */
@Composable
fun accentBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    return remember(colors.primary, colors.tertiary, colors.onPrimary) {
        val glow = Palette.mix(colors.primary, if (pale(colors.onPrimary)) Color.Black else Color.White, 0.16f)
        Brush.linearGradient(listOf(glow, colors.primary, Palette.mix(colors.primary, colors.tertiary, 0.62f)))
    }
}

/** Light text needs a darker surface, dark text a lighter one. */
private fun pale(text: Color) = text.red * 0.3f + text.green * 0.59f + text.blue * 0.11f > 0.5f

/** A new message jumps out of the corner of the one who has sent it. */
fun Modifier.born(fresh: Boolean, mine: Boolean): Modifier = composed {
    if (!fresh || Prefs.still || !Prefs.moveBubbles) return@composed Modifier
    val part = remember { Animatable(0f) }
    LaunchedEffect(Unit) { part.animateTo(1f, spring(0.62f, 380f)) }
    graphicsLayer {
        val now = part.value
        scaleX = 0.55f + 0.45f * now
        scaleY = 0.55f + 0.45f * now
        alpha = (now * 1.6f).coerceIn(0f, 1f)
        translationY = (1 - now) * 34.dp.toPx()
        transformOrigin = TransformOrigin(if (mine) 1f else 0f, 1f)
    }
}

/** Lines of a list come in one after another, but only the first time and only those that are seen at once. */
fun Modifier.cascade(place: Int, seen: Boolean): Modifier = composed {
    if (seen || place > 11 || Prefs.still || !Prefs.moveLists) return@composed Modifier
    val part = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(place * 28L)
        part.animateTo(1f, spring(0.78f, 300f))
    }
    graphicsLayer {
        alpha = part.value.coerceIn(0f, 1f)
        translationY = (1 - part.value) * 46.dp.toPx()
        scaleX = 0.95f + 0.05f * part.value
        scaleY = scaleX
    }
}

/** The background of a chat: its two colours turn a little with each message and then stand still, so it costs nothing. */
fun Modifier.turning(top: Color, bottom: Color, beat: Any?): Modifier = composed {
    val angle = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(beat) {
        if (first) first = false else if (!Prefs.still && Prefs.moveBack) angle.animateTo(angle.targetValue + 50f, tween(900, easing = FastOutSlowInEasing))
    }
    drawBehind {
        val turn = (angle.value - 90) * PI.toFloat() / 180
        val reach = Offset(cos(turn) * size.width / 2, sin(turn) * size.height / 2)
        drawRect(Brush.linearGradient(listOf(top, bottom), center + reach, center - reach))
    }
}

/** Hearts and confetti over the chat. Nothing is drawn while there is none. */
object Burst {
    internal val asked = MutableSharedFlow<String>(extraBufferCapacity = 3, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val festive = Regex("🎉|🎊|🥳|с дн[её]м рождения|с новым годом|поздравля|happy birthday|happy new year|congrat|з днем народження|з новим роком|з днём нараджэння|з новым годам|frohes neues|alles gute zum", RegexOption.IGNORE_CASE)

    fun fire(emoji: String) {
        if (!Prefs.still && Prefs.moveBurst) asked.tryEmit(emoji)
    }

    fun fits(text: String) = text.length < 400 && festive.containsMatchIn(text)
}

private class Piece(val x: Float, val speed: Float, val side: Float, val spin: Float, val size: Float, val color: Color)

@Composable
fun BurstLayer(modifier: Modifier = Modifier) {
    var what by remember { mutableStateOf<String?>(null) }
    var pieces by remember { mutableStateOf<List<Piece>>(emptyList()) }
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        Burst.asked.collect { emoji ->
            pieces = List(if (emoji.isEmpty()) 90 else 16) {
                Piece(Random.nextFloat(), 0.75f + Random.nextFloat() * 0.6f, Random.nextFloat() * 2 - 1, Random.nextFloat() * 720 - 360, 0.6f + Random.nextFloat() * 0.8f, rainbow.random())
            }
            what = emoji
            time.snapTo(0f)
            time.animateTo(1f, tween(if (emoji.isEmpty()) 2600 else 1700, easing = LinearEasing))
            what = null
        }
    }
    val emoji = what ?: return
    val text = rememberTextMeasurer()
    val picture = remember(emoji) { if (emoji.isEmpty()) null else text.measure(emoji, TextStyle(fontSize = 30.sp)) }
    Canvas(modifier.fillMaxSize()) {
        val now = time.value
        for (one in pieces) {
            val run = now * one.speed
            if (picture == null) {
                // Two fountains from the lower corners, then everything falls.
                val left = one.side < 0
                val x = (if (left) 0f else size.width) + (if (left) 1 else -1) * one.x * size.width * 1.1f * (1 - (1 - run) * (1 - run)).coerceIn(0f, 1f)
                val y = size.height * (1.02f - 2.9f * run * (0.55f + one.x * 0.5f) + 2.7f * run * run)
                withTransform({ translate(x, y); rotate(one.spin * now * 2, Offset.Zero) }) {
                    drawRect(one.color, Offset(-4.dp.toPx(), -2.5.dp.toPx()), Size(8.dp.toPx() * one.size, 5.dp.toPx()), alpha = ((1 - now) * 3).coerceIn(0f, 1f))
                }
            } else {
                val x = size.width * (0.12f + one.x * 0.76f) + sin(run * 7 + one.x * 9) * 22.dp.toPx()
                val y = size.height * (1.02f - run * 0.95f)
                withTransform({ translate(x, y); scale(one.size, one.size, Offset.Zero); rotate(one.side * 24, Offset.Zero) }) { drawText(picture, alpha = ((1 - now) * 2.2f).coerceIn(0f, 1f)) }
            }
        }
    }
}
