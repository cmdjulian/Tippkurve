package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.Autostart
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.ui.AppDialog
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.PositionMark
import io.github.cmdjulian.tippkurve.ui.ThemeChoices
import io.github.cmdjulian.tippkurve.ui.isShortcut

@Composable
internal fun SettingsDialog(
    state: HomeState,
    /** Null if the app cannot show any. */
    remindersOn: Boolean?,
    onSwitchReminders: (Boolean) -> Unit,
    chatsOn: Boolean,
    onSwitchChats: (Boolean) -> Unit,
    /** Null where the app cannot start by itself. */
    autostart: Autostart?,
    onChangeName: () -> Unit,
    onLogout: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog("Einstellungen", maxWidth = 460.dp, onDismiss, closesWith = { it.isShortcut && it.key == Key.Comma }) {
        Setting("Design") { ThemeChoices() }
        if (remindersOn != null) {
            Setting("Erinnerung an fehlende Tipps") { Switch(remindersOn, onSwitchReminders, colors = brandSwitchColors()) }
            Setting("Neue Chatnachrichten") { Switch(chatsOn, onSwitchChats, colors = brandSwitchColors()) }
        }
        if (autostart != null) {
            Setting("Beim Anmelden starten", "Läuft auch ohne Fenster weiter") { Switch(autostart.isOn, autostart::switch, colors = brandSwitchColors()) }
            if (autostart.failed) {
                Text(
                    "Das System hat die Änderung abgelehnt. Prüfe die Anmeldeobjekte in den Systemeinstellungen.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Setting("Dein Name") {
            LinkButton(state.standing?.name ?: state.participant?.name ?: "Auswählen", AppIcon.Person, "Anderen Namen wählen", onChangeName)
        }
        Setting("Kicktipp-Konto") { LinkButton("Abmelden", AppIcon.Logout, "Abmelden", onLogout) }
    }
}

@Composable
private fun brandSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
    checkedThumbColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

@Composable
private fun LinkButton(text: String, icon: AppIcon, action: String, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    TextButton(onClick, Modifier.semantics { onClick(label = action, action = null) }) {
        Text(text, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        AppIconImage(icon, color, size = 18.dp)
    }
}

@Composable
private fun Setting(title: String, note: String? = null, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(end = 16.dp)) {
            Text(title)
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { content() }
    }
}

/** Asks once who the user is, if Kicktipp's pages do not tell. */
@Composable
internal fun NameDialog(ranking: List<RankingRow>, onSelect: (RankingRow) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppDialog("Wer bist du?", maxWidth = 420.dp, onDismiss) {
        Text("Wähle deinen Namen in dieser Runde, damit die App deine Tipps und Punkte zeigen kann.", color = colors.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ranking.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .clickable { onSelect(row) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PositionMark(row.position, colors.onSurfaceVariant)
                    Text(row.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${row.totalPoints}", color = colors.onSurfaceVariant)
                }
            }
        }
    }
}
