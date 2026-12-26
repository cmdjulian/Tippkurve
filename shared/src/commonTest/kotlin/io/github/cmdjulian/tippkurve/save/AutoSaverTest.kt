package io.github.cmdjulian.tippkurve.save

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSaverTest {
    private val requests = mutableListOf<Pair<Int, Map<String, String>>>()
    private val status = mutableMapOf<String, SaveStatus?>()

    private fun TestScope.saver(save: suspend (Map<String, String>) -> Unit = {}) = AutoSaver<Int, String, String>(
        scope = this,
        save = { group, tips ->
            requests += group to tips
            delay(1000)
            save(tips)
        },
        describe = { it.message.orEmpty() },
        onStatus = { _, key, new -> status[key] = new },
    )

    @Test
    fun waitsForTheLastChange(): Unit = runTest {
        val saver = saver()
        saver.change(1, "a", "1:0")
        advanceTimeBy(2000)
        saver.change(1, "a", "2:0")
        advanceTimeBy(2000)
        assertEquals(emptyList(), requests)
        advanceUntilIdle()
        assertEquals(listOf(1 to mapOf("a" to "2:0")), requests)
        assertEquals<SaveStatus?>(SaveStatus.Saved, status["a"])
    }

    @Test
    fun savesTogetherWhatIsReady(): Unit = runTest {
        val saver = saver()
        saver.change(1, "a", "1:0")
        saver.change(2, "b", "1:1")
        saver.change(1, "c", "2:2")
        saver.change(1, "d", "0:0")
        saver.cancel(1, "d")
        saver.finish()
        assertEquals(listOf(1 to mapOf("a" to "1:0", "c" to "2:2"), 2 to mapOf("b" to "1:1")), requests)
        assertEquals(null, status["d"])
    }

    @Test
    fun keepsAChangeMadeWhileSaving(): Unit = runTest {
        val saver = saver()
        saver.change(1, "a", "1:0")
        advanceTimeBy(3000) // The first request is on its way.
        saver.change(1, "a", "3:0")
        advanceTimeBy(1000)
        assertEquals<SaveStatus?>(SaveStatus.Waiting(2), status["a"])
        advanceUntilIdle()
        assertEquals(listOf("1:0", "3:0"), requests.map { it.second["a"] })
    }

    @Test
    fun savesTheOthersIfOneIsTooLate(): Unit = runTest {
        val saver = saver { if ("late" in it) throw KicktippException.TipsClosed() }
        saver.change(1, "late", "1:0")
        saver.change(1, "ok", "1:1")
        advanceUntilIdle()
        assertEquals<SaveStatus?>(SaveStatus.Failed("Die Tippzeit ist vorbei, nicht gespeichert."), status["late"])
        assertEquals<SaveStatus?>(SaveStatus.Saved, status["ok"])
    }

    @Test
    fun triesAgain(): Unit = runTest {
        var online = false
        val saver = saver { if (!online) error("offline") }
        saver.change(1, "a", "1:0")
        advanceUntilIdle()
        assertEquals<SaveStatus?>(SaveStatus.Failed("offline"), status["a"])
        online = true
        saver.saveNow()
        advanceUntilIdle()
        assertEquals<SaveStatus?>(SaveStatus.Saved, status["a"])
    }
}
