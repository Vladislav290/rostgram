package io.github.rostgram.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.rostgram.R
import io.github.rostgram.Screen
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The icons to choose from. Each is an alias in the manifest, drawn by tools/make-icons.ps1. */
enum class AppIcon(val alias: String, @DrawableRes val back: Int, @DrawableRes val front: Int, val seed: Long, val black: Boolean = false) {
    Sprout("MainActivity", R.drawable.ic_back, R.drawable.ic_front, 0xFF128A58),
    Amoled("icon.Amoled", R.drawable.ic_back_amoled, R.drawable.ic_front_amoled, 0xFF1FC978, true),
    Mono("icon.Mono", R.drawable.ic_back_mono, R.drawable.ic_front_mono, 0xFF6E6E6E),
    Midnight("icon.Midnight", R.drawable.ic_back_midnight, R.drawable.ic_front_midnight, 0xFF24407A),
    Iris("icon.Iris", R.drawable.ic_back_iris, R.drawable.ic_front_iris, 0xFF6A45D9),
    Sunset("icon.Sunset", R.drawable.ic_back_sunset, R.drawable.ic_front_sunset, 0xFFFF6F61),
    Sea("icon.Sea", R.drawable.ic_back_sea, R.drawable.ic_front_sea, 0xFF1290B5),
    Cherry("icon.Cherry", R.drawable.ic_back_cherry, R.drawable.ic_front_cherry, 0xFFD7263D),
    Gold("icon.Gold", R.drawable.ic_back_gold, R.drawable.ic_front_gold, 0xFFC9962E, true),
    Rainbow("icon.Rainbow", R.drawable.ic_back_rainbow, R.drawable.ic_front_rainbow, 0xFFD63BFF, true);

    fun title() = when (this) {
        Sprout -> say("Росток", "Sprout")
        Amoled -> "AMOLED"
        Mono -> say("Чёрно-белая", "Black and white")
        Midnight -> say("Полночь", "Midnight")
        Iris -> say("Ирис", "Iris")
        Sunset -> say("Закат", "Sunset")
        Sea -> say("Море", "Sea")
        Cherry -> say("Вишня", "Cherry")
        Gold -> say("Золото", "Gold")
        Rainbow -> say("Радуга", "Rainbow")
    }

    companion object {
        val now get() = entries.getOrElse(Prefs.icon) { Sprout }

        /** The new one is switched on before the old one goes: without any alias the app would leave the launcher. */
        fun set(context: Context, icon: AppIcon) {
            fun turn(one: AppIcon, on: Boolean) = context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, "io.github.rostgram.${one.alias}"),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
            Prefs.icon = icon.ordinal
            if (Prefs.iconColor) paint(Color(icon.seed), icon.black)
            turn(icon, true)
            entries.filter { it != icon }.forEach { turn(it, false) }
        }

        /** The whole app takes the colour of the icon. */
        fun paint(seed: Color, black: Boolean) {
            Prefs.seed = seed.toArgb()
            Prefs.palette = "own"
            if (black) {
                Prefs.mode = 2
                Prefs.black = true
            }
        }
    }
}

