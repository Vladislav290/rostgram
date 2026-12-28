package io.github.rostgram.ui

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rostgram.R
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Rost
import io.github.rostgram.core.say
import java.io.File
import java.util.zip.ZipInputStream

val LocalChat = staticCompositionLocalOf<ChatColors> { error("no theme") }
val LocalDark = staticCompositionLocalOf { false }

val chatColors: ChatColors
    @Composable @ReadOnlyComposable get() = LocalChat.current

private val onest = FontFamily(
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_medium, FontWeight.SemiBold),
    Font(R.font.onest_bold, FontWeight.Bold),
    Font(R.font.onest_bold, FontWeight.ExtraBold),
)

private fun type(): Typography {
    fun style(size: Int, line: Int, weight: FontWeight, gap: Double = 0.0) =
        TextStyle(fontFamily = onest, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = gap.sp)
    return Typography(
        displayLarge = style(52, 58, FontWeight.Bold, -1.2), displayMedium = style(42, 48, FontWeight.Bold, -0.9), displaySmall = style(34, 40, FontWeight.Bold, -0.6),
        headlineLarge = style(30, 36, FontWeight.Bold, -0.5), headlineMedium = style(26, 32, FontWeight.Bold, -0.4), headlineSmall = style(22, 28, FontWeight.Bold, -0.2),
        titleLarge = style(20, 26, FontWeight.Bold, -0.1), titleMedium = style(16, 22, FontWeight.Medium), titleSmall = style(14, 20, FontWeight.Medium),
        bodyLarge = style(16, 22, FontWeight.Normal), bodyMedium = style(14, 20, FontWeight.Normal), bodySmall = style(12, 16, FontWeight.Normal),
        labelLarge = style(14, 20, FontWeight.Medium), labelMedium = style(12, 16, FontWeight.Medium), labelSmall = style(11, 14, FontWeight.Medium),
    )
}

/** Three round corners and a sharp one: the shape of a leaf goes through the whole app. */
/** Round things are really round, cards keep one sharper corner. */
fun leaf(percent: Int = 50, tip: Int = 16) = if (percent == 50) RoundedCornerShape(50) else RoundedCornerShape(topStartPercent = percent, topEndPercent = percent, bottomEndPercent = tip, bottomStartPercent = percent)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
private fun look(): Look {
    val context = LocalContext.current
    val system = isSystemInDarkTheme()
    val dark = when (Prefs.mode) { 1 -> false; 2 -> true; else -> system }
    val palette = Prefs.palette
    val seed = Prefs.seed
    val black = Prefs.black
    val imported = Prefs.imported
    return remember(dark, palette, seed, black, imported) {
        if (palette == "file" && imported.isNotEmpty()) Themes.load(context)?.let { return@remember it }
        if (palette == "phone" && Build.VERSION.SDK_INT >= 31) {
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            return@remember Looks.of(if (dark && black) Palette.scheme(scheme.primary, true, true) else scheme, dark)
        }
        val color = if (palette == "own" && seed != 0) Color(seed) else Looks.seed(palette)
        Looks.of(Palette.scheme(color, dark, dark && black), dark)
    }
}

/** When the theme changes, the colours flow from one into another. */
@Composable
private fun flow(scheme: ColorScheme): ColorScheme {
    if (Prefs.still) return scheme
    @Composable
    fun soft(color: Color): Color = animateColorAsState(color, tween(420), label = "theme").value
    return scheme.copy(
        primary = soft(scheme.primary), onPrimary = soft(scheme.onPrimary), primaryContainer = soft(scheme.primaryContainer), onPrimaryContainer = soft(scheme.onPrimaryContainer),
        secondaryContainer = soft(scheme.secondaryContainer), onSecondaryContainer = soft(scheme.onSecondaryContainer),
        background = soft(scheme.background), surface = soft(scheme.surface), onSurface = soft(scheme.onSurface), onSurfaceVariant = soft(scheme.onSurfaceVariant),
        surfaceContainerLowest = soft(scheme.surfaceContainerLowest), surfaceContainerLow = soft(scheme.surfaceContainerLow), surfaceContainer = soft(scheme.surfaceContainer),
        surfaceContainerHigh = soft(scheme.surfaceContainerHigh), surfaceContainerHighest = soft(scheme.surfaceContainerHighest),
    )
}

@Composable
fun RostTheme(content: @Composable () -> Unit) {
    val look = look()
    val type = remember { type() }
    CompositionLocalProvider(LocalChat provides look.chat, LocalDark provides look.dark) {
        MaterialExpressiveTheme(
            colorScheme = flow(look.scheme),
            motionScheme = if (Prefs.still) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = shapes,
            typography = type,
            content = content,
        )
    }
}

/** Themes of other Telegram apps: .attheme of Android and .tdesktop-theme of the desktop. */
object Themes {
    private fun folder(context: Context) = File(context.filesDir, "theme").apply { mkdirs() }

    fun load(context: Context): Look? = runCatching {
        val picture = File(folder(context), "wall").takeIf { it.exists() }?.path
        Looks.imported(File(folder(context), "colors").readText(), picture)
    }.getOrNull()

    /** The name of the theme, or null if there are no colours inside. */
    fun take(context: Context, uri: Uri, name: String): String? {
        val data = context.contentResolver.openInputStream(uri)?.use { it.readNBytes(LIMIT) } ?: return null
        var colors = data
        var picture: ByteArray? = null
        if (data.size > 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte()) {
            ZipInputStream(data.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val file = entry.name.substringAfterLast('/')
                    if (file.endsWith(".tdesktop-theme") || file.endsWith(".tdesktop-palette")) colors = zip.readNBytes(LIMIT)
                    else if (file.startsWith("background.") || file.startsWith("tiled.")) picture = zip.readNBytes(LIMIT)
                }
            }
        }
        val text = Rost.theme(colors) ?: return null
        val (from, till) = text.lineSequence().first().split(' ').map { it.toInt() }
        if (till > from) picture = colors.copyOfRange(from, till)
        if (Looks.imported(text, null) == null) return null
        File(folder(context), "colors").writeText(text)
        File(folder(context), "wall").let { file -> picture?.let(file::writeBytes) ?: file.delete() }
        val title = name.substringBeforeLast('.').ifBlank { say("Своя тема", "Own theme") }
        // The time makes the same file count as a new one.
        Prefs.imported = "$title\n${System.currentTimeMillis()}"
        Prefs.palette = "file"
        return title
    }

    private const val LIMIT = 24 * 1024 * 1024
}
