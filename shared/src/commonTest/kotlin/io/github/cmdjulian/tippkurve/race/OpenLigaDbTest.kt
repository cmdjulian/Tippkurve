package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.bonus.CoachChange
import io.github.cmdjulian.tippkurve.bonus.CoachChanges
import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenLigaDbTest {
    private val requests = mutableListOf<String>()
    private var status = HttpStatusCode.OK
    private var body = """[{"matchDateTime":"2026-12-19T15:30:00","matchIsFinished":true,"team1":{"teamName":"Köln","teamId":1},
        "team2":{"teamName":"Mainz","teamId":2},"matchResults":[{"pointsTeam1":1,"pointsTeam2":0}],
        "goals":[{"matchMinute":12,"scoreTeam1":1,"scoreTeam2":0}]}]"""
    private val client = HttpClient(
        MockEngine { request ->
            requests += request.url.toString()
            respond(body, status)
        },
    )
    private val openLigaDb = OpenLigaDb(client)
    private val league = League("bl1", 2026)

    @Test
    fun asksOnceUnlessItHasToBeFresh() = runTest {
        assertEquals(listOf(Goal(12, Score(1, 0))), openLigaDb.matches(league).single().goals)
        openLigaDb.matches(league)
        assertEquals(listOf("https://api.openligadb.de/getmatchdata/bl1/2026"), requests)
        openLigaDb.matches(league, fresh = true)
        assertEquals(2, requests.size)
    }

    @Test
    fun keepsWhatItKnowsDuringAnOutage() = runTest {
        openLigaDb.matches(league)
        status = HttpStatusCode.InternalServerError
        assertEquals(1, openLigaDb.matches(league, fresh = true).size)
        status = HttpStatusCode.OK
        body = "no json"
        assertEquals(1, openLigaDb.matches(league, fresh = true).size)
    }

    @Test
    fun knowsNothingAboutAnUnknownLeague() = runTest {
        status = HttpStatusCode.NotFound
        assertEquals(emptyList(), openLigaDb.matches(league))
        assertNull(openLigaDb.duels(1, 2))
    }

    @Test
    fun readsCoachChangesFromWikipedia() = runTest {
        body = """{"parse":{"wikitext":"{|\n|+ Trainerwechsel\n|-\n| 5\n| Mainz 05\n|}"}}"""
        assertEquals(listOf(CoachChange(5, "Mainz 05")), CoachChanges(client).of(2026))
        body = "no json"
        assertEquals(emptyList(), CoachChanges(client).of(2026))
    }
}
