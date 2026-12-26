package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.Quota
import io.github.cmdjulian.tippkurve.kicktipp.RankedTip
import io.github.cmdjulian.tippkurve.kicktipp.RankingRow
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RaceTest {
    private val rule = TipRule(2, 3, 4, 2, 4, usesQuota = false)

    private fun match(home: String, away: String, score: Score?, kickoff: String = "19.12.26 15:30", finished: Boolean = true) =
        MatchResult(kickoff, home, away, score, finished)

    private fun league(match: MatchResult, vararg goals: Goal) =
        LeagueMatch(parseKickoff(match.kickoff)!!, match.home, match.away, goals.toList(), match.finished)

    /** Anna and Ben, each with a tip and the points Kicktipp gave per match. */
    private fun overview(matches: List<MatchResult>, anna: List<RankedTip>, ben: List<RankedTip>) = MatchdayOverview(
        matchday = 1,
        label = "",
        lastMatchday = 1,
        matches = matches,
        ranking = listOf("Anna" to anna, "Ben" to ben).map { (name, tips) ->
            RankingRow(name, 1, 0, name, tips.sumOf(RankedTip::points), 0, 0, tips)
        },
        teamCodes = emptyMap(),
    )

    @Test
    fun scoresTips() {
        assertEquals(4, rule.points(Score(2, 1), Score(2, 1), null))
        assertEquals(3, rule.points(Score(2, 1), Score(1, 0), null))
        assertEquals(2, rule.points(Score(2, 0), Score(1, 0), null))
        assertEquals(2, rule.points(Score(1, 1), Score(0, 0), null))
        assertEquals(0, rule.points(Score(0, 1), Score(1, 0), null))
        assertEquals(0, rule.points(null, Score(1, 0), null))
        val quotaRule = TipRule(0, 1, 2, 0, 2, usesQuota = true)
        assertEquals(5, quotaRule.points(Score(2, 0), Score(2, 0), Quota(3, 9, 9)))
        assertEquals(9, quotaRule.points(Score(1, 1), Score(0, 0), Quota(3, 9, 9)))
        assertNull(quotaRule.points(Score(1, 1), Score(0, 0), null))
    }

    @Test
    fun showsALeadThatWasLostInTheEnd() {
        val match = match("A", "B", Score(2, 1))
        val day = raceMatchday(
            overview(listOf(match), anna = listOf(RankedTip(Score(1, 1), 0)), ben = listOf(RankedTip(Score(2, 0), 2))),
            listOf(rule),
        ) { league(match, Goal(20, Score(1, 0)), Goal(60, Score(1, 1)), Goal(93, Score(2, 1))) }
        val race = assertNotNull(minuteRace(day))
        assertEquals(listOf(listOf(2, 0), listOf(0, 2), listOf(4, 0), listOf(0, 2), listOf(0, 2)), race.steps.map { it.points })
        assertEquals(listOf(4, 0), race.stepAt(70f).points)
        val insights = insights(race)
        assertEquals(listOf(4, 2), insights.peaks)
        assertEquals("60. Minute", insights.bestMoments[0].first.label)
        assertEquals(4, insights.bestMoments[0].second)
        assertTrue(insights.leadShare[0] > 0.5f)

        val season = assertNotNull(seasonRace(listOf(day, day)))
        assertEquals(listOf(8, 0), season.stepAt(70f).points)
        assertEquals(listOf(2, 0), season.stepAt(70f).wins)
        assertEquals(listOf(0, 2), season.steps.last().wins)
        assertEquals(SeasonLeads(2, listOf(2, 2)), season.leads)
    }

    @Test
    fun theSeasonEndsWithThePointsOfTheRanking() {
        val timed = match("A", "B", Score(1, 0))
        val untimed = match("C", "D", Score(1, 0))
        fun day(match: MatchResult, vararg goals: Goal) = raceMatchday(
            overview(listOf(match), listOf(RankedTip(Score(1, 0), 4)), listOf(RankedTip(Score(0, 0), 0))),
            listOf(rule),
        ) { league(match, *goals).takeIf { goals.isNotEmpty() } }
        val days = listOf(day(timed, Goal(93, Score(1, 0))), day(untimed))

        val withoutBonus = assertNotNull(seasonRace(days, mapOf("Anna" to 8, "Ben" to 0)))
        assertNull(withoutBonus.bonus)
        // A goal in stoppage time counts from the final whistle on, which is not at the very end of the axis.
        assertEquals(listOf(4, 4), withoutBonus.stepAt(90f).points)
        assertEquals(listOf(8, 0), withoutBonus.stepAt(withoutBonus.end).points)
        assertTrue(withoutBonus.end < withoutBonus.axisEnd)

        val withBonus = assertNotNull(seasonRace(days, mapOf("Anna" to 8, "Ben" to 12)))
        assertEquals(listOf(0, 12), withBonus.bonus)
        assertEquals(listOf(4, 16), withBonus.stepAt(90f).points)
        assertEquals(listOf(8, 12), withBonus.stepAt(withBonus.end).points)
        assertEquals(listOf(8, 12), withBonus.finalPoints)
    }

    @Test
    fun keepsTheOrderOfKickoffs() {
        val friday = match("A", "B", Score(1, 0), "18.12.26 20:30")
        val saturday = match("C", "D", Score(0, 0))
        val day = raceMatchday(
            overview(
                listOf(friday, saturday),
                anna = listOf(RankedTip(Score(1, 0), 4), RankedTip(Score(1, 0), 0)),
                ben = listOf(RankedTip(Score(0, 1), 0), RankedTip(Score(0, 0), 4)),
            ),
            listOf(rule),
        ) { if (it == friday) league(it, Goal(50, Score(1, 0))) else league(it) }
        val race = assertNotNull(timeRace(day))
        assertEquals(listOf("Fr 20:30", "Sa 15:30"), race.ticks.map { it.label })
        assertEquals(listOf(listOf(0, 0), listOf(4, 0), listOf(4, 0), listOf(4, 4), listOf(4, 4)), race.steps.map { it.points })
        assertEquals(race.steps.map { it.x }.sorted(), race.steps.map { it.x })
        // Friday, a short gap and Saturday, but not the hours in between.
        assertTrue(race.end in 230f..240f, "${race.end}")
    }

    @Test
    fun usesFinalPointsIfTheCourseOrTheRuleIsUnknown() {
        val timed = match("A", "B", Score(0, 0))
        val noGoals = match("C", "D", Score(1, 0))
        val otherRule = match("E", "F", Score(1, 0))
        val day = raceMatchday(
            overview(
                listOf(timed, noGoals, otherRule),
                anna = listOf(RankedTip(Score(0, 0), 4), RankedTip(Score(1, 0), 4), RankedTip(Score(1, 0), 50)),
                ben = listOf(RankedTip(null, 0), RankedTip(null, 0), RankedTip(null, 0)),
            ),
            listOf(rule),
        ) {
            if (it == noGoals) {
                null
            } else if (it == timed) {
                league(it)
            } else {
                league(it, Goal(5, Score(1, 0)))
            }
        }
        val race = assertNotNull(minuteRace(day))
        assertEquals(listOf("C – D", "E – F"), race.untimed)
        assertTrue(race.steps.all { it.points == listOf(58, 0) })
        assertNull(minuteRace(RaceMatchday(1, day.players, day.matches.drop(1))))
    }

    @Test
    fun followsTheScoreThatKicktippCounts() {
        fun lastScores(counted: Score, points: Int): List<Score>? {
            val cup = match("A", "B", counted)
            val tip = RankedTip(Score(1, 1), points)
            return raceMatchday(overview(listOf(cup), listOf(tip), listOf(tip)), listOf(rule)) {
                league(it, Goal(10, Score(1, 0)), Goal(80, Score(1, 1)), Goal(100, Score(2, 1)), Goal(110, Score(2, 2)))
            }.matches.single().phases?.map { it.score }
        }
        assertEquals(Score(1, 1), lastScores(Score(1, 1), 4)?.last())
        assertEquals(Score(2, 2), lastScores(Score(2, 2), 2)?.last())
        assertEquals(Score(6, 5), lastScores(Score(6, 5), 0)?.last())
        assertNull(lastScores(Score(3, 0), 0))
    }

    @Test
    fun showsRunningMatchesAsLive() {
        val running = match("A", "B", Score(1, 0), finished = false)
        val later = match("C", "D", null, finished = false)
        val day = raceMatchday(
            overview(listOf(running, later), listOf(RankedTip(Score(1, 0), 0), RankedTip(null, 0)), listOf(RankedTip(null, 0), RankedTip(null, 0))),
            listOf(rule),
        ) { if (it == running) league(it, Goal(12, Score(1, 0))) else null }
        val race = assertNotNull(minuteRace(day))
        assertTrue(race.live)
        assertEquals(listOf(4, 0), race.steps.last().points)
        assertEquals(1, day.matches.size)
    }

    @Test
    fun pairsDifferentSpellings() {
        val names = listOf(
            "SV Elversberg" to "SV 07 Elversberg",
            "1899 Hoffenheim" to "TSG Hoffenheim",
            "Hamburger SV" to "Hamburger SV",
            "Bor. Mönchengladbach" to "Borussia Mönchengladbach",
            "Borussia Dortmund" to "Borussia Dortmund",
            "FSV Mainz 05" to "1. FSV Mainz 05",
            "Manchester City" to "Manchester City",
            "Manchester United" to "Manchester United",
        )
        val candidates = names.chunked(2).map { (a, b) -> LeagueMatch(parseKickoff("19.12.26 15:30")!!, a.second, b.second, emptyList(), true) }
        names.chunked(2).forEachIndexed { index, (a, b) ->
            assertEquals(candidates[index], findMatch(match(a.first, b.first, null), candidates), a.first)
        }
        assertNull(findMatch(match("Real Madrid", "Juventus Turin", null), candidates))
        assertNull(findMatch(match("Manchester City", "Manchester United", null, "26.12.26 15:30"), candidates))
    }

    @Test
    fun readsOpenLigaDb() {
        fun json(goals: String, home: Int) = """[{"matchDateTime":"2026-12-18T20:30:00","matchIsFinished":true,
            "team1":{"teamName":"A"},"team2":{"teamName":"B"},
            "matchResults":[{"pointsTeam1":$home,"pointsTeam2":0}],"goals":[$goals]}]"""
        val goal = """{"matchMinute":13,"scoreTeam1":1,"scoreTeam2":0}"""
        val match = parseMatches(json(goal, 1)).single()
        assertEquals(listOf(Goal(13, Score(1, 0))), match.goals)
        assertEquals(parseKickoff("18.12.26 20:30"), match.kickoff)
        assertNull(parseMatches(json(goal, 2)).single().goals, "missing goal")
        assertNull(parseMatches(json("""{"matchMinute":null,"scoreTeam1":1,"scoreTeam2":0}""", 1)).single().goals)
        assertEquals(emptyList(), parseMatches("[]"))
    }

    @Test
    fun looksIntoTheRightSeason() {
        assertEquals(League("bl1", 2026), leaguesFor(parseKickoff("08.01.27 20:30")!!).first())
        assertEquals(League("wm26", 2026), leaguesFor(parseKickoff("20.06.26 21:00")!!).first())
    }
}
