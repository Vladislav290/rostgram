package io.github.rostgram.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Makes all colours of the app out of one. Lightness is counted as the eye sees it, so text stays readable. */
object Palette {
    /** Hue in degrees and how strong the colour is. */
    class Tint(val hue: Float, val chroma: Float)

    private fun linear(value: Float) = if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
    private fun gamma(value: Float) = if (value <= 0.0031308f) value * 12.92f else 1.055f * value.pow(1 / 2.4f) - 0.055f

    fun tint(color: Color): Tint {
        val r = linear(color.red)
        val g = linear(color.green)
        val b = linear(color.blue)
        val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
        val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
        val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
        val x = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
        val y = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
        val hue = (atan2(y, x) * 180 / PI).toFloat()
        return Tint(if (hue < 0) hue + 360 else hue, hypot(x, y))
    }

    /** Red, green and blue of an OKLCH colour, not cut to what a screen can show. */
    private fun rgb(light: Float, chroma: Float, hue: Float): FloatArray {
        val x = chroma * cos(hue * PI / 180).toFloat()
        val y = chroma * sin(hue * PI / 180).toFloat()
        val l = (light + 0.3963377774f * x + 0.2158037573f * y).pow3()
        val m = (light - 0.1055613458f * x - 0.0638541728f * y).pow3()
        val s = (light - 0.0894841775f * x - 1.2914855480f * y).pow3()
        return floatArrayOf(
            4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s,
            -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s,
            -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s,
        )
    }

    private fun Float.pow3() = this * this * this

    /** The tone is the L* of CIE, 0 is black and 100 is white: fifty between two colours always give enough contrast. */
    fun tone(tint: Tint, tone: Float): Color {
        if (tone <= 0f) return Color.Black
        if (tone >= 100f) return Color.White
        val wanted = if (tone > 8f) ((tone + 16) / 116).pow3() else tone / 903.3f
        var chroma = tint.chroma
        while (true) {
            var low = 0f
            var high = 1f
            var color = floatArrayOf(0f, 0f, 0f)
            repeat(22) {
                val middle = (low + high) / 2
                color = rgb(middle, chroma, tint.hue)
                if (0.2126f * color[0] + 0.7152f * color[1] + 0.0722f * color[2] < wanted) low = middle else high = middle
            }
            if (chroma < 0.002f || color.all { it in -0.0005f..1.0005f }) {
                return Color(gamma(color[0].coerceIn(0f, 1f)), gamma(color[1].coerceIn(0f, 1f)), gamma(color[2].coerceIn(0f, 1f)))
            }
            chroma *= 0.94f
        }
    }

    fun contrast(a: Color, b: Color): Float {
        val first = a.luminance() + 0.05f
        val second = b.luminance() + 0.05f
        return if (first > second) first / second else second / first
    }

    /** The colour itself if it can be read on this background, or the nearest one that can. */
    fun readable(color: Color, back: Color, least: Float = 4.5f): Color {
        if (contrast(color, back) >= least) return color
        val tint = tint(color)
        val up = contrast(Color.White, back) > contrast(Color.Black, back)
        for (step in 1..50) {
            val tone = if (up) 50f + step else 50f - step
            val candidate = tone(tint, tone)
            if (contrast(candidate, back) >= least) return candidate
        }
        return if (up) Color.White else Color.Black
    }

