package io.github.rostgram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.rostgram.core.Prefs
import kotlinx.coroutines.delay

internal val rainbow = listOf(Color(0xFFFF3B5C), Color(0xFFFF9F1C), Color(0xFFF7E733), Color(0xFF2EE66B), Color(0xFF1FD6FF), Color(0xFF5B6CFF), Color(0xFFD63BFF), Color(0xFFFF3B5C))

/** The space that the light needs above the message field. */
val CHROMA = 12.dp

/**
 * A running rainbow that lies on the round upper edge of the message field, like the light of a gaming keyboard: always, or
 * for a few seconds when a message comes or goes. [beat] is what lights it up. It is bigger than the
 * field by [CHROMA] at the top and on both sides, so that the light is not cut off. While it is dark nothing is drawn and nothing is counted.
 */
@Composable
fun Chroma(beat: Any?, corner: Dp, modifier: Modifier = Modifier) {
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
    if (lit) Glow(corner, modifier) { light.value }
}

@Composable
private fun Glow(corner: Dp, modifier: Modifier, light: () -> Float) {
    val run = rememberInfiniteTransition(label = "chroma")
    val phase = run.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    // Only the drawing is done again for each frame.
    Spacer(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = light() }.drawWithCache {
        val top = CHROMA.toPx()
        val edge = CHROMA.toPx() + 1.dp.toPx()
        val round = corner.toPx()
        // From the middle of the left end over the top to the middle of the right end.
        val path = Path().apply {
            moveTo(edge, top + round)
            arcTo(Rect(edge, top, edge + 2 * round, top + 2 * round), 180f, 90f, false)
            lineTo(size.width - edge - round, top)
            arcTo(Rect(size.width - edge - 2 * round, top, size.width - edge, top + 2 * round), 270f, 90f, false)
        }
        // The light goes out where the field begins to turn down.
        val fade = Brush.verticalGradient(0f to Color.Black, 0.35f to Color.Black, 1f to Color.Transparent, startY = top, endY = top + round)
        // Many thin veils on top of each other look like one soft light.
        val layers = List(14) { Stroke((CHROMA.toPx() * 2) * (1 - it / 14f), cap = StrokeCap.Round) to 0.018f + 0.0045f * it } + (Stroke(2.dp.toPx(), cap = StrokeCap.Round) to 1f)
        onDrawBehind {
            val from = phase.value * size.width
            val colors = Brush.horizontalGradient(rainbow, from, from + size.width, TileMode.Repeated)
            for ((stroke, strong) in layers) drawPath(path, colors, strong, stroke)
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    })
}
