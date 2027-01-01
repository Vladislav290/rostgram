package io.github.rostgram.ui

import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import io.github.rostgram.core.Lookup
import io.github.rostgram.core.Lookup.Kind
import io.github.rostgram.core.TdError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rostgram.core.Gate
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.Trace
import io.github.rostgram.core.Words
import io.github.rostgram.core.say

private fun name(kind: Kind) = when (kind) {
    Kind.Nick -> say("Ник", "Nickname")
    Kind.Phone -> say("Номер", "Number")
    Kind.Mail -> say("Почта", "Mail")
    Kind.Site -> say("Сайт", "Site")
}

private fun icon(kind: Kind) = when (kind) {
    Kind.Nick -> Icons.Rounded.AlternateEmail
    Kind.Phone -> Icons.Rounded.Phone
    Kind.Mail -> Icons.Rounded.Mail
    Kind.Site -> Icons.Rounded.Language
}

/** Everything openly known about a nickname, a number, a mail address or a site. One field, four doors. */
@Composable
fun TraceScreen(start: String) {
    var kind by rememberSaveable { mutableStateOf(Lookup.guess(start)) }
    var nick by rememberSaveable { mutableStateOf(start) }
    Column(Modifier.fillMaxSize()) {
        TopLine(say("Разведка", "Lookup"), Way::back)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
            for (one in Kind.entries) {
                val on = one == kind
                val round by animateDpAsState(if (on) 26.dp else 16.dp, spring(0.55f, 420f), label = "door")
                val front = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.weight(1f).press(RoundedCornerShape(round)) { kind = one }.background(if (on) accentBrush() else SolidColor(MaterialTheme.colorScheme.surfaceContainerHigh)).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon(one), null, Modifier.size(24.dp), front)
                    Text(name(one), Modifier.padding(top = 4.dp), color = front, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        AnimatedContent(kind, Modifier.weight(1f), label = "doors", transitionSpec = {
            val side = if (targetState.ordinal > initialState.ordinal) 1 else -1
            if (Prefs.still) fadeIn(tween(120)) togetherWith fadeOut(tween(90))
            else (slideInHorizontally(spring(0.86f, 420f)) { it / 3 * side } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(180)) { -it / 4 * side } + fadeOut(tween(140)))
        }) { now ->
            if (now == Kind.Nick) NickPart(if (Lookup.guess(nick) == Kind.Nick) nick else "")
            else FactPart(now, if (start.isNotEmpty() && Lookup.guess(start) == now) start else "") { nick = it; kind = Kind.Nick }
        }
    }
}

