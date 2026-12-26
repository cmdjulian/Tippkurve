package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Chat
import io.github.cmdjulian.tippkurve.kicktipp.ChatMessage
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.LeagueTable
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.OwnBonusTip
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.SeasonOverview
import io.github.cmdjulian.tippkurve.kicktipp.TipRule
import kotlin.time.Duration
import kotlin.time.Instant

internal class FakeDelivery : ReminderDelivery {
    var planned = emptyList<Reminder>()
    var nextCheck: Instant? = null
    val shown = mutableListOf<Reminder>()
    override val isAvailable = true
    override var checkAhead = Duration.ZERO

    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) {
        planned = reminders
        this.nextCheck = nextCheck
    }

    override fun show(reminder: Reminder) {
        shown += reminder
    }

    val messages = mutableListOf<String>()

    override fun showNow(key: String, group: String, title: String, text: String) {
        messages += "$title\n$text"
    }

    override fun watchChats(on: Boolean) = Unit
}

/** [tips] is null without a connection. */
internal class FakeRepository(var tips: Map<Community, OwnTips>? = emptyMap()) : KicktippRepository {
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

    /** With the messages in it, by title. */
    var chats = emptyMap<String, List<ChatMessage>>()

    override suspend fun chats(community: String) = chats.map { (title, messages) ->
        Chat("$community-$title", title, if (messages.isEmpty()) "" else "26.12.2026", messages.lastOrNull()?.text ?: "Keine Nachrichten vorhanden.")
    }

    override suspend fun chatMessages(community: String, chatId: String) = chats.getValue(chatId.substringAfter('-'))
}

internal class MapSettings(private val values: MutableMap<String, Any> = mutableMapOf()) : Settings {
    override val keys get() = values.keys
    override val size get() = values.size
    override fun clear() = values.clear()
    override fun remove(key: String) {
        values.remove(key)
    }
    override fun hasKey(key: String) = key in values
    override fun putInt(key: String, value: Int) {
        values[key] = value
    }
    override fun getInt(key: String, defaultValue: Int) = getIntOrNull(key) ?: defaultValue
    override fun getIntOrNull(key: String) = values[key] as Int?
    override fun putLong(key: String, value: Long) {
        values[key] = value
    }
    override fun getLong(key: String, defaultValue: Long) = getLongOrNull(key) ?: defaultValue
    override fun getLongOrNull(key: String) = values[key] as Long?
    override fun putString(key: String, value: String) {
        values[key] = value
    }
    override fun getString(key: String, defaultValue: String) = getStringOrNull(key) ?: defaultValue
    override fun getStringOrNull(key: String) = values[key] as String?
    override fun putFloat(key: String, value: Float) {
        values[key] = value
    }
    override fun getFloat(key: String, defaultValue: Float) = getFloatOrNull(key) ?: defaultValue
    override fun getFloatOrNull(key: String) = values[key] as Float?
    override fun putDouble(key: String, value: Double) {
        values[key] = value
    }
    override fun getDouble(key: String, defaultValue: Double) = getDoubleOrNull(key) ?: defaultValue
    override fun getDoubleOrNull(key: String) = values[key] as Double?
    override fun putBoolean(key: String, value: Boolean) {
        values[key] = value
    }
    override fun getBoolean(key: String, defaultValue: Boolean) = getBooleanOrNull(key) ?: defaultValue
    override fun getBooleanOrNull(key: String) = values[key] as Boolean?
}
