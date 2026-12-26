package io.github.cmdjulian.tippkurve.duel

import io.github.cmdjulian.tippkurve.kicktipp.Score
import io.github.cmdjulian.tippkurve.kicktipp.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class DuelsTest {
    private val now = Instant.parse("2026-12-25T12:00:00Z")

    private fun match(date: String, league: String, home: Int, results: String, finished: Boolean = true, group: String = "5. Spieltag") =
        """{"matchDateTime":"$date","leagueShortcut":"$league","leagueSeason":2025,"matchIsFinished":$finished,
            "group":{"groupName":"$group"},"team1":{"teamId":$home},"team2":{"teamId":${41 - home}},"matchResults":[$results]}"""

    private fun result(type: Int, name: String, home: Int, away: Int) =
        """{"resultTypeID":$type,"resultName":"$name","pointsTeam1":$home,"pointsTeam2":$away}"""

    private val json = listOf(
        match("2025-09-26T20:30:00", "bl1nf", 40, result(2, "Endergebnis", 9, 9)),
        match("2025-09-26T20:30:00", "bl12025", 40, result(2, "Endergebnis", 8, 8)),
        match("2025-09-26T20:30:00", "bl1", 40, result(1, "Halbzeit", 2, 0) + "," + result(2, "Endergebnis", 4, 1)),
        match("2024-02-01T20:45:00", "dfb", 1, result(5, "Elfmeterschießen", 9, 8) + "," + result(2, "Endergebnis", 3, 3), group = "Achtelfinale"),
        match("2025-06-07T15:30:00", "mwtl1", 1, result(2, "Endergebnis", 1, 0)),
        match("2003-12-06T15:30:00", "bl1", 1, "", finished = false),
        match("2027-04-24T15:30:00", "bl1", 1, "", finished = false),
    ).joinToString(",", "[", "]")

    @Test
    fun keepsRealAndFinishedMatchesOnce() {
        val record = parseDuels(json, now)
        assertEquals(
            listOf(
                Duel(Instant.parse("2025-09-26T20:30:00Z"), 40, Score(4, 1), Decision.Regular, "bl1", 2025, 5),
                Duel(Instant.parse("2024-02-01T20:45:00Z"), 1, Score(9, 8), Decision.Penalties, "dfb", 2025, null),
            ),
            record.duels,
        )
        assertEquals(Instant.parse("2027-04-24T15:30:00Z"), record.next)
        assertEquals(listOf("Bundesliga", "DFB-Pokal"), record.duels.map(Duel::competition))
    }

    @Test
    fun survivesStorage() {
        val record = parseDuels(json, now)
        assertEquals(record, decodeDuels(record.encode()))
        assertEquals(DuelRecord(emptyList(), null), decodeDuels(DuelRecord(emptyList(), null).encode()))
        assertNull(decodeDuels("1\nbroken"))
    }

    @Test
    fun countsFromTheViewOfTheHomeTeam() {
        val history = DuelHistory(homeId = 40, parseDuels(json, now).duels)
        assertEquals(Triple(1, 0, 1), Triple(history.wins, history.draws, history.losses))
    }

    @Test
    fun readsTheYearOfASeason() {
        assertEquals(2025, Season("7", "Bundesliga 2025/26").startYear)
        assertNull(Season("7", "Weltmeisterschaft 2026").startYear)
        assertNull(Season("7", "Letzte Saison").startYear)
    }
}
