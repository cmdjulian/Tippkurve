package io.github.cmdjulian.tippkurve.chat

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ChatRepositoryTest {
    private val kicktipp = FakeChats()
    private val repository = ChatRepository("runde", kicktipp.http)
    private val forum = ChatRef("Forum", "7")

    @Test
    fun readsAChat(): Unit = runTest {
        val content = repository.content(forum)
        assertEquals("7" to "Forum", content.chatId to content.title)
        assertEquals(ChatLine(12, "Ich", "Moin", isOwn = true, day = "30.08.2026", time = "14:21"), content.lines.first())
        assertEquals(MuteLink("/runde/chatstummschalten?chatInboxId=7", "Stummschalten"), content.mute)
        assertEquals(false to false, content.hasOlder to content.mute?.isMuted)
        assertNull(repository.content(ChatRef("Mitteilungen", "9")).form)
        assertFailsWith<KicktippException.UnexpectedPage> { repository.content(ChatRef("Weg", "99")) }
    }

    @Test
    fun neverWritesIntoTheLog() {
        val html = """<div class="pagetitle">Logbuch</div><div id="chat"><form id="neueNachrichtForm" method="post"></form>
            <div id="blaetternPrev" class="menu"></div></div>"""
        val log = assertNotNull(ChatParser.content(KicktippPage("/runde/chat?chatId=3", html)))
        assertNull(log.form)
        assertTrue(log.isLog && log.hasOlder)
        assertEquals("3", log.chatId)
    }

    @Test
    fun findsMembersToWriteTo(): Unit = runTest {
        assertEquals(ChatContacts(listOf(ChatRef("Dora", memberId = "70")), isComplete = true), repository.contacts())
        assertFalse(ChatParser.contacts("""<form id="tipperauswahlForm"></form>""").isComplete)
    }

    @Test
    fun sendsAMessageAndFindsItAfterwards(): Unit = runTest {
        val content = repository.send(forum, "Wer\nkommt?")
        assertEquals(listOf("7" to "Wer\r\nkommt?"), kicktipp.posts)
        assertEquals("Wer\nkommt?", content.lines.first().text)
    }

    @Test
    fun startsAChatWithAMember(): Unit = runTest {
        assertEquals("10", repository.send(ChatRef("Dora", memberId = "70"), "Hi").chatId)
    }

    @Test
    fun reportsWhatKicktippDidNotStore(): Unit = runTest {
        kicktipp.rejects = true
        var after = 0L
        assertFailsWith<ChatException> { repository.send(forum, "Moin") { after = it } }
        assertEquals(12, after)
        assertFailsWith<ChatException> { repository.send(forum, "x".repeat(51)) }
        assertFailsWith<ChatException> { repository.send(ChatRef("Mitteilungen", "9"), "Hi") }
        assertEquals(1, kicktipp.posts.size)
    }

    @Test
    fun neverSendsTwiceAfterTheConnectionBroke(): Unit = runTest {
        kicktipp.breaksAfterPost = true
        var after = 0L
        assertFailsWith<ChatException> { repository.send(forum, "Hallo zusammen") { after = it } }
        kicktipp.isOffline = false
        assertEquals("Hallo zusammen", repository.send(forum, "Hallo zusammen", after).lines.first().text)
        assertEquals(1, kicktipp.posts.size)
        kicktipp.isLoggedOut = true
        assertFailsWith<KicktippException.NotLoggedIn> { repository.send(forum, "Noch da?") }
    }

    @Test
    fun mutesOnlyIfKicktippConfirmsIt(): Unit = runTest {
        val mute = assertNotNull(repository.content(forum).mute)
        val muted = assertNotNull(repository.switchMute(forum, mute).mute)
        assertTrue(muted.isMuted)
        kicktipp.asksBeforeMute = true
        assertEquals(mute, repository.switchMute(forum, muted).mute)
        kicktipp.ignoresMute = true
        assertFailsWith<ChatException> { repository.switchMute(forum, mute) }
        assertFailsWith<KicktippException.UnexpectedPage> { repository.switchMute(forum, mute.copy(path = "/andere/chatstummschalten?x=1")) }
    }

    @Test
    fun neverTakesAnotherLinkForMuting() {
        val html = """<div class="pagetitle">Forum</div><div class="pagetitleSeitenmenue"><a href="/stummtisch/chatinboxleeren?chatInboxId=7">Chat leeren</a>
            %s</div><div id="chat"></div>"""
        fun mute(link: String) = ChatParser.content(KicktippPage("/stummtisch/chat?chatId=7", html.replace("%s", link)))?.mute
        assertNull(mute(""))
        val link = """<a href="/stummtisch/chatstummschalten?chatInboxId=7">Stummschalten</a>"""
        assertEquals(MuteLink("/stummtisch/chatstummschalten?chatInboxId=7", "Stummschalten"), mute(link))
    }

    @Test
    fun doesNotTakeAnotherPageForAnEmptyList(): Unit = runTest {
        kicktipp.list = "Wartungsarbeiten"
        assertFailsWith<KicktippException.UnexpectedPage> { repository.chats() }
        kicktipp.list = """<div id="chats"></div>"""
        assertEquals(emptyList(), repository.chats())
    }

    @Test
    fun recognizesAMessageThatKicktippChangedALittle() {
        fun stored(text: String) = ChatContent("7", "", listOf(ChatLine(3, "Ich", text, true, "", "")), null, null)
        assertTrue(stored("Hallo  Welt :)").contains("Hallo\nWelt 🙂", after = 2))
        assertTrue(stored("👍").contains("👍 ", after = 2))
        assertFalse(stored("??").contains("👍", after = 2))
        assertFalse(stored("Hallo").contains("Hallo", after = 3))
    }

    @Test
    fun separatesTheDaysAndNamesEachWriterOnce() {
        fun line(id: Long, sender: String, day: String) = ChatLine(id, sender, "", false, day, "")
        val lines = listOf(line(4, "Ben", "01.09.2026"), line(3, "Ben", "31.08.2026"), line(2, "Ben", "31.08.2026"), line(1, "Anna", "neulich"))
        val now = Instant.parse("2026-09-01T10:00:00Z")
        assertEquals(
            listOf("4 true", "Heute", "3 false", "2 true", "Gestern", "1 true", "neulich"),
            chatRows(lines, now).map { row ->
                when (row) {
                    is ChatRow.Day -> row.title
                    is ChatRow.Message -> "${row.key} ${row.isFirst}"
                }
            },
        )
        assertEquals(listOf("Heute", "30.08.26", "14:21"), listOf("01.09.2026", "30.08.2026", "14:21").map { shortDay(it, now) })
    }

    @Test
    fun keepsWhatNoLongerFitsOnThePage() {
        fun content(vararg ids: Long) = ChatContent("7", "", ids.map { ChatLine(it, "", "", false, "", "") }, null, null, hasOlder = true)
        assertEquals(listOf(4L, 3L, 2L, 1L), content(4, 3).after(content(3, 2, 1)).lines.map(ChatLine::id))
        // Nobody would notice that 4 is missing.
        assertEquals(listOf(6L, 5L), content(6, 5).after(content(3, 2, 1)).lines.map(ChatLine::id))
        // Everything fits on the page, so the others were deleted.
        assertEquals(listOf(4L), content(4).copy(hasOlder = false).after(content(3, 2, 1)).lines.map(ChatLine::id))
        assertEquals(emptyList(), content().after(content(1)).lines)
    }
}
