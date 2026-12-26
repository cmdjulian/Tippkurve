package io.github.cmdjulian.tippkurve.kicktipp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Access to the user's prediction groups. A null matchday or season means the current one. */
interface KicktippRepository {
    suspend fun communities(): List<Community>
    suspend fun ownTips(community: String, matchday: Int? = null): OwnTips

    /**
     * Saves [tips] by match id, leaves all others as they are, and returns what Kicktipp has stored afterwards.
     * Null deletes a tip.
     */
    suspend fun saveTips(community: String, matchday: Int, tips: Map<String, Score?>): OwnTips

    /** The same for the options picked in [BonusChoice.field]. */
    suspend fun saveBonusTips(community: String, answers: Map<String, String?>): List<OwnBonusTip>

    suspend fun overview(community: String, matchday: Int? = null, season: Season? = null): MatchdayOverview
    suspend fun bonusTips(community: String, season: Season? = null): List<BonusTip>
    suspend fun leagueTable(community: String): LeagueTable?
    suspend fun tipRules(community: String, season: Season? = null): List<TipRule>
    suspend fun seasonOverview(community: String, season: Season? = null): SeasonOverview
    suspend fun archivedSeasons(community: String, latestId: String): List<Season>
    suspend fun chats(community: String): List<Chat>

    /** Only the latest ones, because Kicktipp loads older messages while scrolling. */
    suspend fun chatMessages(community: String, chatId: String): List<ChatMessage>
}

private const val UPCOMING_MATCHDAYS = 2

/** The next matchdays, starting with the current one. */
internal suspend fun KicktippRepository.upcomingTips(community: String): List<OwnTips> {
    val current = ownTips(community)
    val upcoming = mutableListOf(current)
    for (matchday in current.matchday + 1..current.matchday + UPCOMING_MATCHDAYS) {
        val next = ownTips(community, matchday)
        // Past the end of the season Kicktipp answers with a matchday that is already known.
        if (next.tips.isEmpty() || upcoming.any { it.tips == next.tips }) break
        upcoming += next
    }
    return upcoming
}

internal class WebKicktippRepository(private val http: KicktippHttp = KicktippHttp()) : KicktippRepository {
    override suspend fun communities(): List<Community> = parse(http.page("/info/profil/meinetipprunden"), KicktippParser::communities)

    override suspend fun ownTips(community: String, matchday: Int?): OwnTips {
        val html = http.page("/$community/tippabgabe${query(matchday)}")
        parse(html, KicktippParser::ownTips)?.let { return it }
        // Kicktipp reopens the last used tab, which can be the bonus questions. Ask for the matches explicitly.
        val current = matchday ?: parse(html, KicktippParser::currentMatchday)
        return parse(http.page("/$community/tippabgabe${query(current)}"), KicktippParser::ownTips)
            ?: OwnTips(current, emptyList(), isAdmin = parse(html, KicktippParser::isAdmin))
    }

    override suspend fun saveTips(community: String, matchday: Int, tips: Map<String, Score?>): OwnTips {
        submit(
            community,
            path = "/$community/tippabgabe${query(matchday)}",
            changes = tips.flatMap { (id, score) ->
                listOf(
                    "spieltippForms[$id].heimTipp" to score?.home?.toString().orEmpty(),
                    "spieltippForms[$id].gastTipp" to score?.away?.toString().orEmpty(),
                )
            }.toMap(),
            matchday = matchday,
        )
        val saved = ownTips(community, matchday)
        val stored = saved.tips.filter { it.id != null }.associate { it.id to it.tip }
        if (tips.any { (id, score) -> id !in stored || stored[id] != score }) throw KicktippException.TipsNotSaved()
        return saved
    }

    override suspend fun saveBonusTips(community: String, answers: Map<String, String?>): List<OwnBonusTip> {
        val path = "/$community/tippabgabe?bonus=true"
        submit(community, path, answers.mapValues { it.value ?: NO_ANSWER })
        val saved = parse(http.page(path), KicktippParser::ownBonusTips)
        val stored = saved.flatMap(OwnBonusTip::choices).associate { it.field to it.selected }
        if (answers.any { (field, value) -> field !in stored || stored[field] != value }) throw KicktippException.TipsNotSaved()
        return saved
    }

    /** The form contains everything, so a fresh one keeps tips that were changed somewhere else in the meantime. */
    private suspend fun submit(community: String, path: String, changes: Map<String, String>, matchday: Int? = null) {
        val form = parse(http.page(path)) { KicktippParser.tipForm(it, changes) } ?: throw KicktippException.TipsClosed()
        if (matchday != null && form.matchday != matchday) throw KicktippException.UnexpectedPage()
        if (form.action != "/$community/tippabgabe") throw KicktippException.UnexpectedPage()
        http.submit(form.action, form.fields)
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

    override suspend fun chats(community: String): List<Chat> = parse(http.page("/$community/chatliste"), KicktippParser::chats)

    override suspend fun chatMessages(community: String, chatId: String): List<ChatMessage> =
        parse(http.page("/$community/chat?chatId=$chatId"), KicktippParser::chatMessages)

    private suspend fun groupPage(community: String, page: String, season: Season?, parameter: String?): String {
        val query = listOfNotNull(season?.let { "tippsaisonId=${it.id}" }, parameter).joinToString("&")
        val path = "/$community/$page" + if (query.isEmpty()) "" else "?$query"
        return if (season == null) http.page(path) else http.archivePage(community, path)
    }

    private fun query(matchday: Int?) = matchday?.let { "?spieltagIndex=$it" }.orEmpty()

    private suspend fun <T> parse(html: String, parser: (String) -> T): T = withContext(Dispatchers.Default) { parser(html) }
}