/** A number, a mail address or a site: a card with what is known, and what can be done next. */
@Composable
private fun FactPart(kind: Kind, start: String, toNick: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(start) }
    var facts by remember { mutableStateOf<List<Lookup.Fact>>(emptyList()) }
    var clean by remember { mutableStateOf("") }
    var trouble by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun go() {
        if (busy) return
        keyboard?.hide()
        facts = emptyList()
        trouble = ""
        clean = ""
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when (kind) {
                        Kind.Phone -> Lookup.phone(text)?.let { clean = it.full; facts = it.facts } ?: run { trouble = say("Такого номера не бывает. Напиши его с кодом страны", "There is no such number. Write it with the code of the country") }
                        Kind.Mail -> Lookup.mail(text)?.let { mail -> clean = mail; facts = Lookup.gravatar(mail); if (facts.isEmpty()) trouble = say("Открытого профиля Gravatar нет", "There is no open Gravatar profile") } ?: run { trouble = say("Это не похоже на почту", "This does not look like a mail address") }
                        else -> Lookup.domain(text)?.let { site -> clean = site; facts = Lookup.site(site); if (facts.isEmpty()) trouble = say("В реестре про этот сайт ничего нет", "The register knows nothing about this site") } ?: run { trouble = say("Это не похоже на адрес сайта", "This does not look like the address of a site") }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                trouble = say("Не ответили. Проверь соединение и попробуй ещё раз", "No answer. Check the connection and try again")
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(Unit) { if (start.isNotEmpty()) go() }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            text, { text = it.take(120) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text(when (kind) { Kind.Phone -> "+7 912 345-67-89"; Kind.Mail -> "name@example.com"; else -> "example.com" }) }, leadingIcon = { Icon(icon(kind), null) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = when (kind) { Kind.Phone -> KeyboardType.Phone; Kind.Mail -> KeyboardType.Email; else -> KeyboardType.Uri }, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            trailingIcon = {
                Box(Modifier.padding(end = 6.dp).size(44.dp).press(Round, enabled = text.isNotBlank()) { go() }.background(accentBrush()), contentAlignment = Alignment.Center) {
                    if (busy) LoadingIndicator(Modifier.size(28.dp), colors.onPrimary) else Icon(Icons.Rounded.Search, say("Искать", "Search for it"), tint = colors.onPrimary)
                }
            },
        )
        Spacer(Modifier.height(16.dp))
        if (trouble.isNotEmpty()) Note(trouble)
        AnimatedVisibility(facts.isNotEmpty(), enter = expandVertically(spring(0.85f, 380f)) + fadeIn()) {
            Group { for (fact in facts) Line(fact.text, fact.title, onClick = { if (fact.url.isNotEmpty()) Links.open(fact.url) else { Links.copy(fact.text); Td.troubles.tryEmit(say("Скопировано", "Copied")) } }, arrow = fact.url.isNotEmpty()) }
        }
        if (clean.isNotEmpty()) Group(say("Дальше", "Next")) {
            if (kind == Kind.Phone) {
                Line(say("Найти в Telegram", "Find in Telegram"), say("Получится, если человек разрешил находить себя по номеру", "It works if the person allows to be found by the number"), Icons.Rounded.PersonSearch, onClick = {
                    Td.act {
                        val user = Td.call { TdApi.SearchUserByPhoneNumber(clean, false) } ?: throw TdError(0, say("В Telegram по этому номеру никого не видно", "Nobody is seen in Telegram under this number"))
                        Way.asked = Td.ask(TdApi.CreatePrivateChat(user.id, false)).id
                    }
                }, arrow = true)
                Line(say("Написать в WhatsApp", "Write in WhatsApp"), say("Без записи в контакты", "Without adding a contact"), Icons.Rounded.Chat, onClick = { Links.open(Lookup.whatsApp(clean)) }, arrow = true)
            }
            if (kind == Kind.Mail) clean.substringBefore('@').substringBefore('+').takeIf(Trace::fits)?.let { nick -> Line(say("Искать ник $nick", "Search for the nickname $nick"), say("Поиск по 900 сайтам", "A search on 900 sites"), Icons.Rounded.AlternateEmail, onClick = { toNick(nick) }, arrow = true) }
            Line(say("Искать в сети", "Search the web"), say("Откроется DuckDuckGo", "DuckDuckGo will open"), Icons.Rounded.TravelExplore, onClick = { Links.open(Lookup.web(clean)) }, arrow = true)
        }
        Note(when (kind) {
            Kind.Phone -> say("Страна и оператор определяются прямо на телефоне, номер никуда не уходит. Если номер перенесли, оператор уже другой. Чей это номер, отсюда узнать нельзя", "The country and the operator are found on the phone itself, the number goes nowhere. If the number was moved, the operator is another one by now. Whose number it is cannot be learned here")
            Kind.Mail -> say("Показываю только то, что человек сам открыл для всех в Gravatar. Слитые базы не проверяю", "I show only what the person has opened to everybody on Gravatar. Leaked data is not checked")
            else -> say("Дата регистрации помогает узнать поддельный магазин: такие сайты обычно совсем новые", "The date of registration helps to tell a fake shop: such sites are usually very new")
        })
        if (kind != Kind.Phone && !Gate.closed) Note(say("Сайты увидят твой IP-адрес. Чтобы скрыть его, включи Tor или свой сервер в разделе «Соединение»", "The sites will see your IP address. To hide it, turn on Tor or your own server under Connection"))
    }
}

