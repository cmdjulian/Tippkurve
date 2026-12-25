package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow

/**
 * Kicktipp does not mark the user in the ranking. The title of the user's own tip form names them, and if that
 * does not help, only one participant may have made exactly the same visible tips.
 */
internal fun findOwnRow(overview: MatchdayOverview, own: OwnTips): RankingRow? {
    val byTitle = overview.ranking
        .filter { it.name.isNotEmpty() && Regex("(^|\\s)${Regex.escape(it.name)}$").containsMatchIn(own.title) }
        .maxByOrNull { it.name.length }
    if (byTitle != null) return overview.ranking.singleOrNull { it.name == byTitle.name }

    val ownTips = own.tips.filter { !it.editable }.associate { (it.home to it.away) to it.tip }
    val visible = overview.matches.withIndex().filter { (it.value.home to it.value.away) in ownTips }
    if (ownTips.values.count { it != null } < MIN_COMPARABLE_TIPS) return null
    return overview.ranking.singleOrNull { row ->
        visible.all { (index, match) -> row.tips.getOrNull(index)?.tip == ownTips[match.home to match.away] }
    }
}

private const val MIN_COMPARABLE_TIPS = 3
