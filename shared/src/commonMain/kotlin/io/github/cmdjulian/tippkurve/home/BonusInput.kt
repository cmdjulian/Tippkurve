package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.kicktipp.BonusChoice
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.save.SaveStatus
import io.github.cmdjulian.tippkurve.save.SaveStatusLine
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.Menu

private const val OPEN_ANSWER = "Nicht getippt"

/** One menu for every answer to a bonus question. [draft] contains what differs from the stored answers, by field. */
@Composable
internal fun BonusInput(
    tip: OwnBonusTip,
    draft: Map<String, String?>,
    status: SaveStatus?,
    onChange: (field: String, value: String?) -> Unit,
    onSave: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val choices = tip.choices.map { if (it.field in draft) it.copy(selected = draft[it.field]) else it }
    val missing = choices.count { it.selected == null }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { choice ->
            // The same team twice would waste an answer.
            val taken = choices.filter { it !== choice }.mapNotNull(BonusChoice::answer)
            AnswerPicker(choice, taken) { onChange(choice.field, it) }
        }
        SaveStatusLine(status, isDeletion = missing == choices.size, onRetry = onSave) {
            Text(
                when {
                    missing == 0 -> "Dein Tipp"
                    choices.size == 1 -> "Noch nicht getippt"
                    else -> "Noch $missing von ${choices.size} Antworten offen"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (missing > 0) colors.primary else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AnswerPicker(choice: BonusChoice, taken: List<String>, onSelect: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, if (choice.selected == null) colors.primary else colors.onSurfaceVariant, shape)
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                choice.answer ?: OPEN_ANSWER,
                Modifier.weight(1f),
                color = if (choice.selected == null) colors.onSurfaceVariant else colors.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Chevron(ChevronDirection.Down, colors.primary, size = 14.dp)
        }
        Menu(expanded, onDismiss = { expanded = false }) {
            fun select(value: String?) {
                expanded = false
                if (value != choice.selected) onSelect(value)
            }
            DropdownMenuItem(text = { Text(OPEN_ANSWER, color = colors.onSurfaceVariant) }, onClick = { select(null) })
            choice.options.filter { it.text !in taken }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.text, fontWeight = if (option.value == choice.selected) FontWeight.Black else null) },
                    onClick = { select(option.value) },
                )
            }
        }
    }
}