@Composable
fun IconPart() {
    val context = LocalContext.current
    var wanted by remember { mutableStateOf<AppIcon?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { Td.act { picture = withContext(Dispatchers.IO) { OwnIcon.read(context, it) } } } }
    Group(say("Иконка", "Icon")) {
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), MaterialTheme.colorScheme.surfaceContainer) {
            LazyRow(Modifier.padding(vertical = 16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(AppIcon.entries) { icon ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Sign(icon, Modifier.press(Round) { if (icon != AppIcon.now) wanted = icon }.then(if (icon == AppIcon.now) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, Round) else Modifier))
                        Text(icon.title(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Toggle(say("Цвет приложения под иконку", "Colours of the app after the icon"), icon = Icons.Rounded.Palette, on = Prefs.iconColor) {
            Prefs.iconColor = it
            if (it) AppIcon.now.let { icon -> AppIcon.paint(Color(icon.seed), icon.black) }
        }
        Line(say("Своя иконка", "An icon of your own"), say("Любая картинка, появится ярлыком на рабочем столе", "Any picture, it becomes a shortcut on the home screen"), Icons.Rounded.AddPhotoAlternate, onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    }
    wanted?.let { icon ->
        AlertDialog({ wanted = null }, { Button({ wanted = null; AppIcon.set(context, icon) }) { Text(say("Сменить", "Change")) } }, dismissButton = { TextButton({ wanted = null }) { Text(say("Отмена", "Cancel")) } },
            icon = { Sign(icon) }, title = { Text(icon.title()) },
            text = { Text(say("Телефон обновит рабочий стол, приложение может закрыться. Если значок пропал с рабочего стола, он есть в списке приложений", "The phone refreshes the home screen and the app may close. If the icon is gone from the home screen, it is in the list of apps")) })
    }
    picture?.let { Crop(it) { picture = null } }
}

@Composable
private fun Sign(icon: AppIcon, modifier: Modifier = Modifier) = Box(modifier.size(64.dp).clip(Round)) {
    // The launcher shows the middle two thirds of an icon.
    for (layer in listOf(icon.back, icon.front)) Image(painterResource(layer), null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
}

/** Moves and stretches a picture under a round window. */
@Composable
private fun Crop(picture: Bitmap, close: () -> Unit) {
    val context = LocalContext.current
    val image = remember(picture) { picture.asImageBitmap() }
    var zoom by remember { mutableFloatStateOf(1f) }
    // The middle of the window as a part of the picture.
    var middle by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    val short = minOf(picture.width, picture.height).toFloat()
    fun side() = short / zoom
    fun keep(at: Offset): Offset {
        val x = side() / 2 / picture.width
        val y = side() / 2 / picture.height
        return Offset(at.x.coerceIn(x, 1 - x), at.y.coerceIn(y, 1 - y))
    }
    AlertDialog(close, {
        Button({
            OwnIcon.pin(context, OwnIcon.draw(picture, middle.x * picture.width - side() / 2, middle.y * picture.height - side() / 2, side()))
            close()
        }) { Text(say("На рабочий стол", "To the home screen")) }
    }, dismissButton = { TextButton(close) { Text(say("Отмена", "Cancel")) } }, title = { Text(say("Своя иконка", "An icon of your own")) }, text = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(220.dp).clip(Round).pointerInput(picture) {
                detectTransformGestures { _, pan, scale, _ ->
                    zoom = (zoom * scale).coerceIn(1f, 8f)
                    middle = keep(middle - Offset(pan.x / size.width * side() / picture.width, pan.y / size.height * side() / picture.height))
                }
            }) {
                val from = IntOffset((middle.x * picture.width - side() / 2).toInt().coerceAtLeast(0), (middle.y * picture.height - side() / 2).toInt().coerceAtLeast(0))
                drawImage(image, from, IntSize(side().toInt(), side().toInt()), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            }
            Text(say("Двигай и растягивай двумя пальцами", "Move it and stretch it with two fingers"), Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodySmall)
        }
    })
}

/** Android lets nobody change the icon in the list of apps to a picture, but a shortcut may look like anything. */
object OwnIcon {
    private const val SIZE = 432

    fun read(context: Context, uri: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > 1600) decoder.setTargetSize(maxOf(1, info.size.width * 1600 / long), maxOf(1, info.size.height * 1600 / long))
    }

    /** The chosen square fills the middle two thirds, what lies around it the rest. */
    fun draw(from: Bitmap, left: Float, top: Float, side: Float): Bitmap {
        val result = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val scale = SIZE / 1.5f / side
        val edge = SIZE / 6f
        val matrix = Matrix().apply { postTranslate(-left, -top); postScale(scale, scale); postTranslate(edge, edge) }
        android.graphics.Canvas(result).apply { drawColor(seed(from).toArgb()); drawBitmap(from, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        return result
    }

    /** The colour that a person would name: not the average, which is always grey, but the strongest that there is much of. */
    fun seed(picture: Bitmap): Color {
        val small = Bitmap.createScaledBitmap(picture, 32, 32, true)
        val weight = FloatArray(12)
        val sum = Array(12) { FloatArray(3) }
        val hsv = FloatArray(3)
        for (x in 0 until 32) for (y in 0 until 32) {
            val pixel = small.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            val strength = hsv[1] * hsv[2]
            if (strength < 0.12f) continue
            val part = (hsv[0] / 30).toInt().coerceIn(0, 11)
            weight[part] += strength
            sum[part][0] += android.graphics.Color.red(pixel) * strength
            sum[part][1] += android.graphics.Color.green(pixel) * strength
            sum[part][2] += android.graphics.Color.blue(pixel) * strength
        }
        val best = weight.indices.maxBy { weight[it] }
        if (weight[best] == 0f) return Color(0xFF6E6E6E)
        return Color((sum[best][0] / weight[best]).toInt(), (sum[best][1] / weight[best]).toInt(), (sum[best][2] / weight[best]).toInt())
    }

    fun pin(context: Context, picture: Bitmap) {
        if (Prefs.iconColor) AppIcon.paint(seed(picture), false)
        val shortcuts = context.getSystemService(ShortcutManager::class.java)
        val shortcut = ShortcutInfo.Builder(context, "own-${System.currentTimeMillis()}").setShortLabel("RostGram")
            .setIcon(android.graphics.drawable.Icon.createWithAdaptiveBitmap(picture))
            .setIntent(Intent(context, Screen::class.java).setAction(Intent.ACTION_MAIN)).build()
        if (!shortcuts.isRequestPinShortcutSupported || !shortcuts.requestPinShortcut(shortcut, null)) Td.troubles.tryEmit(say("Лаунчер не принимает ярлыки", "The launcher does not take shortcuts"))
    }
}
