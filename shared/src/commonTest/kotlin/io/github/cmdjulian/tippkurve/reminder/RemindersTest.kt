package io.github.cmdjulian.tippkurve.reminder

import io.github.cmdjulian.tippkurve.kicktipp.BonusChoice
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.Score
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class RemindersTest {
    private val group = Community("runde", "Runde")
    private val other = Community("andere", "Andere")
    private var now = Instant.parse("2027-01-06T12:00:00Z")
    private val delivery = FakeDelivery()
    private val repository = FakeRepository()
    private val reminders = Reminders(MapSettings(), repository, delivery) { now }

    private fun matchday(vararg tips: Score?) =
        OwnTips(15, tips.mapIndexed { index, tip -> OwnTip("0${8 + index}.01.27 20:30", "A$index", "B$index", tip, editable = true) })

    @Test
    fun remindsOneDayAndTwoHoursBeforeTheFirstMissingTip() {
        val planned = remindersFor(group, listOf(matchday(Score(1, 0), null, null)), emptyList(), now)
        assertEquals(listOf("2027-01-08T19:30:00Z", "2027-01-09T17:30:00Z"), planned.map { it.at.toString() })
        assertEquals("Dir fehlen noch 2 Tipps", planned.first().title)
        assertEquals("Runde: Tippschluss für A1 – B1 ist am 09.01. um 20:30 Uhr.", planned.first().text)
    }

    @Test
    fun remindsOfOpenBonusQuestions() {
        val own = OwnBonusTip("08.01.27 20:30", "Wer wird Meister?", emptyList(), 1, true, listOf(BonusChoice("f", emptyList(), null)))
        val planned = remindersFor(group, emptyList(), listOf(BonusTip(own, null)), now)
        assertEquals(listOf("1 Bonusfrage ist noch offen"), planned.map { it.title }.distinct())
        assertTrue("Wer wird Meister?" in planned.first().text)
    }

    @Test
    fun convertsGermanTimeInSummerAndWinter() {
        assertEquals("2027-01-08T19:30:00Z", fromGermanTime(Instant.parse("2027-01-08T20:30:00Z")).toString())
        assertEquals("2026-08-28T18:30:00Z", fromGermanTime(Instant.parse("2026-08-28T20:30:00Z")).toString())
    }

    @Test
    fun showsAReminderOnlyWhileTheTipIsStillMissing() = runTest {
        reminders.enable(true)
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        assertEquals(2, delivery.planned.size)
        now = Instant.parse("2027-01-07T19:30:00Z")
        reminders.check()
        assertEquals(listOf("Dir fehlt noch 1 Tipp"), delivery.shown.map { it.title })
        repository.tips = mapOf(group to matchday(Score(2, 1)))
        now = Instant.parse("2027-01-08T17:30:00Z")
        reminders.check()
        assertEquals(1, delivery.shown.size)
        assertEquals(emptyList(), delivery.planned)
    }

    @Test
    fun remindsWithoutAConnectionButNotAfterTheDeadline() = runTest {
        reminders.enable(true)
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        repository.tips = null
        now = Instant.parse("2027-01-08T18:00:00Z")
        reminders.check()
        // Both are due by now, but one is enough.
        assertEquals(listOf("2027-01-08T17:30:00Z"), delivery.shown.map { it.at.toString() })
        delivery.shown.clear()
        reminders.enable(true)
        reminders.update(group, listOf(matchday(null)), emptyList())
        now = Instant.parse("2027-01-09T00:00:00Z")
        reminders.check()
        assertEquals(emptyList(), delivery.shown)
    }

    @Test
    fun newTipsOnlyChangeTheirOwnGroup() = runTest {
        reminders.enable(true)
        repository.tips = mapOf(group to matchday(null), other to matchday(null))
        reminders.check()
        reminders.update(group, listOf(matchday(Score(1, 1))), emptyList())
        assertEquals(setOf("andere"), delivery.planned.map { it.community }.toSet())
        assertEquals(Instant.parse("2027-01-07T12:00:00Z"), delivery.nextCheck)
    }

    @Test
    fun remembersWhatWasShown() = runTest {
        reminders.enable(true)
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        assertEquals(emptyList(), reminders.log.entries)
        now = Instant.parse("2027-01-07T19:31:00Z")
        reminders.check()
        assertEquals(listOf("2027-01-07T19:30:00Z"), reminders.log.entries.map { it.at.toString() })
    }

    @Test
    fun remembersWhatTheSystemHasShownByItself() = runTest {
        delivery.checkAhead = 3.hours
        reminders.enable(true)
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        now = Instant.parse("2027-01-07T20:00:00Z")
        // The user has tipped after the reminder.
        reminders.update(group, listOf(matchday(Score(1, 0))), emptyList())
        reminders.check()
        assertEquals(listOf("Dir fehlt noch 1 Tipp"), reminders.log.entries.map { it.title })
    }

    @Test
    fun doesNothingUntilTheUserAgrees() = runTest {
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        reminders.update(group, listOf(matchday(null)), emptyList())
        assertEquals(emptyList(), delivery.planned)
    }
}
