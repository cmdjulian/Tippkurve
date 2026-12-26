package io.github.cmdjulian.tippkurve.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.BottomSheet
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import kotlin.time.Clock

private const val SHORT_LINES = 3
private val lineBreaks = Regex("""\s*\n\s*""")

/** Everything the user may have missed. A reminder leads to what was to be tipped, a long message unfolds. */
@Composable
internal fun InboxSheet(state: InboxState, onOpen: (InboxEntry) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val now = remember { germanTime(Clock.System.now()) }
    // Opening the list marks everything as seen, but what was new stays marked until it is closed.
    val seenBefore = remember { state.seenUntil }
    BottomSheet("Benachrichtigungen", "Erinnerungen und Nachrichten aus allen Runden", onDismiss) {
        val entries = state.entries
        when {
            entries == null -> item { Text("Wird geladen …", color = colors.onSurfaceVariant) }

            state.failed -> item {
                Text("Die Nachrichten von Kicktipp konnten nicht geladen werden.", Modifier.padding(bottom = 12.dp), color = colors.secondary)
            }

            entries.isEmpty() -> item { Text("Bisher gibt es nichts Neues.", color = colors.onSurfaceVariant) }
        }
        entries.orEmpty().groupBy { dayTitle(it.time, now) }.forEach { (day, onDay) ->
            item(key = day) {
                Text(day, Modifier.padding(top = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(onDay, key = InboxEntry::id) { EntryCard(it, isNew = it.time > seenBefore, onOpen) }
        }
    }
}

@Composable
private fun EntryCard(entry: InboxEntry, isNew: Boolean, onOpen: (InboxEntry) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var isOpen by remember { mutableStateOf(false) }
    var isCut by remember { mutableStateOf(false) }
    val isReminder = entry.topic != null
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .clickable(enabled = isReminder || isCut || isOpen, onClickLabel = if (isReminder) "Tipps öffnen" else "Ganz lesen") {
                if (isReminder) onOpen(entry) else isOpen = !isOpen
            }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppIconImage(if (isReminder) AppIcon.Tips else AppIcon.Chat, if (isNew) colors.primary else colors.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.title, Modifier.weight(1f), fontWeight = if (isNew) FontWeight.Black else FontWeight.Bold)
                if (isNew) Box(Modifier.size(8.dp).background(colors.primary, CircleShape).semantics { contentDescription = "Neu" })
                Text(entry.time.toString().substring(11, 16), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Text(entry.communityName, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(
                // Empty lines would use up the little room.
                if (isOpen) entry.text else entry.text.replace(lineBreaks, " "),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (isOpen) Int.MAX_VALUE else SHORT_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!isOpen) isCut = it.hasVisualOverflow || lineBreaks.containsMatchIn(entry.text) },
            )
        }
    }
}
