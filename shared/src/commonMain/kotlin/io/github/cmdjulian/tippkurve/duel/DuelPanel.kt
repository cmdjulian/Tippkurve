package io.github.cmdjulian.tippkurve.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.home.HomeState
import io.github.cmdjulian.tippkurve.home.pointsText
import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.ui.ChevronButton
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import kotlinx.coroutines.CancellationException

private const val SHORT_LIST = 5

/** Earlier matches of the two teams, with what the user predicted and earned back then. */
@Composable
internal fun DuelPanel(state: HomeState, match: MatchResult, loader: DuelLoader, tipLoader: DuelTips) {
    val colors = MaterialTheme.colorScheme
    var loading by remember(match) { mutableStateOf(true) }
    var history by remember(match) { mutableStateOf<DuelHistory?>(null) }
    var showAll by remember(match) { mutableStateOf(false) }
    val tips = remember(match) { mutableStateMapOf<Duel, RankedTip>() }
    LaunchedEffect(match) {
        val loaded = loader.history(match)
        history = loaded
        loading = false
        loaded?.duels?.take(SHORT_LIST)?.forEach { duel ->
            try {
                tipLoader.tip(state, match, loaded, duel)?.let { tips[duel] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The result is still worth showing without the tip.
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Direkte Duelle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val found = history
        if (found == null || found.duels.isEmpty()) {
            Text(
                when {
                    loading -> "Wird geladen …"
                    found == null -> "Frühere Spiele sind gerade nicht verfügbar."
                    else -> "Zwischen diesen Teams ist kein früheres Spiel bekannt."
                },
                color = colors.onSurfaceVariant,
            )
        } else {
            Balance(found)
            found.duels.take(if (showAll) found.duels.size else SHORT_LIST).forEach { DuelLine(match, found, it, tips[it]) }
            if (found.duels.size > SHORT_LIST) {
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${if (showAll) found.duels.size else SHORT_LIST} von ${found.duels.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    ChevronButton(
                        if (showAll) ChevronDirection.Up else ChevronDirection.Down,
                        if (showAll) "Weniger zeigen" else "Alle ${found.duels.size} Spiele zeigen",
                        onClick = { showAll = !showAll },
                    )
                }
            }
        }
    }
}

/** From the view of the home team on the left, like the title above. */
@Composable
private fun Balance(history: DuelHistory) {
    val colors = MaterialTheme.colorScheme
    val parts = listOf(
        history.wins to colors.primaryContainer,
        history.draws to colors.onSurfaceVariant.copy(alpha = 0.4f),
        history.losses to colors.secondary,
    )
    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (count, color) ->
            if (count > 0) Box(Modifier.weight(count.toFloat()).height(8.dp).background(color))
        }
    }
    val style = MaterialTheme.typography.labelMedium
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(wins(history.wins), Modifier.weight(1f), style = style)
        Text("${history.draws} Remis", style = style, color = colors.onSurfaceVariant)
        Text(wins(history.losses), Modifier.weight(1f), style = style, textAlign = TextAlign.End)
    }
}

private fun wins(count: Int) = if (count == 1) "1 Sieg" else "$count Siege"

@Composable
private fun DuelLine(match: MatchResult, history: DuelHistory, duel: Duel, tip: RankedTip?) {
    val colors = MaterialTheme.colorScheme
    val (home, away) = if (history.isSameGround(duel)) match.home to match.away else match.away to match.home
    val (year, month, day) = duel.kickoff.toString().substringBefore('T').split('-')
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surface).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.labelMedium
            Text("$day.$month.$year · ${duel.competition}", style = style, color = colors.onSurfaceVariant)
            if (tip != null) {
                Text(
                    tip.tip?.let { "Dein Tipp $it · ${pointsText(tip.points)}" } ?: "Nicht getippt",
                    style = style,
                    color = if (tip.points > 0) colors.secondary else colors.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val homeWon = duel.score.home > duel.score.away
            val awayWon = duel.score.away > duel.score.home
            Team(home, homeWon, TextAlign.Start, Modifier.weight(1f))
            Text(
                "${duel.score} ${duel.decision.label}".trim(),
                Modifier.padding(horizontal = 8.dp),
                fontWeight = FontWeight.Black,
            )
            Team(away, awayWon, TextAlign.End, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Team(name: String, won: Boolean, align: TextAlign, modifier: Modifier) {
    Text(
        name,
        modifier,
        fontWeight = if (won) FontWeight.Bold else FontWeight.Normal,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
    )
}
