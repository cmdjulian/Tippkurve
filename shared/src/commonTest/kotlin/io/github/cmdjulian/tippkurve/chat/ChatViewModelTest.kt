package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import io.github.cmdjulian.tippkurve.reminder.MapSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatViewModelTest {
    private val kicktipp = FakeChats()
    private val reads = ChatReads(MapSettings())
    private val forum = ChatRef("Forum", "7")
    private val state get() = model.state.value
    private lateinit var model: ChatViewModel

    private fun test(block: suspend TestScope.() -> Unit): Unit = runTest {
        model = create(this)
        block()
    }

    private fun create(scope: TestScope) = ChatViewModel("runde", reads, ChatRepository("runde", kicktipp.http), CoroutineScope(scope.coroutineContext + Job()))

    private fun type(text: String, chat: ChatRef = forum) = model.draft(chat).setTextAndPlaceCursorAtEnd(text)

    private fun draft(chat: ChatRef = forum) = model.draft(chat).text.toString()

    @AfterTest
    fun forgetTheOpenChat() {
        ChatReads.visible = null
    }

    @Test
    fun countsOnlyWhatCameLater() = test {
        model.loadList().join()
        assertEquals(listOf("Forum", "Carla", "Mitteilungen"), state.chats?.map { it.title })
        assertEquals(emptyMap(), state.unread)
        kicktipp.add("8", FakeMessage(20, "Carla", "Hey"))
        kicktipp.add("8", FakeMessage(21, "Carla", "Bist du da?"))
        kicktipp.add("7", FakeMessage(22, "Ich", "vom Handy", isOwn = true))
        model.loadList().join()
        assertEquals(mapOf("8" to 2), state.unread)
        // A chat that somebody has just started is new as well.
        kicktipp.chats["6"] = FakeChat("Emil", mutableListOf(FakeMessage(23, "Emil", "Hi")))
        model.loadList().join()
        assertEquals(mapOf("8" to 2, "6" to 1), state.unread)
        model.setReading(true)
        model.open(ChatRef("Carla", "8")).join()
        assertEquals(mapOf("6" to 1), state.unread)
        assertTrue(reads.isRead("8", 21))
        assertEquals("8", ChatReads.visible)
        model.close()
        model.loadList().join()
        assertEquals(mapOf("6" to 1), state.unread)
        assertNull(ChatReads.visible)
    }

    @Test
    fun doesNotCountAsReadInTheBackground() = test {
        model.loadList().join()
        model.setReading(true)
        model.open(forum).join()
        model.setReading(false)
        kicktipp.add("7", FakeMessage(30, "Ben", "Neu"))
        model.loadChat().join()
        assertFalse(reads.isRead("7", 30))
        model.setReading(true)
        assertTrue(reads.isRead("7", 30))
    }

    @Test
    fun sendsOnceAndKeepsWhatIsTypedMeanwhile() = test {
        model.open(forum).join()
        assertNull(model.send())
        type(" Los geht's ")
        val sending = assertNotNull(model.send())
        assertNull(model.send())
        // Neither does leaving the chat allow it.
        model.open(ChatRef("Carla", "8"))
        model.open(forum)
        assertNull(model.send())
        type("Los geht's\nund weiter")
        sending.join()
        assertEquals(listOf("7" to "Los geht's"), kicktipp.posts)
        assertEquals("und weiter", draft())
        assertEquals(false to null, state.open?.isSending to state.open?.failure)
        assertEquals("Los geht's", state.open?.content?.lines?.first()?.text)
    }

    @Test
    fun keepsTheMessageIfSendingFails() = test {
        model.open(forum).join()
        kicktipp.rejects = true
        type("Hallo?")
        model.send()?.join()
        assertEquals("Hallo?", draft())
        assertEquals("Kicktipp hat die Nachricht nicht übernommen.", state.open?.failure)
        assertEquals(false, state.open?.isSending)
        // Even if the app is closed.
        assertEquals("Hallo?", create(this).draft(forum).text.toString())
    }

    @Test
    fun noticesThatAMessageArrivedAfterAll() = test {
        model.open(forum).join()
        kicktipp.breaksAfterPost = true
        type("Kommt das an?")
        model.send()?.join()
        assertEquals("Kommt das an?", draft())
        assertTrue(state.open?.failure.orEmpty().startsWith("Unklar"))
        kicktipp.isOffline = false
        model.loadChat().join()
        assertEquals("" to null, draft() to state.open?.failure)
        assertEquals(1, kicktipp.posts.size)
    }

    @Test
    fun doesNotSendTwiceAfterARestart() = test {
        model.open(forum).join()
        kicktipp.breaksAfterPost = true
        type("Kommt das an?")
        model.send()?.join()
        kicktipp.isOffline = false
        model = create(this)
        model.open(forum).join()
        assertEquals("", draft())
        assertEquals(1, kicktipp.posts.size)
    }

    @Test
    fun keepsAnotherMessageThatStartsLikeTheOneBefore() = test {
        model.open(forum).join()
        kicktipp.breaksAfterPost = true
        type("Ja")
        model.send()?.join()
        type("Jawohl")
        kicktipp.isOffline = false
        model.loadChat().join()
        assertEquals("Jawohl", draft())
    }

    @Test
    fun keepsWhatWasTypedBeforeAMemberStartedTheChat() = test {
        val dora = ChatRef("Dora", memberId = "70")
        reads.saveDraft(dora.query, "Hallo Dora")
        type("Bis morgen", ChatRef("Dora", "10"))
        kicktipp.chats["10"] = FakeChat("Dora", mutableListOf(FakeMessage(20, "Dora", "Hi")))
        kicktipp.existingChat = "10"
        model.open(dora).join()
        assertEquals("10", state.open?.ref?.chatId)
        assertEquals("Hallo Dora\nBis morgen", draft(ChatRef("Dora", "10")))
        assertEquals("Hallo Dora\nBis morgen" to "", reads.draft("chatId=10") to reads.draft(dora.query))
    }

    @Test
    fun oneBrokenChatDoesNotHideTheOthers() = test {
        model.loadList().join()
        kicktipp.broken = "7"
        kicktipp.add("7", FakeMessage(20, "Ben", "Hey"))
        kicktipp.add("8", FakeMessage(21, "Carla", "Hey"))
        model.loadList().join()
        assertEquals(mapOf("8" to 1) to null, state.unread to state.error)
    }

    @Test
    fun turnsAMemberIntoAChat() = test {
        model.loadContacts().join()
        val dora = assertNotNull(state.contacts).members.single()
        model.open(dora).join()
        type("Hi Dora", dora)
        model.send()?.join()
        assertEquals("10", state.open?.ref?.chatId)
        assertEquals(false, state.open?.isSending)
        assertEquals("" to 1, draft(assertNotNull(state.open).ref) to state.open?.content?.lines?.size)
    }

    @Test
    fun remembersMutedChats() = test {
        assertNull(model.switchMute())
        model.open(forum).join()
        model.switchMute()?.join()
        assertEquals(setOf("7"), state.muted)
        assertEquals(setOf("7"), reads.muted)
        kicktipp.ignoresMute = true
        model.switchMute()?.join()
        assertEquals(setOf("7"), state.muted)
        assertEquals("Kicktipp hat das nicht bestätigt.", state.open?.failure)
        assertEquals(false, state.open?.isMuting)
    }

    @Test
    fun keepsTheMessagesWithoutAConnection() = test {
        model.open(forum).join()
        kicktipp.isOffline = true
        model.loadChat().join()
        model.loadList().join()
        model.loadContacts().join()
        assertEquals(2, state.open?.content?.lines?.size)
        assertNotNull(state.open?.error)
        assertNotNull(state.error)
        assertNotNull(state.contactsError)
        kicktipp.isOffline = false
        kicktipp.isLoggedOut = true
        type("Noch nicht fertig")
        model.loadChat().join()
        assertTrue(state.sessionExpired)
        model.saveDraft(forum)
        assertEquals("Noch nicht fertig", reads.draft(forum.query))
        reads.clear()
        assertEquals("", reads.draft(forum.query))
    }
}
