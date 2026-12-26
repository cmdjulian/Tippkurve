package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.rememberKeyboardListState
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.time.Instant

/** One chat with everything that can be done in it. [onBack] is null while the list is next to it. */
@Composable
internal fun ChatThreadPanel(chat: OpenChat, viewModel: ChatViewModel, now: Instant, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxHeight()) {
        Header(chat, onBack) { viewModel.switchMute() }
        val content = chat.content
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                content == null && chat.error != null -> Message(chat.error, action = "Erneut versuchen") { viewModel.loadChat() }

                content == null -> Message("Nachrichten werden geladen …")

                content.lines.isEmpty() -> Message(if (content.form == null) "Hier steht noch nichts." else "Noch keine Nachrichten. Schreib die erste!")

                // Every chat starts at its latest message.
                else -> key(chat.ref.query) { Lines(content, now) }
            }
        }
        if (content?.form != null) {
            // The words that were typed must never end up in another chat.
            key(chat.ref.query) {
                ChatInput(
                    draft = viewModel.draft(chat.ref),
                    isSending = chat.isSending,
                    failure = chat.failure,
                    autoFocus = shortcutPrefix != null,
                    onType = { viewModel.saveDraft(chat.ref) },
                    onSend = { viewModel.send() },
                )
            }
        } else if (content != null) {
            Text(
                chat.failure ?: "Hier kannst du nur lesen.",
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (chat.failure != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Header(chat: OpenChat, onBack: (() -> Unit)?, onSwitchMute: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) ActionIcon(AppIcon.Back, "Alle Chats", color = colors.onSurface, onClick = onBack)
        Column(Modifier.weight(1f)) {
            Text(
                chat.content?.title?.ifEmpty { null } ?: chat.ref.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (chat.content != null && chat.error != null) {
                Text("Nicht aktuell: ${chat.error}", style = MaterialTheme.typography.bodySmall, color = colors.secondary)
            }
        }
        chat.content?.mute?.let { mute ->
            ActionIcon(
                if (mute.isMuted) AppIcon.BellOff else AppIcon.Bell,
                mute.text.ifEmpty { if (mute.isMuted) "Stummschaltung aufheben" else "Stummschalten" },
                color = if (mute.isMuted) colors.primary else colors.onSurfaceVariant,
                enabled = !chat.isMuting && !chat.isSending,
                onClick = onSwitchMute,
            )
        }
    }
}

@Composable
private fun Lines(content: ChatContent, now: Instant) {
    val list = rememberKeyboardListState()
    val scope = rememberCoroutineScope()
    val rows = remember(content.lines, now) { chatRows(content.lines, now) }
    var latest by remember { mutableLongStateOf(content.lastMessage) }
    LaunchedEffect(content.lastMessage) {
        if (content.lastMessage == latest) return@LaunchedEffect
        // The list holds on to what was at the bottom before, so that nothing jumps while the user reads older messages.
        val added = rows.indexOfFirst { it.key == "$latest" }.coerceAtLeast(0)
        val wasAtEnd = list.firstVisibleItemIndex <= added && list.firstVisibleItemScrollOffset < NEAR_END
        latest = content.lastMessage
        if (wasAtEnd || content.lines.first().isOwn) list.animateScrollToItem(0)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bubbleWidth = minOf(maxWidth * 0.82f, 560.dp)
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = cardSpacing, vertical = 8.dp),
        ) {
            items(rows, key = ChatRow::key, contentType = { it::class }) { row ->
                when (row) {
                    is ChatRow.Day -> DayMark(row.title)
                    is ChatRow.Message -> Bubble(row, isOwn = row.line.isOwn && !content.isLog, bubbleWidth)
                }
            }
            if (content.hasOlder) {
                item(key = "older") {
                    Text(
                        "Ältere Nachrichten gibt es nur auf der Seite von Kicktipp.",
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val isAway by remember { derivedStateOf { list.firstVisibleItemIndex > 1 } }
        if (isAway) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(cardSpacing)
                    .clip(CircleShape)
                    .background(MaterialTheme.extraColors.menu)
                    .border(1.dp, MaterialTheme.extraColors.cardBorder, CircleShape),
            ) {
                ActionIcon(AppIcon.Down, "Zur neuesten Nachricht") { scope.launch { list.animateScrollToItem(0) } }
            }
        }
    }
}

@Composable
private fun DayMark(title: String) {
    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Text(
            title,
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.extraColors.cardBorder, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Bubble(row: ChatRow.Message, isOwn: Boolean, maxWidth: Dp) {
    val colors = MaterialTheme.colorScheme
    val line = row.line
    val text = if (isOwn) colors.onPrimaryContainer else colors.onSurface
    val faded = if (isOwn) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant
    // Only the first one points to its writer.
    val corner = if (row.isFirst) 4.dp else 16.dp
    val shape = RoundedCornerShape(if (isOwn) 16.dp else corner, if (isOwn) corner else 16.dp, 16.dp, 16.dp)
    Row(Modifier.fillMaxWidth().padding(top = if (row.isFirst) 10.dp else 3.dp)) {
        if (isOwn) Spacer(Modifier.weight(1f))
        Column(
            Modifier
                .widthIn(max = maxWidth)
                .clip(shape)
                .background(if (isOwn) colors.primaryContainer else colors.surfaceVariant)
                .then(if (isOwn) Modifier else Modifier.border(1.dp, MaterialTheme.extraColors.cardBorder, shape))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (row.isFirst && !isOwn) {
                Text(line.sender, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primary)
            }
            // The time follows the last line if there is room, and never makes a short message higher.
            TextWithTime(line, text, faded)
        }
    }
}

@Composable
private fun TextWithTime(line: ChatLine, color: Color, faded: Color) {
    var lastLine by remember { mutableStateOf<TextLayoutResult?>(null) }
    Layout(
        content = {
            Text(line.text, style = MaterialTheme.typography.bodyLarge, color = color, onTextLayout = { lastLine = it })
            Text(line.time, style = MaterialTheme.typography.labelSmall, color = faded)
        },
    ) { (message, clock), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val text = message.measure(loose)
        val time = clock.measure(loose)
        val end = Snapshot.withoutReadObservation { lastLine }?.let { ceil(it.getLineRight(it.lineCount - 1)).toInt() } ?: text.width
        val together = end + 10.dp.roundToPx() + time.width
        val fits = together <= constraints.maxWidth
        val width = maxOf(text.width, if (fits) together else time.width)
        val height = text.height + if (fits) 0 else time.height
        layout(width, height) {
            text.place(0, 0)
            time.place(width - time.width, height - time.height)
        }
    }
}

private const val NEAR_END = 120
