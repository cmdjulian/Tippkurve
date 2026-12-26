package io.github.cmdjulian.tippkurve.race

import io.github.cmdjulian.tippkurve.kicktipp.MatchResult
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private val kickoffPattern = Regex("""(\d{2})\.(\d{2})\.(\d{2}) (\d{2}):(\d{2})""")

internal fun parseKickoff(text: String): Instant? {
    val (day, month, year, hour, minute) = kickoffPattern.find(text)?.destructured ?: return null
    return Instant.parseOrNull("20$year-$month-${day}T$hour:$minute:00Z")
}

/** The year in which the season began. */
internal fun seasonOf(date: Instant): Int {
    val (year, month) = date.toString().split('-').let { it[0].toInt() to it[1].toInt() }
    return if (month >= 7) year else year - 1
}

/**
 * The leagues that may contain a match on this date, most likely first. OpenLigaDB has no fixed names,
 * so some competitions are listed under several shortcuts.
 */
internal fun leaguesFor(kickoff: Instant): List<League> {
    val (year, month) = kickoff.toString().split('-').let { it[0].toInt() to it[1].toInt() }
    val season = seasonOf(kickoff)
    val short = (year % 100).toString().padStart(2, '0')
    val tournaments = if (month in 6..7) listOf("wm$short", "wm$year", "em", "em$year").map { League(it, year) } else emptyList()
    return tournaments + listOf(
        "bl1", "dfb", "ucl", "bl2", "pl", "uel$season", "uecl$season", "uel", "ucl$season", "ch1", "epl", "bl3",
    ).map { League(it, season) }
}

/** Finds the same match although both sites spell team names differently, such as "SV Elversberg" and "SV 07 Elversberg". */
internal fun findMatch(match: MatchResult, candidates: List<LeagueMatch>): LeagueMatch? {
    val kickoff = parseKickoff(match.kickoff) ?: return null
    return candidates
        .filter { (it.kickoff - kickoff).absoluteValue <= 24.hours }
        .map { it to similarity(match.home, it.home) + similarity(match.away, it.away) }
        .filter { (_, similarity) -> similarity >= MIN_SIMILARITY }
        .maxByOrNull { (_, similarity) -> similarity }
        ?.first
}

/** For a match that was moved to another day: the same two teams at the same ground. */
internal fun findPairing(match: MatchResult, candidates: List<LeagueMatch>): LeagueMatch? = candidates
    .map { it to minOf(similarity(match.home, it.home), similarity(match.away, it.away)) }
    .filter { (_, similarity) -> similarity >= MIN_TEAM_SIMILARITY }
    .maxByOrNull { (_, similarity) -> similarity }
    ?.first

private const val MIN_TEAM_SIMILARITY = 0.6
private const val MIN_SIMILARITY = 0.9
private val umlauts =
    mapOf('ä' to "ae", 'ö' to "oe", 'ü' to "ue", 'ß' to "ss", 'é' to "e", 'è' to "e", 'ç' to "c", 'ø' to "o", 'á' to "a", 'ã' to "a", 'í' to "i", 'ó' to "o")

/** From 0 for nothing in common to 1. Long words count more, because short ones are mostly "FC" or "SV". */
internal fun similarity(first: String, second: String): Double {
    val a = words(first)
    val b = words(second)
    if (a.isEmpty() || b.isEmpty()) return 0.0
    if (a == b) return 1.0
    fun matched(words: Set<String>, others: Set<String>) = words
        .filter { word -> others.any { it == word || (minOf(it.length, word.length) >= 3 && (it.startsWith(word) || word.startsWith(it))) } }
        .sumOf(String::length)
    return (matched(a, b) + matched(b, a)).toDouble() / (a.sumOf(String::length) + b.sumOf(String::length))
}

private fun words(name: String): Set<String> = name.lowercase()
    .map { umlauts[it] ?: it.toString() }.joinToString("")
    .split(Regex("[^a-z]+"))
    .filter { it.length >= 3 }
    .toSet()
