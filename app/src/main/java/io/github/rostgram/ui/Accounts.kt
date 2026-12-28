package io.github.rostgram.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.rostgram.core.Face
import io.github.rostgram.core.Line as Account
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.say

/** The photo of an account that may not be on the screen: its file is known, not its number. */
@Composable
fun FaceAvatar(face: Face?, size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(leaf())) {
    Avatar(face?.name.orEmpty(), 0, null, face?.color ?: 0, size)
    face?.photo?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

private fun change(line: Account) {
    Way.home()
    Td.use(line)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(close: () -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        AccountList(close)
    }
}

@Composable
fun AccountList(close: () -> Unit) = Column(Modifier.navigationBarsPadding().padding(bottom = 10.dp)) {
    val lines by Td.accounts.collectAsStateWithLifecycle()
    val slot by Td.slot.collectAsStateWithLifecycle()
    Group {
        lines.forEach { line -> AccountLine(line, line.slot == slot) { close(); if (line.slot != slot) change(line) } }
        if (lines.size < Td.MOST) Line(say("Добавить аккаунт", "Add account"), icon = Icons.Rounded.Add, onClick = {
            close()
            Way.home()
            Td.add()
        })
    }
    Group {
        Toggle(say("Режим призрака", "Ghost mode"), icon = Icons.Rounded.VisibilityOff, on = Prefs.ghost) { Prefs.ghost = it }
        Line(say("Настройки", "Settings"), icon = Icons.Rounded.Settings, onClick = { close(); Way.go(Place.Settings) }, arrow = true)
    }
}

@Composable
private fun AccountLine(line: Account, chosen: Boolean, onClick: () -> Unit) {
    val face by line.face.collectAsStateWithLifecycle()
    val unread by line.unread.collectAsStateWithLifecycle()
    val auth by line.auth.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = if (chosen) colors.primaryContainer else colors.surfaceContainer, contentColor = if (chosen) colors.onPrimaryContainer else colors.onSurface) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            FaceAvatar(face, 46.dp, if (chosen) Modifier.border(2.dp, colors.primary, Round).padding(4.dp) else Modifier)
            Text(
                face?.name?.ifEmpty { null } ?: if (auth is org.drinkless.tdlib.TdApi.AuthorizationStateReady || auth == null) say("Открываю", "Opening") else say("Вход не закончен", "Not signed in yet"),
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (chosen) Icon(Icons.Rounded.CheckCircle, say("Открыт сейчас", "Open now"), tint = colors.primary)
            else if (unread > 0) Count(unread, false)
        }
    }
}
