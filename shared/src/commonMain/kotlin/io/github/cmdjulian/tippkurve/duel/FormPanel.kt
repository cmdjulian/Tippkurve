package io.github.cmdjulian.tippkurve.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.ui.Hint

/** How both teams did in their latest matches. */
@Composable
internal fun FormPanel(match: MatchResult, loader: FormLoader) {
    val colors = MaterialTheme.colorScheme
    var loading by remember(match) { mutableStateOf(true) }
    var form by remember(match) { mutableStateOf<MatchForm?>(null) }
    LaunchedEffect(match) {
        form = loader.form(match)
        loading = false
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (match.score == null) "Aktuelle Form" else "Form vor dem Spiel",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        val found = form
        if (found == null) {
            Text(if (loading) "Wird geladen …" else "Zur Form gibt es gerade keine Daten.", color = colors.onSurfaceVariant)
        } else {
            TeamRow(match.home, found.home)
            TeamRow(match.away, found.away)
        }
    }
}

@Composable
private fun TeamRow(name: String, matches: List<FormMatch>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (matches.isEmpty()) {
                    "Keine Spiele bekannt"
                } else {
                    "${matches.sumOf(FormMatch::points)} Punkte · ${matches.sumOf(FormMatch::goals)}:${matches.sumOf(FormMatch::conceded)} Tore"
                },
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The latest match is on the right.
        matches.asReversed().forEach { Result(it) }
    }
}

@Composable
private fun Result(match: FormMatch) {
    val colors = MaterialTheme.colorScheme
    val (letter, color) = when (match.points) {
        3 -> "S" to MaterialTheme.extraColors.gain
        1 -> "U" to colors.onSurfaceVariant
        else -> "N" to MaterialTheme.extraColors.loss
    }
    val (_, month, day) = match.kickoff.toString().substringBefore('T').split('-')
    val place = if (match.atHome) "Heim" else "Auswärts"
    Hint("$place gegen ${match.opponent.trim()}, $day.$month. · ${match.competition}") {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(Modifier.size(28.dp).background(color, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Text(letter, color = colors.surface, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            }
            Text("${match.goals}:${match.conceded}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}
