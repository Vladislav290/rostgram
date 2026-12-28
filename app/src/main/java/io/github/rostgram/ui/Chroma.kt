package io.github.rostgram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.rostgram.core.Prefs
import kotlinx.coroutines.delay

private val rainbow = listOf(Color(0xFFFF3B5C), Color(0xFFFF9F1C), Color(0xFFF7E733), Color(0xFF2EE66B), Color(0xFF1FD6FF), Color(0xFF5B6CFF), Color(0xFFD63BFF), Color(0xFFFF3B5C))

/**
 * A running rainbow above the message field, like the light of a gaming keyboard: always, or for a few seconds when a
 * message comes or goes. [beat] is what lights it up. While it is dark nothing is drawn and nothing is counted.
 */
@Composable
fun Chroma(beat: Any?, modifier: Modifier = Modifier) {
    val mode = Prefs.chroma
    if (mode == 0 || Prefs.still) return
    val light = remember { Animatable(0f) }
    LaunchedEffect(beat, mode) {
        light.animateTo(1f, tween(450))
        if (mode == 1) {
            delay(3000)
            light.animateTo(0f, tween(1300))
        }
    }
    val lit by remember { derivedStateOf { light.value > 0f } }
    if (lit) Glow(modifier) { light.value }
}

@Composable
private fun Glow(modifier: Modifier, light: () -> Float) {
    val run = rememberInfiniteTransition(label = "chroma")
    val phase = run.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val fade = remember { Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.22f), 1f to Color.Black.copy(alpha = 0.75f)) }
    // Only the drawing is done again for each frame.
    Spacer(modifier.fillMaxWidth().height(30.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = light() }.drawBehind {
        val from = phase.value * size.width
        val colors = Brush.horizontalGradient(rainbow, from, from + size.width, TileMode.Repeated)
        drawRect(colors)
        drawRect(fade, blendMode = BlendMode.DstIn)
        val line = 2.5.dp.toPx()
        drawRect(colors, Offset(0f, size.height - line), Size(size.width, line))
    })
}
