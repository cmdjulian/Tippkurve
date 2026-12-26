package io.github.cmdjulian.tippkurve.reminder

import io.github.cmdjulian.tippkurve.chat.ChatReads
import io.github.cmdjulian.tippkurve.kicktipp.ChatMessage
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.OwnTips
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatNewsTest {
    private val delivery = FakeDelivery()
    private val repository = FakeRepository(mapOf(Community("runde", "Runde") to OwnTips(1, emptyList())))
    private val settings = MapSettings()
    private val news = ChatNews(settings, repository, delivery)

    private fun messages(vararg texts: String) = texts.mapIndexed { index, text -> ChatMessage(index + 1L, "Ben", text, isOwn = text == "ich") }

    private fun forum(vararg texts: String) {
        repository.chats = mapOf("Forum" to messages(*texts))
    }

    @Test
    fun onlyShowsMessagesThatCameLater() = runTest {
        news.enable(true)
        forum("alt")
        news.check()
        assertEquals(emptyList(), delivery.messages)
        forum("alt", "neu")
        news.check()
        news.check()
        assertEquals(listOf("Runde: Forum\nBen: neu"), delivery.messages)
    }

    @Test
    fun showsTheFirstMessageOfAnEmptyChat() = runTest {
        news.enable(true)
        forum()
        news.check()
        forum("hallo")
        news.check()
        assertEquals(listOf("Runde: Forum\nBen: hallo"), delivery.messages)
    }

    @Test
    fun leavesOutOwnMessagesAndSumsUpMany() = runTest {
        news.enable(true)
        forum("a")
        news.check()
        forum("a", "ich")
        news.check()
        assertEquals(emptyList(), delivery.messages)
        forum("a", "ich", "b", "c", "d", "e")
        news.check()
        assertEquals(listOf("Runde: Forum\n4 neue Nachrichten\nBen: c\nBen: d\nBen: e"), delivery.messages)
    }

    @Test
    fun staysSilentWhileSwitchedOffAndStartsOverAfterwards() = runTest {
        forum("a")
        news.check()
        news.enable(true)
        news.check()
        news.enable(false)
        forum("a", "b")
        news.check()
        news.enable(true)
        news.check()
        assertEquals(emptyList(), delivery.messages)
    }

    @Test
    fun keepsQuietAboutWhatTheUserReadsOrMuted(): Unit = runTest {
        news.enable(true)
        forum("a")
        news.check()
        val reads = ChatReads(settings)
        reads.markRead("runde-Forum", 2)
        forum("a", "b")
        news.check()
        ChatReads.visible = "runde-Forum"
        forum("a", "b", "c")
        news.check()
        ChatReads.visible = null
        reads.setMuted("runde-Forum", true)
        forum("a", "b", "c", "d")
        news.check()
        assertEquals(emptyList(), delivery.messages)
        reads.setMuted("runde-Forum", false)
        forum("a", "b", "c", "d", "e")
        news.check()
        assertEquals(listOf("Runde: Forum\nBen: e"), delivery.messages)
    }

    @Test
    fun tellsAboutAChatThatSomebodyStarted(): Unit = runTest {
        news.enable(true)
        forum("a")
        news.check()
        repository.chats += "Ben" to messages("hi")
        news.check()
        assertEquals(listOf("Runde: Ben\nBen: hi"), delivery.messages)
    }
}
