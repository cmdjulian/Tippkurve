package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion

/** One [answer] and who gave it. [isExpected] is true if it would be correct today. */
internal data class AnswerCount(val answer: String, val players: List<BonusAnswer>, val isCorrect: Boolean, val isExpected: Boolean)

/** All answers to a question: those of [me] first, then the most frequent. */
internal fun countAnswers(question: BonusQuestion, me: String?, trend: BonusTrend?, teamCodes: Map<String, String>): List<AnswerCount> =
    question.answers.flatMap { player -> player.answers.distinct().map { it to player } }
        .groupBy({ it.first }, { it.second })
        .map { (answer, players) ->
            AnswerCount(
                answer = answer,
                players = players,
                isCorrect = players.any { answer in it.correct },
                isExpected = trend != null && (teamCodes[answer] ?: answer) in trend.teams,
            )
        }
        .sortedWith(compareByDescending<AnswerCount> { count -> count.players.any { it.participantId == me } }.thenByDescending { it.players.size })