    fun scheme(seed: Color, dark: Boolean, black: Boolean): ColorScheme {
        val base = tint(seed)
        val gray = base.chroma < 0.02f
        val main = Tint(base.hue, if (gray) base.chroma else base.chroma.coerceIn(0.09f, 0.20f))
        val calm = Tint(base.hue, if (gray) base.chroma else main.chroma * 0.36f)
        val other = Tint((base.hue + 62) % 360, if (gray) base.chroma else main.chroma * 0.62f)
        val flat = Tint(base.hue, if (gray) 0f else 0.010f)
        val soft = Tint(base.hue, if (gray) 0.002f else 0.020f)
        val bad = Tint(27f, 0.19f)
        fun surface(normal: Float, night: Float) = tone(flat, if (black) night else normal)
        return if (dark) darkColorScheme(
            primary = tone(main, 80f), onPrimary = tone(main, 20f), primaryContainer = tone(main, 30f), onPrimaryContainer = tone(main, 91f),
            inversePrimary = tone(main, 40f),
            secondary = tone(calm, 80f), onSecondary = tone(calm, 20f), secondaryContainer = tone(calm, 28f), onSecondaryContainer = tone(calm, 91f),
            tertiary = tone(other, 80f), onTertiary = tone(other, 20f), tertiaryContainer = tone(other, 30f), onTertiaryContainer = tone(other, 91f),
            background = surface(6f, 0f), onBackground = tone(flat, 91f),
            surface = surface(6f, 0f), onSurface = tone(flat, 91f), surfaceVariant = tone(soft, 28f), onSurfaceVariant = tone(soft, 80f),
            surfaceTint = tone(main, 80f), inverseSurface = tone(flat, 91f), inverseOnSurface = tone(flat, 20f),
            error = tone(bad, 80f), onError = tone(bad, 20f), errorContainer = tone(bad, 30f), onErrorContainer = tone(bad, 91f),
            outline = tone(soft, 60f), outlineVariant = tone(soft, 30f), scrim = Color.Black,
            surfaceBright = surface(24f, 20f), surfaceDim = surface(6f, 0f),
            surfaceContainerLowest = surface(4f, 0f), surfaceContainerLow = surface(10f, 6f), surfaceContainer = surface(12f, 9f),
            surfaceContainerHigh = surface(17f, 13f), surfaceContainerHighest = surface(22f, 18f),
        ) else lightColorScheme(
            primary = tone(main, 40f), onPrimary = Color.White, primaryContainer = tone(main, 90f), onPrimaryContainer = tone(main, 16f),
            inversePrimary = tone(main, 80f),
            secondary = tone(calm, 40f), onSecondary = Color.White, secondaryContainer = tone(calm, 91f), onSecondaryContainer = tone(calm, 16f),
            tertiary = tone(other, 40f), onTertiary = Color.White, tertiaryContainer = tone(other, 90f), onTertiaryContainer = tone(other, 16f),
            background = tone(flat, 98f), onBackground = tone(flat, 10f),
            surface = tone(flat, 98f), onSurface = tone(flat, 10f), surfaceVariant = tone(soft, 90f), onSurfaceVariant = tone(soft, 30f),
            surfaceTint = tone(main, 40f), inverseSurface = tone(flat, 20f), inverseOnSurface = tone(flat, 95f),
            error = tone(bad, 40f), onError = Color.White, errorContainer = tone(bad, 90f), onErrorContainer = tone(bad, 16f),
            outline = tone(soft, 50f), outlineVariant = tone(soft, 80f), scrim = Color.Black,
            surfaceBright = tone(flat, 98f), surfaceDim = tone(flat, 87f),
            surfaceContainerLowest = Color.White, surfaceContainerLow = tone(flat, 96f), surfaceContainer = tone(flat, 94f),
            surfaceContainerHigh = tone(flat, 92f), surfaceContainerHighest = tone(flat, 90f),
        )
    }

    fun mix(a: Color, b: Color, part: Float) = Color(a.red + (b.red - a.red) * part, a.green + (b.green - a.green) * part, a.blue + (b.blue - a.blue) * part)
}

/** What a chat needs beyond the usual roles. */
@Immutable
data class ChatColors(
    val top: Color,
    val bottom: Color,
    val theirs: Color,
    val onTheirs: Color,
    val theirsAccent: Color,
    val mine: Color,
    val onMine: Color,
    val mineAccent: Color,
    val mineSoft: Color,
    val theirsSoft: Color,
    /** The path to the picture of an imported theme. */
    val picture: String? = null,
)

@Immutable
class Look(val scheme: ColorScheme, val chat: ChatColors, val dark: Boolean)

object Looks {
    class Own(val id: String, val ru: String, val en: String, val seed: Color)

    val all = listOf(
        Own("sprout", "Росток", "Sprout", Color(0xFF1E9E62)),
        Own("moss", "Мох", "Moss", Color(0xFF7A8B2A)),
        Own("sea", "Море", "Sea", Color(0xFF0E8A9E)),
        Own("sky", "Небо", "Sky", Color(0xFF3A7BE0)),
        Own("iris", "Ирис", "Iris", Color(0xFF7657E0)),
        Own("berry", "Ягода", "Berry", Color(0xFFC83E78)),
        Own("dawn", "Рассвет", "Dawn", Color(0xFFE0633A)),
        Own("honey", "Мёд", "Honey", Color(0xFFC98A12)),
        Own("stone", "Камень", "Stone", Color(0xFF7A7D80)),
    )

    fun seed(id: String) = (all.firstOrNull { it.id == id } ?: all[0]).seed

    fun of(scheme: ColorScheme, dark: Boolean): Look {
        val accent = Palette.tint(scheme.primary)
        val calm = Palette.Tint(accent.hue, minOf(accent.chroma, 0.045f))
        val black = scheme.surface == Color.Black
        val mine = if (dark) Palette.tone(Palette.Tint(accent.hue, accent.chroma * 0.75f), 32f) else Palette.tone(Palette.Tint(accent.hue, accent.chroma * 0.42f), 89f)
        val theirs = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
        val onMine = Palette.readable(scheme.onSurface, mine, 7f)
        val onTheirs = Palette.readable(scheme.onSurface, theirs, 7f)
        return Look(scheme, ChatColors(
            top = if (black) Color.Black else if (dark) Palette.tone(calm, 8f) else Palette.tone(calm, 93f),
            bottom = if (black) Color.Black else if (dark) Palette.tone(Palette.Tint((calm.hue + 40) % 360, calm.chroma), 12f) else Palette.tone(Palette.Tint((calm.hue + 40) % 360, calm.chroma), 88f),
            theirs = theirs, onTheirs = onTheirs, theirsAccent = Palette.readable(scheme.primary, theirs),
            mine = mine, onMine = onMine, mineAccent = Palette.readable(if (dark) Palette.tone(accent, 88f) else scheme.primary, mine),
            mineSoft = Palette.readable(Palette.mix(onMine, mine, 0.32f), mine), theirsSoft = Palette.readable(Palette.mix(onTheirs, theirs, 0.36f), theirs),
        ), dark)
    }

