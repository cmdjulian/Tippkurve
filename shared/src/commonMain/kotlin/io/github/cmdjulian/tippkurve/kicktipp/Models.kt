package io.github.cmdjulian.tippkurve.kicktipp

/** A prediction group ("Tipprunde"). [slug] is its path segment on kicktipp.de. */
data class Community(val slug: String, val name: String)

data class Score(val home: Int, val away: Int) {
    override fun toString(): String = "$home:$away"
}

/** One match on the user's own prediction form. [editable] is false once the deadline has passed. */
data class OwnTip(val kickoff: String, val home: String, val away: String, val tip: Score?, val editable: Boolean) {
    val isOpen: Boolean get() = editable && tip == null
}

/** [title] is the heading of the tip form, which contains the user's name. */
data class OwnTips(val matchday: Int, val tips: List<OwnTip>, val title: String = "")

/** [score] is null before kick-off, [finished] turns true at the final whistle. */
data class MatchResult(
    val kickoff: String,
    val home: String,
    val away: String,
    val score: Score?,
    val finished: Boolean,
    /** Null if the group does not use quotas. */
    val quota: Quota? = null,
)

data class RankedTip(val tip: Score?, val points: Int)

data class RankingRow(
    val participantId: String,
    val position: Int,
    /** Places gained (positive) or lost (negative) on this matchday. */
    val positionChange: Int,
    val name: String,
    val matchdayPoints: Int,
    val bonusPoints: Int,
    val totalPoints: Int,
    /** Same order as [MatchdayOverview.matches]. */
    val tips: List<RankedTip>,
)

data class MatchdayOverview(
    val matchday: Int,
    val label: String,
    val lastMatchday: Int,
    val matches: List<MatchResult>,
    val ranking: List<RankingRow>,
    /** Short forms of the teams on this matchday, such as "FCB", to their full names. */
    val teamCodes: Map<String, String>,
)

/** A question on the user's bonus form. [slots] is the number of answers it asks for. */
data class OwnBonusTip(
    val deadline: String,
    val question: String,
    val answers: List<String>,
    val slots: Int,
    val editable: Boolean,
)

/** [answers] uses Kicktipp's short forms, such as "FCB". It is empty while Kicktipp still hides it. */
data class BonusAnswer(
    val participantId: String,
    val name: String,
    val answers: List<String>,
    val points: Int,
    val totalPoints: Int,
)

/** [results] stays empty until the answer is known. [pointsRule] is Kicktipp's text, such as "4 Punkte". */
data class BonusQuestion(
    val id: String,
    val deadline: String,
    val question: String,
    val results: List<String>,
    val pointsRule: String,
    /** Everybody in the group, in ranking order. */
    val answers: List<BonusAnswer>,
) {
    /** Null if the question has no simple rule, or if the overview does not show the rule. */
    val pointsPerAnswer: Int? get() = Regex("""^(\d+) Punkte?$""").find(pointsRule)?.groupValues?.get(1)?.toInt()
}

data class TableTeam(val name: String, val played: Int)

/** The real league table, best team first. [bonusPointsPerAnswer] is null if the group uses several bonus rules. */
data class LeagueTable(val teams: List<TableTeam>, val bonusPointsPerAnswer: Int?)

/** [own] is null for archived seasons, [question] if the group overview does not list it. */
data class BonusTip(val own: OwnBonusTip?, val question: BonusQuestion?) {
    val isOpen: Boolean get() = own != null && own.editable && own.answers.size < own.slots
}

data class Season(val id: String, val name: String)

data class SeasonPlayer(
    val participantId: String,
    val position: Int,
    val name: String,
    /** Only contains matchdays that have been scored. */
    val pointsByMatchday: Map<Int, Int>,
    val bonusPoints: Int,
    val totalPoints: Int,
)

data class SeasonOverview(val players: List<SeasonPlayer>, val latestArchivedSeasonId: String?)
