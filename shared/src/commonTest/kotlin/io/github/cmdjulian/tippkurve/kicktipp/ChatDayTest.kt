package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.race.parseKickoff
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

class ChatDayTest {
    @Test
    fun replacesWordsWithTheDate() {
        val now = Instant.parse("2027-01-01T00:10:00Z")
        assertEquals("01.01.2027", chatDay(" Heute ", now))
        assertEquals("31.12.2026", chatDay("Gestern", now))
        assertEquals("30.08.2026", chatDay("30.08.2026", now))
    }

    /** Without a time, the inbox would leave the message out. */
    @Test
    fun knowsTheTimeOfMessagesFromToday() {
        val html = """<div class="daterow"><div class="tagbox">Heute</div></div><div data-nachrichtid="5" class="nachrichtrow left">
            <div class="absender">Dora</div><div class="time">22:17</div><div class="text"><pre>Hallo</pre></div></div>"""
        assertNotNull(parseKickoff(KicktippParser.chatMessages(html).single().time))
    }
}
