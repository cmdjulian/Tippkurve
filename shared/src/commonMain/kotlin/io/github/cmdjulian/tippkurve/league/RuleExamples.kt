package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.TipRule

internal data class RuleExample(val tip: Score, val reason: String, val points: Int)

/** What tips would bring if a match ended with [result]. */
internal data class RuleExamples(val result: Score, val examples: List<RuleExample>)

private val win = Score(2, 1)
private val draw = Score(1, 1)

/** Empty if the points also depend on what everybody else has tipped. */
internal fun TipRule.examples(): List<RuleExamples> {
    fun of(result: Score, vararg tips: Pair<Score, String>) =
        RuleExamples(result, tips.mapNotNull { (tip, reason) -> points(tip, result, quota = null)?.let { RuleExample(tip, reason, it) } })
    if (usesQuota) return emptyList()
    return listOf(
        of(win, win to "Genau richtig", Score(1, 0) to "Richtige Tordifferenz", Score(3, 0) to "Richtiger Sieger", draw to "Falsch"),
        of(draw, draw to "Genau richtig", Score(0, 0) to "Unentschieden, anderes Ergebnis", win to "Falsch"),
    )
}

/** How matches are scored matters most, and all other rules about points and deadlines follow. */
internal fun inReadingOrder(sections: List<RuleSection>): List<RuleSection> = sections.sortedBy {
    when {
        it.kind == "Punkteregel" -> if (it.blocks.any { block -> block is RuleBlock.Table }) 0 else 1
        it.kind == "Tippabgaberegel" -> 2
        else -> 3
    }
}
