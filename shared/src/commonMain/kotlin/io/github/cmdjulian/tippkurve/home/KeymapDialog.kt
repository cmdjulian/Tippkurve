package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.ui.AppDialog
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix

private class KeyGroup(val title: String, vararg val entries: Pair<String, List<String>>)

/** [prefix] is the name of the shortcut key, see [shortcutPrefix]. */
private fun keymap(prefix: String): List<List<KeyGroup>> = listOf(
    listOf(
        KeyGroup(
            "Seiten",
            "Tipps" to listOf("${prefix}1"),
            "Bonus" to listOf("${prefix}2"),
            "Tabelle" to listOf("${prefix}3"),
            "Analytics" to listOf("${prefix}4"),
            "Liga" to listOf("${prefix}5"),
            "Chats" to listOf("${prefix}6"),
            "Spielleiter" to listOf("${prefix}7"),
            "Zurück" to listOf("Esc"),
        ),
        KeyGroup(
            "Spieltag",
            "Voriger, nächster" to listOf("$prefix←", "$prefix→"),
            "Direkt auswählen" to listOf("${prefix}G"),
        ),
        KeyGroup(
            "Liga",
            "Spielplan, Tabelle, Regeln" to listOf("1", "2", "3"),
        ),
        KeyGroup(
            "Punktekurve",
            "Ansicht wechseln" to listOf("${prefix}1", "${prefix}2", "${prefix}3"),
            "Zoomen" to listOf("+", "−"),
            "Ganze Kurve" to listOf("0"),
        ),
        KeyGroup(
            "Geöffnetes Spiel",
            "Voriges, nächstes" to listOf("←", "→"),
            "Schließen" to listOf("Esc"),
        ),
    ),
    listOf(
        KeyGroup(
            "Tippen",
            "Nächstes Feld" to listOf("Tab"),
            "Sofort speichern" to listOf("Enter", "${prefix}S"),
            "Feld verlassen" to listOf("Esc"),
        ),
        KeyGroup(
            "Chat",
            "Senden" to listOf("Enter"),
            "Neue Zeile" to listOf("⇧Enter"),
        ),
        KeyGroup(
            "Bewegen",
            "Auswählen" to listOf("←", "↑", "↓", "→"),
            "Öffnen" to listOf("Enter"),
            "Blättern" to listOf("Bild ↑", "Bild ↓"),
            "Anfang, Ende" to listOf("Pos1", "Ende"),
        ),
        KeyGroup(
            "App",
            "Menü" to listOf("${prefix}B"),
            "Aktualisieren" to listOf("${prefix}R", "F5"),
            "Benachrichtigungen" to listOf("${prefix}I"),
            "Neue Runde" to listOf("${prefix}N"),
            "Einstellungen" to listOf("$prefix,"),
            "Diese Übersicht" to listOf("${prefix}K", "F1"),
        ),
    ),
)

/** All shortcuts at a glance. */
@Composable
internal fun KeymapDialog(onDismiss: () -> Unit) {
    val columns = remember { keymap(shortcutPrefix.orEmpty()) }
    AppDialog("Tastenkürzel", maxWidth = 720.dp, onDismiss, closesWith = { it.key == Key.F1 || (it.isShortcut && it.key == Key.K) }) {
        BoxWithConstraints {
            if (maxWidth >= 560.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) { columns.forEach { KeyColumn(it, Modifier.weight(1f)) } }
            } else {
                KeyColumn(columns.flatten())
            }
        }
    }
}

@Composable
private fun KeyColumn(groups: List<KeyGroup>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    group.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                group.entries.forEach { (action, keys) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(action, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        keys.forEach { KeyCap(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyCap(label: String) {
    val shape = RoundedCornerShape(7.dp)
    Text(
        label,
        Modifier
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.extraColors.cardBorder, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}
