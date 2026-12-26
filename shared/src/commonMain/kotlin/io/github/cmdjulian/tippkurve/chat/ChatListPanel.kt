package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CountBadge
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.isLog
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import kotlin.time.Instant

@Composable
internal fun ChatListPanel(state: ChatsState, chats: List<Chat>, now: Instant, list: LazyListState, onNew: () -> Unit, onOpen: (ChatRef) -> Unit) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = cardSpacing, end = cardSpacing, bottom = cardSpacing),
        verticalArrangement = Arrangement.spacedBy(cardSpacing),
    ) {
        item(key = "new") {
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val unread = state.unread.values.sum()
                Text(
                    when (unread) {
                        0 -> "Alles gelesen"
                        1 -> "1 neue Nachricht"
                        else -> "$unread neue Nachrichten"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (unread > 0) colors.primary else colors.onSurfaceVariant,
                )
                ActionIcon(AppIcon.Add, "Neuer Chat", onClick = onNew)
            }
        }
        state.error?.let { error -> item(key = "error") { Text(error, Modifier.padding(horizontal = 4.dp), color = colors.secondary) } }
        if (chats.isEmpty()) item(key = "empty") { Text("In dieser Runde gibt es noch keine Chats.", Modifier.padding(horizontal = 4.dp)) }
        items(chats, key = Chat::id) { chat ->
            ChatCard(
                chat = chat,
                now = now,
                unread = state.unread[chat.id] ?: 0,
                isMuted = chat.id in state.muted,
                isOpen = state.open?.ref?.chatId == chat.id,
            ) { onOpen(ChatRef(chat.title, chat.id)) }
        }
    }
}

@Composable
private fun ChatCard(chat: Chat, now: Instant, unread: Int, isMuted: Boolean, isOpen: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceVariant)
            .border(if (isOpen) 2.dp else 1.dp, if (isOpen) colors.primary else MaterialTheme.extraColors.cardBorder, shape)
            .clickable(onClickLabel = "Chat öffnen", onClick = onClick)
            .semantics { selected = isOpen }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
            AppIconImage(if (chat.isLog) AppIcon.Shield else AppIcon.Chat, if (unread > 0) colors.primary else colors.onSurfaceVariant, size = 19.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    chat.title,
                    Modifier.weight(1f),
                    fontWeight = if (unread > 0) FontWeight.Black else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isMuted) AppIconImage(AppIcon.BellOff, colors.onSurfaceVariant, Modifier.semantics { contentDescription = "Stummgeschaltet" }, size = 14.dp)
                Text(
                    shortDay(chat.date, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (unread > 0) colors.primary else colors.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (chat.date.isEmpty()) "Noch keine Nachrichten" else chat.preview,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread > 0) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (unread > 0) CountBadge(unread, Modifier.semantics { contentDescription = "$unread neu" })
            }
        }
    }
}
