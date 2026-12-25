package io.github.cmdjulian.tippkurve.kicktipp

import kotlin.math.sign

/**
 * How a group scores tips. With [usesQuota] the values are added to the match's [Quota],
 * otherwise they are the points themselves.
 */
data class TipRule(
    val winTendency: Int,
    val winDifference: Int,
    val winExact: Int,
    val drawTendency: Int,
    val drawExact: Int,
    val usesQuota: Boolean,
) {
    /** Null if the rule needs a quota that is unknown. */
    fun points(tip: Score?, result: Score, quota: Quota?): Int? {
        if (usesQuota && quota == null) return null
        if (tip == null) return 0
        val outcome = (result.home - result.away).sign
        if ((tip.home - tip.away).sign != outcome) return 0
        val base = if (!usesQuota || quota == null) {
            0
        } else {
            when (outcome) {
                1 -> quota.home
                0 -> quota.draw
                else -> quota.away
            }
        }
        return base + when {
            outcome == 0 -> if (tip == result) drawExact else drawTendency
            tip == result -> winExact
            tip.home - tip.away == result.home - result.away -> winDifference
            else -> winTendency
        }
    }
}

/** Points for the right tendency of one match, which depend on how everybody in the group tipped. */
data class Quota(val home: Int, val draw: Int, val away: Int)
