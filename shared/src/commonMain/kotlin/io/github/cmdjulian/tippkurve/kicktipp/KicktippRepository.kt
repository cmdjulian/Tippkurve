package io.github.cmdjulian.tippkurve.kicktipp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read-only access to the user's prediction groups. A null matchday or season means the current one. */
interface KicktippRepository {
    suspend fun communities(): List<Community>
    suspend fun ownTips(community: String, matchday: Int? = null): OwnTips
    suspend fun overview(community: String, matchday: Int? = null, season: Season? = null): MatchdayOverview
    suspend fun bonusTips(community: String, season: Season? = null): List<BonusTip>
    suspend fun leagueTable(community: String): LeagueTable?
    suspend fun tipRules(community: String, season: Season? = null): List<TipRule>
    suspend fun seasonOverview(community: String, season: Season? = null): SeasonOverview
    suspend fun archivedSeasons(community: String, latestId: String): List<Season>
}

internal class WebKicktippRepository(private val http: KicktippHttp = KicktippHttp()) : KicktippRepository {
    override suspend fun communities(): List<Community> =
        parse(http.page("/info/profil/meinetipprunden"), KicktippParser::communities)

    override suspend fun ownTips(community: String, matchday: Int?): OwnTips {
        val html = http.page("/$community/tippabgabe${query(matchday)}")
        parse(html, KicktippParser::ownTips)?.let { return it }
        // Kicktipp reopens the last used tab, which can be the bonus questions. Ask for the matches explicitly.
        val current = matchday ?: parse(html, KicktippParser::currentMatchday)
        return parse(http.page("/$community/tippabgabe${query(current)}"), KicktippParser::ownTips)
            ?: OwnTips(current, emptyList())
    }

    override suspend fun overview(community: String, matchday: Int?, season: Season?): MatchdayOverview =
        parse(groupPage(community, "tippuebersicht", season, matchday?.let { "spieltagIndex=$it" }), KicktippParser::overview)

    override suspend fun bonusTips(community: String, season: Season?): List<BonusTip> {
        val own = if (season == null) {
            parse(http.page("/$community/tippabgabe?bonus=true"), KicktippParser::ownBonusTips)
                .ifEmpty { return emptyList() }
        } else {
            emptyList()
        }
        val questions = parse(groupPage(community, "tippuebersicht", season, "bonus=true"), KicktippParser::bonusQuestions)
        if (season != null) return questions.map { BonusTip(own = null, question = it) }
        return own.map { tip -> BonusTip(tip, questions.find { it.question == tip.question }) }
    }

    override suspend fun leagueTable(community: String): LeagueTable? {
        val teams = parse(http.page("/$community/tabellen"), KicktippParser::leagueTeams)
        if (teams.isNullOrEmpty()) return null
        return LeagueTable(teams, parse(http.page("/$community/spielregeln"), KicktippParser::bonusPointsPerAnswer))
    }

    override suspend fun tipRules(community: String, season: Season?): List<TipRule> =
        parse(groupPage(community, "spielregeln", season, null), KicktippParser::tipRules)

    override suspend fun seasonOverview(community: String, season: Season?): SeasonOverview =
        parse(groupPage(community, "gesamtuebersicht", season, "ansicht=spieltagspunkte"), KicktippParser::seasonOverview)

    override suspend fun archivedSeasons(community: String, latestId: String): List<Season> {
        val html = http.archivePage(community, "/$community/gesamtuebersicht?tippsaisonId=$latestId")
        return parse(html) { KicktippParser.archivedSeasons(it, latestId) }
    }

    private suspend fun groupPage(community: String, page: String, season: Season?, parameter: String?): String {
        val query = listOfNotNull(season?.let { "tippsaisonId=${it.id}" }, parameter).joinToString("&")
        val path = "/$community/$page" + if (query.isEmpty()) "" else "?$query"
        return if (season == null) http.page(path) else http.archivePage(community, path)
    }

    private fun query(matchday: Int?) = matchday?.let { "?spieltagIndex=$it" }.orEmpty()

    private suspend fun <T> parse(html: String, parser: (String) -> T): T =
        withContext(Dispatchers.Default) { parser(html) }
}
