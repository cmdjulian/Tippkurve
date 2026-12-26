package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.BonusChoice
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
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
    fun doesNothingUntilTheUserAgrees() = runTest {
        repository.tips = mapOf(group to matchday(null))
        reminders.check()
        reminders.update(group, listOf(matchday(null)), emptyList())
        assertEquals(emptyList(), delivery.planned)
    }

    private class FakeDelivery : ReminderDelivery {
        var planned = emptyList<Reminder>()
        var nextCheck: Instant? = null
        val shown = mutableListOf<Reminder>()
        override val isAvailable = true
        override val checkAhead = Duration.ZERO

        override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) {
            planned = reminders
            this.nextCheck = nextCheck
        }

        override fun show(reminder: Reminder) {
            shown += reminder
        }
    }

    /** [tips] is null without a connection. */
    private class FakeRepository(var tips: Map<Community, OwnTips>? = emptyMap()) : KicktippRepository {
        override suspend fun communities() = checkNotNull(tips).keys.toList()
        override suspend fun ownTips(community: String, matchday: Int?) = checkNotNull(tips).entries.first { it.key.slug == community }.value
        override suspend fun bonusTips(community: String, season: Season?) = emptyList<BonusTip>()
        override suspend fun saveTips(community: String, matchday: Int, tips: Map<String, Score?>): OwnTips = error("unused")
        override suspend fun saveBonusTips(community: String, answers: Map<String, String?>): List<OwnBonusTip> = error("unused")
        override suspend fun overview(community: String, matchday: Int?, season: Season?): MatchdayOverview = error("unused")
        override suspend fun leagueTable(community: String): LeagueTable? = error("unused")
        override suspend fun tipRules(community: String, season: Season?): List<TipRule> = error("unused")
        override suspend fun seasonOverview(community: String, season: Season?): SeasonOverview = error("unused")
        override suspend fun archivedSeasons(community: String, latestId: String): List<Season> = error("unused")
    }

    private class MapSettings(private val values: MutableMap<String, Any> = mutableMapOf()) : Settings {
        override val keys get() = values.keys
        override val size get() = values.size
        override fun clear() = values.clear()
        override fun remove(key: String) { values.remove(key) }
        override fun hasKey(key: String) = key in values
        override fun putInt(key: String, value: Int) { values[key] = value }
        override fun getInt(key: String, defaultValue: Int) = getIntOrNull(key) ?: defaultValue
        override fun getIntOrNull(key: String) = values[key] as Int?
        override fun putLong(key: String, value: Long) { values[key] = value }
        override fun getLong(key: String, defaultValue: Long) = getLongOrNull(key) ?: defaultValue
        override fun getLongOrNull(key: String) = values[key] as Long?
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getString(key: String, defaultValue: String) = getStringOrNull(key) ?: defaultValue
        override fun getStringOrNull(key: String) = values[key] as String?
        override fun putFloat(key: String, value: Float) { values[key] = value }
        override fun getFloat(key: String, defaultValue: Float) = getFloatOrNull(key) ?: defaultValue
        override fun getFloatOrNull(key: String) = values[key] as Float?
        override fun putDouble(key: String, value: Double) { values[key] = value }
        override fun getDouble(key: String, defaultValue: Double) = getDoubleOrNull(key) ?: defaultValue
        override fun getDoubleOrNull(key: String) = values[key] as Double?
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun getBoolean(key: String, defaultValue: Boolean) = getBooleanOrNull(key) ?: defaultValue
        override fun getBooleanOrNull(key: String) = values[key] as Boolean?
    }
}
