package io.github.cmdjulian.tippkurve.bonus

import io.github.cmdjulian.tippkurve.kicktipp.BonusAnswer
import io.github.cmdjulian.tippkurve.kicktipp.BonusQuestion
import io.github.cmdjulian.tippkurve.ui.initials
import kotlin.test.Test
import kotlin.test.assertEquals

class AnswerCountTest {
    private val question = BonusQuestion(
        "1",
        "",
        "Absteiger?",
        emptyList(),
        "",
        listOf(
            BonusAnswer("a", "Anna", listOf("HDH", "FCU"), 4, 0, correct = listOf("HDH")),
            BonusAnswer("b", "Ben", listOf("STP", "HDH"), 4, 0, correct = listOf("HDH")),
            BonusAnswer("c", "Cem", listOf("KOE", "STP"), 0, 0),
        ),
    )

    @Test
    fun ownAnswersComeFirstThenTheMostFrequent() {
        val counts = countAnswers(question, "c", BonusTrend(listOf("1. FC Köln"), emptyMap(), 4), mapOf("KOE" to "1. FC Köln"))
        assertEquals(listOf("STP", "KOE", "HDH", "FCU"), counts.map(AnswerCount::answer))
        assertEquals(listOf(2, 1, 2, 1), counts.map { it.players.size })
        assertEquals(listOf("HDH"), counts.filter(AnswerCount::isCorrect).map(AnswerCount::answer))
        assertEquals(listOf("KOE"), counts.filter(AnswerCount::isExpected).map(AnswerCount::answer))
    }

    @Test
    fun shortensNames() {
        assertEquals(listOf("Ju", "BJ", "X", ""), listOf("Julian", "Big Julian", "X", "").map(::initials))
    }
}