/** Searching for a nickname on many sites, and the report about it. */
@Composable
private fun NickPart(start: String) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val live by Trace.now.collectAsStateWithLifecycle()
    val past by Trace.past.collectAsStateWithLifecycle()
    var nick by rememberSaveable { mutableStateOf(start) }
    var old by remember { mutableStateOf<Trace.Report?>(null) }
    LaunchedEffect(Unit) { Trace.load(context) }
    val report = old ?: live?.takeIf { start.isEmpty() || it.nick == nick || it.running }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null && report != null) Td.act {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(Trace.page(report).toByteArray()) }
            Td.troubles.tryEmit(say("Отчёт сохранён", "The report is saved"))
        }
    }
    fun go() {
        val clean = nick.trim().removePrefix("@")
        if (!Trace.fits(clean)) return
        nick = clean
        old = null
        keyboard?.hide()
        Trace.start(context, clean)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            nick, { nick = it.take(41) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text(say("Ник без @", "Nickname without @")) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
            trailingIcon = {
                val busy = live?.running == true
                Box(Modifier.padding(end = 6.dp).size(44.dp).press(Round) { if (busy) Trace.stop() else go() }.background(accentBrush()), contentAlignment = Alignment.Center) {
                    Icon(if (busy) Icons.Rounded.Stop else Icons.Rounded.Search, if (busy) say("Остановить", "Stop") else say("Искать", "Search for it"), tint = colors.onPrimary)
                }
            },
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp)) {
            if (report != null) {
                item("dial") { Dial(report) }
                for ((kind, hits) in report.hits.groupBy { it.kind }) {
                    item("kind$kind") { Text("${Trace.kind(kind)}  ${hits.size}", Modifier.animateItem().padding(start = 30.dp, top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = colors.primary) }
                    items(hits, { it.site + it.url }) { hit ->
                        Surface(Modifier.animateItem().fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).press(RoundedCornerShape(18.dp), onLong = { Links.copy(hit.url); Td.troubles.tryEmit(say("Скопировано", "Copied")) }) { Links.open(hit.url) }, RoundedCornerShape(18.dp), colors.surfaceContainer) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(40.dp).background(colors.secondaryContainer, Round), contentAlignment = Alignment.Center) { Text(initials(hit.site), color = colors.onSecondaryContainer, style = MaterialTheme.typography.labelLarge) }
                                Column(Modifier.padding(start = 14.dp)) {
                                    Text(hit.site, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(hit.url.removePrefix("https://").removePrefix("www."), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (!report.running && report.hits.isNotEmpty()) item("save") {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 16.dp).fillMaxWidth().height(56.dp).press(Round) { save.launch("${report.nick}.html") }.background(accentBrush()), contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FileDownload, null, tint = colors.onPrimary)
                            Text(say("Сохранить отчёт", "Save the report"), Modifier.padding(start = 12.dp), color = colors.onPrimary, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                item("warning") { Box(Modifier.padding(top = 18.dp)) { Note(Trace.warning()) } }
            } else {
                item("about") {
                    Column {
                        Note(say("Проверю публичные страницы 900 сайтов и покажу, где такой ник занят. Без номеров, адресов и слитых баз", "I will check public pages of 900 sites and show where the nickname is taken. No phone numbers, addresses or leaked data"))
                        if (!Gate.closed) Note(say("Сайты увидят твой IP-адрес. Чтобы скрыть его, включи Tor или свой сервер в разделе «Соединение»", "The sites will see your IP address. To hide it, turn on Tor or your own server under Connection"))
                    }
                }
                if (past.isNotEmpty()) item("past") {
                    Group(say("Прошлые отчёты", "Earlier reports")) {
                        for (one in past) Line(one.nick, "${Words.date((one.time / 1000).toInt())}, " + say("найдено: ${one.hits.size}", "found: ${one.hits.size}"), Icons.Rounded.History, onClick = { old = one; nick = one.nick }, arrow = true)
                    }
                    TextButton({ Trace.forget(context) }, Modifier.padding(horizontal = 16.dp)) { Text(say("Стереть отчёты", "Erase the reports"), color = colors.error) }
                }
            }
        }
    }
}

/** How far the search is: a ring that fills up, with a light that runs around while it goes on. */
@Composable
private fun Dial(report: Trace.Report) {
    val colors = MaterialTheme.colorScheme
    val part by animateFloatAsState(if (report.total == 0) 0f else report.done.toFloat() / report.total, spring(0.9f, 60f), label = "dial")
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            if (report.running && !Prefs.still) {
                val turn by rememberInfiniteTransition(label = "radar").animateFloat(0f, 360f, infiniteRepeatable(tween(1900, easing = LinearEasing), RepeatMode.Restart), label = "turn")
                Canvas(Modifier.size(132.dp)) { rotate(turn) { drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.7f to Color.Transparent, 1f to colors.primary.copy(alpha = 0.42f))) } }
            }
            val sweep = accentBrush()
            Canvas(Modifier.size(160.dp)) {
                val line = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                val edge = 5.dp.toPx()
                val inside = Size(size.width - 2 * edge, size.height - 2 * edge)
                drawArc(colors.surfaceContainerHighest, 0f, 360f, false, Offset(edge, edge), inside, style = line)
                if (part > 0f) drawArc(sweep, -90f, 360 * part, false, Offset(edge, edge), inside, style = line)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${report.hits.size}", style = MaterialTheme.typography.displayMedium)
                Text("${report.done} / ${report.total}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        Text(report.nick, Modifier.padding(top = 12.dp, start = 24.dp, end = 24.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        AnimatedVisibility(!report.running) { Text(Trace.summary(report), Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center) }
    }
}
