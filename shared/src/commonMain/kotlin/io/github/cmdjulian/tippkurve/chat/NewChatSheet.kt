package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.BottomSheet
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage

/** Nothing is sent by choosing somebody, only by writing the first message. */
@Composable
internal fun NewChatSheet(state: ChatsState, onOpen: (ChatRef) -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    BottomSheet("Neuer Chat", "Wem möchtest du schreiben?", onDismiss) {
        val contacts = state.contacts
        when {
            contacts == null && state.contactsError != null -> item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.contactsError, Modifier.weight(1f), color = colors.secondary)
                    ActionIcon(AppIcon.Refresh, "Erneut versuchen", onClick = onRetry)
                }
            }

            contacts == null -> item { Text("Wird geladen …", color = colors.onSurfaceVariant) }

            contacts.members.isEmpty() -> item { Text("In dieser Runde kannst du niemandem direkt schreiben.", color = colors.onSurfaceVariant) }
        }
        items(contacts?.members.orEmpty(), key = { it.memberId.orEmpty() }) { member ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .clickable(onClickLabel = "Chat öffnen") { onOpen(member) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIconImage(AppIcon.Person, colors.onSurfaceVariant)
                Text(member.title, Modifier.weight(1f), fontWeight = FontWeight.Bold)
            }
        }
        if (contacts?.isComplete == false) {
            item { Text("In großen Runden zeigt Kicktipp hier nicht alle Mitglieder.", color = colors.onSurfaceVariant) }
        }
    }
}
