package io.github.rostgram.ui

import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.github.rostgram.BuildConfig
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.say
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** The sign of the app. It grows when it appears. */
@Composable
fun Sprout(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, alive: Boolean = true) {
    val grow = remember { Animatable(if (alive) 0f else 1f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(0.55f, 60f)) }
    val sway = if (alive && !Prefs.still) {
        val wind = rememberInfiniteTransition(label = "wind")
        val angle by wind.animateFloat(-2.5f, 2.5f, infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.EaseInOutSine), RepeatMode.Reverse), label = "sway")
        angle
    } else 0f
    Canvas(modifier) {
        val unit = size.minDimension / 100f
        val ground = Offset(50 * unit, 96 * unit)
        rotate(sway, ground) {
            val stem = Path().apply {
                moveTo(50 * unit, 96 * unit)
                quadraticTo(48 * unit, 74 * unit, 50 * unit, (96 - 42 * grow.value.coerceIn(0f, 1f)) * unit)
            }
            drawPath(stem, color, style = Stroke(8 * unit, cap = StrokeCap.Round))
            val right = Path().apply {
                moveTo(50 * unit, 56 * unit)
                cubicTo(50 * unit, 26 * unit, 66 * unit, 8 * unit, 97 * unit, 8 * unit)
                cubicTo(97 * unit, 40 * unit, 80 * unit, 56 * unit, 50 * unit, 56 * unit)
                close()
            }
            val left = Path().apply {
                moveTo(50 * unit, 72 * unit)
                cubicTo(50 * unit, 50 * unit, 34 * unit, 36 * unit, 5 * unit, 36 * unit)
                cubicTo(5 * unit, 60 * unit, 22 * unit, 72 * unit, 50 * unit, 72 * unit)
                close()
            }
            scale(((grow.value - 0.25f) / 0.75f).coerceIn(0f, 1.2f), Offset(50 * unit, 56 * unit)) { drawPath(right, color) }
            scale(((grow.value - 0.45f) / 0.55f).coerceIn(0f, 1.2f), Offset(50 * unit, 72 * unit)) { drawPath(left, color.copy(alpha = 0.78f)) }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Login(state: TdApi.AuthorizationState?) {
    var greeted by rememberSaveable { mutableStateOf(Prefs.greeted) }
    var back by rememberSaveable { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    LaunchedEffect(state?.javaClass) { back = false }
    val step = when {
        BuildConfig.API_ID == 0 -> "keys"
        !greeted -> "hello"
        state is TdApi.AuthorizationStateWaitPhoneNumber || back -> "phone"
        state is TdApi.AuthorizationStateWaitCode -> "code"
        state is TdApi.AuthorizationStateWaitPassword -> "password"
        state is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> "qr"
        state is TdApi.AuthorizationStateWaitEmailAddress -> "email"
        state is TdApi.AuthorizationStateWaitEmailCode -> "emailcode"
        state is TdApi.AuthorizationStateWaitRegistration -> "register"
        state is TdApi.AuthorizationStateWaitPremiumPurchase -> "premium"
        else -> "wait"
    }
    val lines by Td.accounts.collectAsStateWithLifecycle()
    val second = lines.any { it.ready }
    androidx.activity.compose.BackHandler(second) { Td.giveUp() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        AnimatedContent(step, Modifier.widthIn(max = 520.dp).fillMaxSize(), label = "login", transitionSpec = {
            (slideInHorizontally(spring(0.85f, Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(140)))
        }) { now ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when (now) {
                    "keys" -> Page(say("Нет ключей", "No keys"), say("Эта сборка сделана без API_ID и API_HASH. Как их получить, написано в README", "This build was made without API_ID and API_HASH. README tells how to get them"))
                    "hello" -> Hello { greeted = true; Prefs.greeted = true }
                    "phone" -> Phone()
                    "code" -> Code((state as? TdApi.AuthorizationStateWaitCode)?.codeInfo) { back = true }
                    "password" -> Password(state as? TdApi.AuthorizationStateWaitPassword)
                    "qr" -> Qr((state as? TdApi.AuthorizationStateWaitOtherDeviceConfirmation)?.link.orEmpty()) { back = true }
                    "email" -> Ask(say("Почта для входа", "E-mail for signing in"), say("Telegram просит почту, на неё будут приходить коды", "Telegram asks for an e-mail to send the codes to"), say("Почта", "E-mail"), KeyboardType.Email) { Td.ask(TdApi.SetAuthenticationEmailAddress(it)) }
                    "emailcode" -> Ask(say("Код из письма", "The code from the e-mail"), say("Письмо уже отправлено", "The e-mail is on its way"), say("Код", "Code"), KeyboardType.Number) { Td.ask(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(it))) }
                    "register" -> Ask(say("Как тебя зовут?", "What is your name?"), say("Этот номер в Telegram впервые", "This number is new to Telegram"), say("Имя", "Name"), KeyboardType.Text) { Td.ask(TdApi.RegisterUser(it, "", true)) }
                    "premium" -> Page(say("Нужен официальный Telegram", "The official Telegram is needed"), say("Для этого номера Telegram просит оплатить вход. Войди один раз в официальном приложении, потом здесь по QR", "Telegram asks this number to pay for signing in. Sign in once in the official app, then here with a QR code"))
                    else -> Box(Modifier.fillMaxWidth().height(520.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }
                }
            }
        }
        // Where Telegram is blocked, a way around it is needed before the first sign-in.
        if (greeted) androidx.compose.material3.IconButton({ connecting = true }, Modifier.align(Alignment.TopEnd).padding(6.dp)) { androidx.compose.material3.Icon(Icons.Rounded.VpnLock, say("Соединение", "Connection")) }
        if (connecting) androidx.compose.material3.ModalBottomSheet({ connecting = false }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState())) { Connection() }
        }
        if (second) androidx.compose.material3.IconButton({ Td.giveUp() }, Modifier.align(Alignment.TopStart).padding(6.dp)) { androidx.compose.material3.Icon(Icons.AutoMirrored.Rounded.ArrowBack, say("Вернуться к чатам", "Back to the chats")) }
    }
}

@Composable
private fun Page(title: String, text: String, top: @Composable () -> Unit = {}) {
    Spacer(Modifier.height(56.dp))
    top()
    Text(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
    Text(text, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun Hello(next: () -> Unit) {
    Spacer(Modifier.height(36.dp))
    Box(Modifier.size(190.dp).clip(leaf(50, 12)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Sprout(Modifier.size(112.dp), MaterialTheme.colorScheme.onPrimaryContainer) }
    Page("RostGram", say("Личный Telegram: без рекламы, с Tor внутри и чатами, которые читаете только вы двое", "A private Telegram: no ads, Tor inside and chats that only the two of you can read"))
    val tor by TorLink.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Toggle(say("Входить через Tor", "Sign in through Tor"), when (val now = tor) {
            is TorLink.State.Starting -> say("Подключаюсь, ${now.percent}%", "Connecting, ${now.percent}%")
            is TorLink.State.On -> say("Подключён", "Connected")
            is TorLink.State.Broken -> say("Не вышло подключиться", "Could not connect")
            else -> say("Telegram не увидит твой адрес, но будет медленнее", "Telegram will not see your address, but it is slower")
        }, on = Prefs.tor) { TorLink.set(it) }
        Toggle(say("Режим призрака", "Ghost mode"), say("Никто не увидит, что ты прочитал", "Nobody sees that you have read"), on = Prefs.ghost) { Prefs.ghost = it }
    }
    Button(next, Modifier.fillMaxWidth().padding(vertical = 24.dp).height(58.dp)) { Text(say("Начать", "Start"), style = MaterialTheme.typography.titleMedium) }
    Text(say("Неофициальное приложение, с Telegram не связано", "An unofficial app, not connected with Telegram"), Modifier.padding(bottom = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A field with a button that waits for the answer and shakes if it was wrong. */
@Composable
private fun Ask(
    title: String, text: String, label: String, keyboard: KeyboardType, start: String = "", secret: Boolean = false, auto: Int = 0,
    under: @Composable () -> Unit = {}, send: suspend (String) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(start) }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    fun go() {
        if (busy || value.isBlank()) return
        busy = true
        trouble = ""
        scope.launch {
            try {
                send(value.trim())
            } catch (error: TdError) {
                trouble = error.human
                for (to in listOf(18f, -14f, 9f, -5f, 0f)) shake.animateTo(to, tween(55, easing = LinearEasing))
                if (auto > 0) value = ""
            } finally {
                busy = false
            }
        }
    }
    Page(title, text)
    OutlinedTextField(
        value, { value = it; trouble = ""; if (auto > 0 && it.length == auto) go() },
        Modifier.fillMaxWidth().focusRequester(focus).graphicsLayer { translationX = shake.value },
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp), isError = trouble.isNotEmpty(),
        textStyle = MaterialTheme.typography.titleLarge,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done, autoCorrectEnabled = false), keyboardActions = KeyboardActions { go() },
    )
    AnimatedVisibility(trouble.isNotEmpty()) { Text(trouble, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    Button({ go() }, Modifier.fillMaxWidth().padding(top = 20.dp).height(58.dp), enabled = value.isNotBlank() && !busy) {
        if (busy) LoadingIndicator(Modifier.size(34.dp), MaterialTheme.colorScheme.onPrimary) else Text(say("Дальше", "Next"), style = MaterialTheme.typography.titleMedium)
    }
    under()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun Phone() {
    Ask(say("Твой номер", "Your number"), say("С кодом страны. Приложение не читает SIM, поэтому номер введи сам", "With the country code. The app does not read the SIM card, so type it yourself"), say("Номер телефона", "Phone number"), KeyboardType.Phone, "+", under = {
        TextButton({ Td.act { Td.ask(TdApi.RequestQrCodeAuthentication(longArrayOf())) } }, Modifier.padding(top = 10.dp)) { Text(say("Войти по QR-коду", "Sign in with a QR code")) }
    }) { number ->
        // Nothing about the phone itself is told: no SIM, no way to read messages, no missed calls.
        Td.ask(TdApi.SetAuthenticationPhoneNumber(number.filter { it.isDigit() || it == '+' }, TdApi.PhoneNumberAuthenticationSettings(false, false, false, true, false, null, emptyArray())))
    }
}

@Composable
private fun Code(info: TdApi.AuthenticationCodeInfo?, back: () -> Unit) {
    val length = when (val type = info?.type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> type.length
        is TdApi.AuthenticationCodeTypeSms -> type.length
        is TdApi.AuthenticationCodeTypeCall -> type.length
        is TdApi.AuthenticationCodeTypeFragment -> type.length
        else -> 0
    }
    val where = when (info?.type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> say("Код пришёл в Telegram на другом устройстве", "The code is in Telegram on your other device")
        is TdApi.AuthenticationCodeTypeSms -> say("Код придёт в SMS на +${info.phoneNumber}", "The code comes by SMS to +${info.phoneNumber}")
        is TdApi.AuthenticationCodeTypeCall -> say("Код продиктуют по телефону", "You will be called and told the code")
        is TdApi.AuthenticationCodeTypeFragment -> say("Код пришёл на fragment.com", "The code is on fragment.com")
        else -> say("Введи код для +${info?.phoneNumber.orEmpty()}", "Type the code for +${info?.phoneNumber.orEmpty()}")
    }
    Ask(say("Код", "The code"), where, say("Код", "Code"), KeyboardType.Number, auto = length, under = {
        Row {
            TextButton(back) { Text(say("Другой номер", "Another number")) }
            if (info?.nextType != null) TextButton({ Td.act { Td.ask(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) } }) { Text(say("Прислать иначе", "Send it another way")) }
        }
    }) { Td.ask(TdApi.CheckAuthenticationCode(it)) }
}

@Composable
private fun Password(state: TdApi.AuthorizationStateWaitPassword?) {
    val hint = state?.passwordHint.orEmpty()
    Ask(say("Облачный пароль", "Cloud password"), if (hint.isEmpty()) say("Второй замок твоего аккаунта", "The second lock of your account") else say("Подсказка: $hint", "Hint: $hint"), say("Пароль", "Password"), KeyboardType.Password, secret = true) {
        Td.ask(TdApi.CheckAuthenticationPassword(it))
    }
}

@Composable
private fun Qr(link: String, back: () -> Unit) {
    Page(say("Вход по QR", "Sign in with QR"), say("В Telegram на другом устройстве: Настройки, Устройства, Подключить устройство", "In Telegram on another device: Settings, Devices, Link a device"))
    val cells = remember(link) {
        runCatching { QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)) }.getOrNull()
    }
    Box(Modifier.size(272.dp).clip(RoundedCornerShape(32.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        if (cells != null) Canvas(Modifier.size(224.dp)) {
            val side = size.width / cells.width
            for (y in 0 until cells.height) for (x in 0 until cells.width) if (cells[x, y]) {
                drawRect(Color(0xFF10261A), Offset(x * side, y * side), Size(side + 0.6f, side + 0.6f))
            }
        }
    }
    TextButton(back, Modifier.padding(top = 16.dp)) { Text(say("Войти по номеру", "Sign in with a number")) }
}