    /**
     * A theme made for another Telegram app. Its background, accent and bubbles are kept, everything else is grown from
     * them, and a text that could not be read is made lighter or darker.
     */
    fun imported(file: String, picture: String?): Look? {
        val colors = file.lineSequence().drop(1).mapNotNull { line ->
            val (name, value) = line.split(' ').takeIf { it.size == 2 } ?: return@mapNotNull null
            name to (value.toIntOrNull() ?: return@mapNotNull null)
        }.toMap()
        if (colors.isEmpty()) return null
        fun find(vararg names: String): Color? = names.firstNotNullOfOrNull { name -> colors[name]?.let { Color(it) }?.takeIf { it.alpha > 0.5f }?.copy(alpha = 1f) }

        val text = find("windowBackgroundWhiteBlackText", "windowFg")
        val back = find("windowBackgroundWhite", "windowBg") ?: if (text != null && text.luminance() > 0.5f) Color(0xFF111111) else Color.White
        val dark = back.luminance() < 0.18f
        val accent = find(
            "featuredStickers_addButton", "chats_actionBackground", "windowBackgroundWhiteBlueHeader", "windowBackgroundWhiteBlueText",
            "windowBackgroundWhiteValueText", "windowBgActive", "activeButtonBg", "actionBarDefault",
        ) ?: Color(0xFF3A7BE0)
        val black = dark && back.luminance() < 0.0006f
        val base = Palette.scheme(accent, dark, black)
        val on = Palette.readable(text ?: base.onSurface, back, 7f)
        val gray = find("windowBackgroundGray", "windowBgOver") ?: Palette.mix(back, on, 0.05f)
        val scheme = base.copy(
            background = back, surface = back, surfaceDim = back, onBackground = on, onSurface = on,
            onSurfaceVariant = Palette.readable(find("windowBackgroundWhiteGrayText", "windowSubTextFg") ?: Palette.mix(on, back, 0.35f), Palette.mix(back, on, 0.12f)),
            surfaceContainerLowest = Palette.mix(back, if (dark) Color.Black else Color.White, 0.3f),
            surfaceContainerLow = Palette.mix(back, gray, 0.6f), surfaceContainer = gray,
            surfaceContainerHigh = Palette.mix(gray, on, 0.06f), surfaceContainerHighest = Palette.mix(gray, on, 0.10f),
            primary = Palette.readable(accent, back, 3f),
        ).let { it.copy(onPrimary = Palette.readable(it.onPrimary, it.primary)) }
        val own = of(scheme, dark).chat
        val theirs = find("chat_inBubble", "msgInBg") ?: own.theirs
        val mine = find("chat_outBubble", "msgOutBg") ?: own.mine
        val onTheirs = Palette.readable(find("chat_messageTextIn", "historyTextInFg") ?: on, theirs)
        val onMine = Palette.readable(find("chat_messageTextOut", "historyTextOutFg") ?: on, mine)
        val wall = find("chat_wallpaper", "historyComposeAreaBg")
        return Look(scheme, ChatColors(
            top = wall ?: own.top,
            bottom = find("chat_wallpaper_gradient_to", "key_chat_wallpaper_gradient_to1") ?: wall ?: own.bottom,
            theirs = theirs, onTheirs = onTheirs,
            theirsAccent = Palette.readable(find("chat_messageLinkIn", "historyLinkInFg") ?: scheme.primary, theirs),
            mine = mine, onMine = onMine,
            mineAccent = Palette.readable(find("chat_messageLinkOut", "historyLinkOutFg") ?: scheme.primary, mine),
            mineSoft = Palette.readable(find("chat_outTimeText", "msgOutDateFg") ?: Palette.mix(onMine, mine, 0.3f), mine),
            theirsSoft = Palette.readable(find("chat_inTimeText", "msgInDateFg") ?: Palette.mix(onTheirs, theirs, 0.3f), theirs),
            picture = picture,
        ), dark)
    }

    /** Names of people in groups: the numbers come from the server, the colours fit the theme. */
    fun person(id: Int, back: Color): Color {
        val hues = floatArrayOf(25f, 55f, 300f, 145f, 205f, 250f, 350f)
        return Palette.readable(Palette.tone(Palette.Tint(hues[Math.floorMod(id, 7)], 0.14f), 55f), back)
    }

    fun code(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF)
}
