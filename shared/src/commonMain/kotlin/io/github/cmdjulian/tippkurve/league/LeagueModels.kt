package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.TipRule

internal data class Fixture(
    val match: MatchResult,
    /** Until when the match can be tipped. Null if that is the kick-off. */
    val deadline: String?,
    /** What Kicktipp adds to the result, such as "n.V.". */
    val resultNote: String,
    /** Such as "2 - 4 Punkte". */
    val rule: String,
    /** Such as "Gruppe A" in a tournament. */
    val stage: String,
) {
    val isLive: Boolean get() = match.score != null && !match.finished
}

/** All matches of one matchday. [overview] has them as well, but no ranking. */
internal data class FixtureDay(
    val overview: MatchdayOverview,
    val fixtures: List<Fixture>,
    /** Kicktipp's own links always name the season. */
    val seasonId: String?,
) {
    val matchday: Int get() = overview.matchday
    val isFinished: Boolean get() = fixtures.isNotEmpty() && fixtures.all { it.match.finished }

    /** Another matchday of the same season, about which only the name is known. */
    fun emptyOverview(matchday: Int, label: String): MatchdayOverview = overview.copy(matchday = matchday, label = label, matches = emptyList())
}

/** A choice that Kicktipp offers for the tables, such as a competition or only the home matches. */
internal data class TableLink(val label: String, val path: String, val isOpen: Boolean)

/** [title] is what Kicktipp prints in the head of its table. */
internal enum class TableColumn(val title: String, val shortTitle: String, val description: String, val isMinor: Boolean = false) {
    Played("Sp", "Sp", "Spiele"),
    Won("g", "S", "Siege", isMinor = true),
    Drawn("u", "U", "Unentschieden", isMinor = true),
    Lost("v", "N", "Niederlagen", isMinor = true),
    Goals("Tore", "Tore", "Tore und Gegentore"),
    Difference("Diff", "Diff", "Tordifferenz"),
    Points("Pkt", "Pkt", "Punkte"),
}

internal data class TeamRow(val position: String, val team: String, val values: Map<TableColumn, String>)

/** [title] is empty if there is only one table, and names the group in a tournament. */
internal data class TeamTable(val title: String, val columns: List<TableColumn>, val rows: List<TeamRow>)

internal data class LeagueTables(val competitions: List<TableLink>, val options: List<TableLink>, val tables: List<TeamTable>)

internal data class RulePart(val text: String, val isBold: Boolean = false)

internal sealed interface RuleBlock {
    data class Paragraph(val parts: List<RulePart>, val isListItem: Boolean = false) : RuleBlock

    data class Table(val header: List<String>, val rows: List<List<String>>) : RuleBlock
}

/** One heading of the rules page with everything below it. */
internal data class RuleSection(
    val title: String,
    val blocks: List<RuleBlock>,
    /** Set if the section tells how tips for matches are scored. */
    val tipRule: TipRule? = null,
    /** The page on which Kicktipp explains the rule with examples. */
    val explanationPath: String? = null,
) {
    /** "Punkteregel" of "Punkteregel: 2 - 4 Punkte", and empty for headings without a kind. */
    val kind: String get() = title.substringBefore(": ", "")
    val name: String get() = title.substringAfter(": ")
}
