package io.github.cmdjulian.tippkurve.reminder

import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.BonusTip
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippRepository
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.kicktipp.upcomingTips
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Plans reminders of missing tips in all groups, and checks right before each one whether it is still needed. */
internal class Reminders(
    private val settings: Settings,
    private val repository: KicktippRepository,
    private val delivery: ReminderDelivery = reminderDelivery(),
    private val now: () -> Instant = Clock.System::now,
) {
    val log = ReminderLog(settings)

    val isAvailable: Boolean get() = delivery.isAvailable

    /** Null until the user was asked. */
    val isEnabled: Boolean? get() = settings.getBooleanOrNull(ENABLED_KEY)

    private val planned: List<Reminder> get() = settings.getStringOrNull(PLAN_KEY).orEmpty().lines().mapNotNull(::readReminder)
    private val nextCheck: Instant get() = Instant.fromEpochSeconds(settings.getLong(CHECK_KEY, 0))

    fun enable(enabled: Boolean) {
        settings.putBoolean(ENABLED_KEY, enabled)
        clear()
    }

    /** Also after signing out, when there is nothing left to remind of. */
    fun clear() {
        settings.remove(PLAN_KEY)
        settings.remove(CHECK_KEY)
        delivery.schedule(emptyList(), nextCheck = null)
    }

    /** Uses what the app has loaded anyway, so that new tips count right away. */
    fun update(community: Community, upcoming: List<OwnTips>, bonus: List<BonusTip>) {
        if (isEnabled != true) return
        logShown()
        val others = planned.filter { it.community != community.slug && !(delivery.showsPlanned && it.at <= now()) }
        // Until the first check the other groups are unknown.
        val check = nextCheck
        plan(others + remindersFor(community, upcoming, bonus, now()), latestCheck = check)
    }

    /** Runs for as long as the app is open. */
    suspend fun run() = running.withLock {
        while (true) {
            if (isEnabled == true && now() >= nextCheck) check()
            delay(1.minutes)
        }
    }

    /** Looks at all groups again, shows what is due, and plans the rest. */
    suspend fun check() {
        if (isEnabled != true) return
        logShown()
        val current = now()
        val before = planned
        val from = before.minOfOrNull(Reminder::at)?.coerceAtMost(current) ?: current
        // Without a connection, a reminder that may be outdated is better than none.
        val reminders = withTimeoutOrNull(MAX_CHECK) { loadAll(from) } ?: before
        // The user may have switched them off or signed out in the meantime.
        if (isEnabled != true) return
        reminders.filter { it.at <= current && it.deadline > current }
            .groupBy(Reminder::key).values
            .map { same -> same.maxBy(Reminder::at) }
            .forEach { reminder ->
                delivery.show(reminder)
                if (!delivery.showsPlanned) log.add(listOf(reminder))
            }
        plan(reminders.filter { it.at > current }, latestCheck = current + 1.days)
    }

    /** What the system has shown by itself since the last time. */
    private fun logShown() {
        if (delivery.showsPlanned) log.add(planned.filter { it.at <= now() })
    }

    private suspend fun loadAll(from: Instant): List<Reminder>? = try {
        repository.communities().flatMap { community ->
            remindersFor(community, repository.upcomingTips(community.slug), repository.bonusTips(community.slug), from)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun plan(reminders: List<Reminder>, latestCheck: Instant) {
        val next = reminders.sortedBy(Reminder::at).take(MAX_PLANNED)
        val current = now()
        val check = next.map { it.at - delivery.checkAhead }.firstOrNull { it > current }?.coerceAtMost(latestCheck) ?: latestCheck
        settings.putString(PLAN_KEY, next.joinToString("\n", transform = ::writeReminder))
        settings.putLong(CHECK_KEY, check.epochSeconds)
        delivery.schedule(next, check)
    }

    private fun writeReminder(reminder: Reminder): String = with(reminder) {
        listOf(community, topic, "${at.epochSeconds}", "${deadline.epochSeconds}", title, text)
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
    }

    private fun readReminder(line: String): Reminder? {
        val parts = line.split('\t').takeIf { it.size == 6 } ?: return null
        return Reminder(
            community = parts[0],
            topic = parts[1],
            at = Instant.fromEpochSeconds(parts[2].toLongOrNull() ?: return null),
            deadline = Instant.fromEpochSeconds(parts[3].toLongOrNull() ?: return null),
            title = parts[4],
            text = parts[5],
        )
    }

    private companion object {
        /** A hidden desktop app and its window must not both show the same reminder. */
        val running = Mutex()

        const val ENABLED_KEY = "reminders"
        const val PLAN_KEY = "reminderPlan"

        // On a computer a setting can only hold 8192 characters.
        const val MAX_PLANNED = 24
        val MAX_CHECK = 25.seconds
    }
}

/** Also read by iOS to plan its background task. */
internal const val CHECK_KEY = "reminderCheck"
