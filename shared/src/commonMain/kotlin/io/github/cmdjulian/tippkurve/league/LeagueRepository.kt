package io.github.cmdjulian.tippkurve.league

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.github.cmdjulian.tippkurve.kicktipp.KicktippParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fixtures, tables and rules of [community]. A null [archivedSeasonId] is the current season. */
internal class LeagueRepository(private val community: String, private val archivedSeasonId: String?, private val http: KicktippHttp = KicktippHttp()) {
    /** A null [matchday] is the one that Kicktipp opens by itself. [seasonId] is [FixtureDay.seasonId], once it is known. */
    suspend fun fixtures(matchday: Int?, seasonId: String?): FixtureDay {
        val html = page(fixturesPath(matchday, seasonId))
        parse(html, LeagueParser::fixtures)?.let { return it }
        // Kicktipp may open the bonus questions instead. Ask for the matches explicitly.
        val current = matchday ?: parse(html, KicktippParser::currentMatchday)
        return parse(page(fixturesPath(current, seasonId)), LeagueParser::fixtures) ?: throw KicktippException.UnexpectedPage()
    }

    private fun fixturesPath(matchday: Int?, seasonId: String?) = "/$community/tippspielplan" + if (matchday == null) {
        ""
    } else {
        "?" + (archivedSeasonId ?: seasonId)?.let { "tippsaisonId=$it&" }.orEmpty() + "spieltagIndex=$matchday"
    }

    /** [path] is a [TableLink.path], or null for the table that Kicktipp opens by itself. */
    suspend fun tables(path: String?): LeagueTables {
        val target = path ?: "/$community/tabellen"
        return parse(page(target)) { LeagueParser.tables(it, target) }
    }

    /** The rules of the group, or the explanation at [RuleSection.explanationPath]. */
    suspend fun rules(explanationPath: String? = null): List<RuleSection> {
        val path = explanationPath ?: "/$community/spielregeln"
        return parse(page(path)) { LeagueParser.rules(it, path) }
    }

    private suspend fun page(path: String): String {
        // Links come from a page, and must not lead out of the group.
        if (!path.startsWith("/$community/")) throw KicktippException.UnexpectedPage()
        if (archivedSeasonId == null) return http.page(path)
        // The archive is closed after every request, so each one has to name the season again.
        val archivePath = if ("tippsaisonId=" in path) path else path + (if ('?' in path) "&" else "?") + "tippsaisonId=$archivedSeasonId"
        return http.archivePage(community, archivePath)
    }

    private suspend fun <T> parse(html: String, parser: (String) -> T): T = withContext(Dispatchers.Default) { parser(html) }
}
