package io.github.cmdjulian.tippkurve.league

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.BottomSheet
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection

/** Everything Kicktipp says about the rules of the group, with a card for each of them. */
@Composable
internal fun RulesPanel(rules: List<RuleSection>, onExplain: (RuleSection) -> Unit) {
    if (rules.isEmpty()) return Message("Für diese Tipprunde hat Kicktipp keine Regeln.")
    CardGrid(maxColumns = 2, fillLastRow = true) {
        rules.forEach { rule ->
            // Tables are easier to read with some room.
            if (rule.blocks.any { it is RuleBlock.Table }) fullLine { RulePanel(rule, onExplain) } else item { RulePanel(rule, onExplain) }
        }
    }
}

@Composable
private fun RulePanel(rule: RuleSection, onExplain: (RuleSection) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Panel {
        Column {
            if (rule.kind.isNotEmpty()) {
                Text(rule.kind, style = MaterialTheme.typography.labelMedium, color = colors.primary, fontWeight = FontWeight.Bold)
            }
            if (rule.name.isNotEmpty()) Text(rule.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
        }
        rule.blocks.forEach { RuleBlockContent(it) }
        rule.tipRule?.let { ExampleList(it) }
        if (rule.explanationPath != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onExplain(rule) }
                    .heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Erklärung und Beispiele", Modifier.weight(1f), color = colors.primary, fontWeight = FontWeight.Bold)
                Chevron(ChevronDirection.Right, colors.primary)
            }
        }
    }
}

@Composable
private fun RuleBlockContent(block: RuleBlock) {
    when (block) {
        is RuleBlock.Paragraph -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (block.isListItem) Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black)
            Text(
                buildAnnotatedString {
                    block.parts.forEach { part ->
                        if (part.isBold) withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append(part.text) } else append(part.text)
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        is RuleBlock.Table -> RuleTable(block)
    }
}

@Composable
private fun RuleTable(table: RuleBlock.Table) {
    val colors = MaterialTheme.colorScheme
    val columns = maxOf(table.header.size, table.rows.maxOfOrNull { it.size } ?: 0)

    @Composable
    fun Line(cells: List<String>, isHeader: Boolean) {
        Row(Modifier.fillMaxWidth().padding(vertical = if (isHeader) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(columns) { index ->
                val text = cells.getOrNull(index).orEmpty()
                val isNumber = !isHeader && text.toIntOrNull() != null
                Text(
                    if (text == "-") "–" else text,
                    Modifier.weight(if (index == 0) 1.6f else 1f),
                    color = if (isHeader || text == "-") colors.onSurfaceVariant else colors.onSurface,
                    style = when {
                        isHeader -> MaterialTheme.typography.labelMedium
                        isNumber && index > 0 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.bodyMedium
                    },
                    fontWeight = when {
                        isHeader -> FontWeight.Medium
                        isNumber -> FontWeight.Black
                        else -> FontWeight.Bold
                    },
                    textAlign = if (index == 0) TextAlign.Start else TextAlign.Center,
                )
            }
        }
    }
    Column {
        if (table.header.any(String::isNotEmpty)) Line(table.header, isHeader = true)
        table.rows.forEachIndexed { index, row ->
            if (index > 0 || table.header.isNotEmpty()) HorizontalDivider(color = MaterialTheme.extraColors.cardBorder)
            Line(row, isHeader = false)
        }
    }
}

/** What the numbers in the table mean for real tips. */
@Composable
private fun ExampleList(rule: TipRule) {
    val colors = MaterialTheme.colorScheme
    rule.examples().forEach { (result, examples) ->
        HorizontalDivider(color = MaterialTheme.extraColors.cardBorder)
        Text("Beispiel: Das Spiel endet $result", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        examples.forEach { example ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${example.tip}", Modifier.width(44.dp), fontWeight = FontWeight.Black, style = MaterialTheme.typography.bodyMedium)
                Text(example.reason, Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (example.points > 0) "+${example.points}" else "0",
                    color = if (example.points > 0) colors.secondary else colors.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Kicktipp's own page about a rule. */
@Composable
internal fun RuleExplanationSheet(explanation: RuleExplanation, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Kicktipp explains all rules of the same kind with the same numbers, which are not those of the group.
    val hasOwnNumbers = explanation.rule.blocks.any { it is RuleBlock.Table }
    val subtitle = if (hasOwnNumbers) "Allgemeine Erklärung mit Beispielwerten. In deiner Runde gelten die Punkte aus den Regeln." else "Allgemeine Erklärung"
    BottomSheet(explanation.rule.name, subtitle, onDismiss) {
        val sections = explanation.sections
        when {
            explanation.error != null -> item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(explanation.error, Modifier.weight(1f), color = colors.secondary)
                    ActionIcon(AppIcon.Refresh, "Erneut versuchen", onClick = onRetry)
                }
            }

            sections == null -> item { Text("Wird geladen …", color = colors.onSurfaceVariant) }

            sections.isEmpty() -> item { Text("Kicktipp erklärt diese Regel nicht weiter.", color = colors.onSurfaceVariant) }

            else -> sections.forEach { section ->
                item {
                    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (section.title.isNotEmpty()) Text(section.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        section.blocks.forEach { RuleBlockContent(it) }
                    }
                }
            }
        }
    }
}
