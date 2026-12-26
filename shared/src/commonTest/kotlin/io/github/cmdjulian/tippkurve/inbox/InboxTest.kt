package io.github.cmdjulian.tippkurve.inbox

import io.github.cmdjulian.tippkurve.chat.ChatReads
import io.github.cmdjulian.tippkurve.chat.ChatRef
import io.github.cmdjulian.tippkurve.kicktipp.ChatMessage
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import io.github.cmdjulian.tippkurve.reminder.FakeRepository
import io.github.cmdjulian.tippkurve.reminder.MapSettings
import io.github.cmdjulian.tippkurve.reminder.Reminder
import io.github.cmdjulian.tippkurve.reminder.ReminderLog
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class InboxTest {
    private val settings = MapSettings()
    private val repository = FakeRepository(mapOf(Community("runde", "Runde") to OwnTips(1, emptyList())))
    private val log = ReminderLog(settings)
    private var now = Instant.parse("2027-01-07T12:00:00Z")
    private val inbox = Inbox(settings, repository, log) { now }

    private fun remind() {
        val at = Instant.parse("2027-01-07T19:30:00Z")
        log.add(listOf(Reminder("runde", "15", at, at + 1.days, "Dir fehlt noch 1 Tipp", "Runde: Tippschluss ist bald.")))
    }

    @Test
    fun mixesRemindersWithTheChatsOfKicktipp() = runTest {
        remind()
        repository.chats = mapOf(
            "Forum" to listOf(ChatMessage(1, "Ben", "Hallo", false, "07.01.27 21:00"), ChatMessage(2, "Ich", "Hi", true, "07.01.27 21:01")),
            "Logbuch" to listOf(ChatMessage(3, "Spielleiter", "Neue Regel", true, "06.01.27 10:00")),
        )
        inbox.load()
        val entries = inbox.state.value.entries.orEmpty()
        assertEquals(listOf("Ben in „Forum“", "Dir fehlt noch 1 Tipp", "Logbuch"), entries.map { it.title })
        assertEquals("Tippschluss ist bald.", entries[1].text)
        assertEquals("2027-01-07T20:30:00Z", entries[1].time.toString())
        assertEquals(2, inbox.state.value.unread)
        assertEquals(ChatRef("Forum", "runde-Forum"), entries.first().chat)
        ChatReads(settings).markRead("runde-Forum", 1)
        inbox.updateRead()
        assertEquals(1, inbox.state.value.unread)
        now = Instant.parse("2027-01-08T12:00:00Z")
        inbox.markSeen()
        assertEquals(0, inbox.state.value.unread)
    }

    @Test
    fun showsRemindersWithoutAConnection() = runTest {
        remind()
        repository.tips = null
        inbox.load()
        assertTrue(inbox.state.value.failed)
        assertEquals(listOf("Runde"), inbox.state.value.entries?.map { it.communityName })
    }

    @Test
    fun namesTheDays() {
        val today = Instant.parse("2027-01-01T00:10:00Z")
        assertEquals("Heute", dayTitle(today, today))
        assertEquals("Gestern", dayTitle(Instant.parse("2026-12-31T23:50:00Z"), today))
        assertEquals("30.08.2026", dayTitle(Instant.parse("2026-08-30T14:21:00Z"), today))
    }

    @Test
    fun keepsTheLogShortEnoughForTheSettings() {
        val at = Instant.parse("2027-01-01T00:00:00Z")
        repeat(60) { log.add(listOf(Reminder("runde", "$it", at + it.days, at, "Titel", "x".repeat(500)))) }
        assertTrue(settings.getString("reminderLog", "").length <= 8192)
        assertEquals("59", log.entries.first().topic)
    }
}
