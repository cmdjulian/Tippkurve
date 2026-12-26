package io.github.cmdjulian.tippkurve.kicktipp

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element

/** The only place that knows Kicktipp's markup. */
internal object KicktippParser {
    private val scorePattern = Regex("""(\d+)\s*:\s*(\d+)""")
    private val quotaPattern = Regex("""(\d+)\s*-\s*(\d+)\s*-\s*(\d+)""")
    private val formId = Regex("""^spieltippForms\[(\d+)]""")
    private val numberPattern = Regex("""\d+""")
    private val matchdayParameter = Regex("""spieltagIndex=(\d+)""")
    private const val HIDDEN_TIP = "-:-"
    private const val RANKING_ROWS = "table#ranking > tbody > tr[data-teilnehmer-id]"
    private val seasonParameter = Regex("""tippsaisonId=(\d+)""")
    private val tagPattern = Regex("<[^>]+>")
    private val questionParameter = Regex("""tippfrageId=(\d+)""")
    private val communityPath = Regex("""^/([^/?#]+)/?$""")
    private val reservedPaths = setOf("info", "service")

    /** Without deleted groups and those the user has left, which the profile still lists below a heading of their own. */
    fun withoutFormerGroups(html: String): Document = Ksoup.parse(html).apply { select("h2:contains(Ehemalige) ~ *").remove() }

    fun communities(html: String): List<Community> = withoutFormerGroups(html)
        .select("#kicktipp-content a[href]")
        .mapNotNull { link ->
            val slug = communityPath.find(link.attr("href"))?.groupValues?.get(1) ?: return@mapNotNull null
            val name = (link.selectFirst("div.menu-title-mit-tippglocke") ?: link).text().trim()
            // The menu of the profile only lists groups. Elsewhere, only the name tells a group from other links.
            val isListed = name.isNotEmpty() && link.closest(".pagecontent .menu") != null
            Community(slug, name).takeIf { slug !in reservedPaths && (isListed || normalize(slug) == normalize(name)) }
        }
        .distinctBy(Community::slug)

    /** Returns null if the page shows something else, for example the bonus questions. */
    fun ownTips(html: String): OwnTips? {
        val document = Ksoup.parse(html)
        val table = document.selectFirst("table#tippabgabeSpiele") ?: return null
        var kickoff = ""
        val tips = table.select("tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            if (cells.size < 4) return@mapNotNull null
            // Matches with the same kick-off time only print it once.
            kickoff = cells[0].text().trim().ifEmpty { kickoff }
            val homeInput = cells[3].selectFirst("input[id$=_heimTipp]")
            val awayInput = cells[3].selectFirst("input[id$=_gastTipp]")
            val editable = homeInput != null && awayInput != null
            OwnTip(
                kickoff = kickoff,
                home = cells[1].text().trim(),
                away = cells[2].text().trim(),
                tip = if (homeInput != null && awayInput != null) {
                    scoreOf(homeInput.attr("value"), awayInput.attr("value"))
                } else {
                    score(cells[3])
                },
                editable = editable,
                id = homeInput?.attr("name")?.let { formId.find(it) }?.groupValues?.get(1).takeIf { editable },
            )
        }
        return OwnTips(
            matchday = currentMatchday(document),
            tips = tips,
            title = document.selectFirst(".pagetitle")?.text()?.trim().orEmpty(),
            isAdmin = isAdmin(document),
        )
    }

    /**
     * The form for matches or bonus questions with [changes] by field name filled in.
     * Null if Kicktipp no longer accepts one of them.
     */
    fun tipForm(html: String, changes: Map<String, String>): TipForm? {
        val document = Ksoup.parse(html)
        val form = document.selectFirst("form:has(table#tippabgabeSpiele), form:has(table#tippabgabeFragen)")
            ?: throw KicktippException.UnexpectedPage()
        val fields = form.select("input[name], select[name], button[name]").map { field ->
            val name = field.attr("name")
            val change = changes[name]
            val isPossible = field.tagName() != "select" || field.select("option").any { it.attr("value") == change }
            if (change != null && !isPossible) return null
            name to (change ?: if (field.tagName() == "select") selectedValue(field) else field.attr("value"))
        }
        if (!fields.map { it.first }.containsAll(changes.keys)) return null
        return TipForm(form.attr("action"), currentMatchday(document), fields)
    }

    fun isAdmin(html: String): Boolean = isAdmin(Ksoup.parse(html))

    /** Only whoever manages the group has a link to that area in the menu of every page. */
    private fun isAdmin(document: Document): Boolean = document.select("nav a").any { it.attr("href").endsWith("/spielleiter/") }

    /** Like a browser, which sends the first option if none is selected. */
    private fun selectedValue(select: Element): String = (select.selectFirst("option[selected]") ?: select.selectFirst("option"))?.attr("value").orEmpty()

    fun ownBonusTips(html: String): List<OwnBonusTip> {
        var deadline = ""
        return Ksoup.parse(html).select("table#tippabgabeFragen > tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            if (cells.size < 3) return@mapNotNull null
            deadline = cells[0].text().trim().ifEmpty { deadline }
            // Some groups have another column for the points in between.
            val choices = cells.last().select("select").map { select ->
                BonusChoice(
                    field = select.attr("name"),
                    options = select.select("option").map { BonusOption(it.attr("value"), it.text().trim()) }
                        .filter { it.value !in setOf("", NO_ANSWER) },
                    selected = selectedValue(select).takeUnless { it.isEmpty() || it == NO_ANSWER },
                )
            }
            OwnBonusTip(
                deadline = deadline,
                question = cells[1].text().trim(),
                answers = if (choices.isEmpty()) texts(cells.last()) else choices.mapNotNull(BonusChoice::answer),
                slots = maxOf(choices.size, 1),
                editable = choices.isNotEmpty(),
                choices = choices,
            )
        }
    }

    fun bonusQuestions(html: String): List<BonusQuestion> {
        val document = Ksoup.parse(html)
        // A question with several answers has one ranking column per answer.
        val columns = document.select("table#ranking > thead th.ereignis").map { it.attr("data-frageid") }
        val rankingRows = document.select(RANKING_ROWS)
        var deadline = ""
        return document.select("table#spielplanFragen > tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            if (cells.size < 4) return@mapNotNull null
            deadline = cells[0].text().trim().ifEmpty { deadline }
            val id = questionParameter.find(row.attr("data-url"))?.groupValues?.get(1).orEmpty()
            BonusQuestion(
                id = id,
                deadline = deadline,
                question = cells[1].text().trim(),
                results = texts(cells[3]),
                pointsRule = cells.getOrNull(4)?.text()?.trim().orEmpty(),
                answers = rankingRows.map { participant ->
                    val answerCells = participant.select("td.ereignis")
                        .filterIndexed { index, _ -> columns.getOrNull(index) == id }
                    BonusAnswer(
                        participantId = participant.attr("data-teilnehmer-id"),
                        name = name(participant),
                        answers = answerCells.flatMap(::texts),
                        points = answerCells.sumOf { points(it) },
                        totalPoints = number(participant.selectFirst("td.gesamtpunkte")) ?: 0,
                        correct = answerCells.filter { points(it) > 0 }.flatMap(::texts),
                    )
                },
            )
        }
    }

    fun seasonOverview(html: String): SeasonOverview {
        val document = Ksoup.parse(html)
        if (document.selectFirst("table#ranking") == null) throw KicktippException.UnexpectedPage()
        var position = 0
        val players = document.select(RANKING_ROWS).map { row ->
            position = number(row.selectFirst("td.position")) ?: position
            SeasonPlayer(
                participantId = row.attr("data-teilnehmer-id"),
                position = position,
                name = name(row),
                pointsByMatchday = row.select("td.spieltag[data-index]").mapNotNull { cell ->
                    val matchday = cell.attr("data-index").toIntOrNull() ?: return@mapNotNull null
                    number(cell)?.let { matchday to it }
                }.toMap(),
                bonusPoints = number(row.selectFirst("td.bonus")) ?: 0,
                totalPoints = number(row.selectFirst("td.punkte")) ?: 0,
            )
        }
        val archive = document.select(".menu a[href*=tippsaisonId]").find { "Archiv" in it.text() }
        return SeasonOverview(players, archive?.let(::seasonId))
    }

    fun archivedSeasons(html: String, latestId: String): List<Season> {
        val document = Ksoup.parse(html)
        val seasons = document.select(".dropdowncontent a[href*=tippsaisonId]")
            .mapNotNull { link -> seasonId(link)?.let { Season(it, link.text().trim()) } }
            .distinctBy(Season::id)
        // With a single archived season there is nothing to choose from, so there may be no menu.
        val title = document.selectFirst(".prevnextTitle")?.text()?.trim().orEmpty().ifEmpty { "Letzte Saison" }
        return seasons.ifEmpty { listOf(Season(latestId, title)) }
    }

    private fun seasonId(link: Element): String? = seasonParameter.find(link.attr("href"))?.groupValues?.get(1)

    private fun name(row: Element): String = row.selectFirst(".mg_name")?.text()?.trim().orEmpty()

    private fun points(cell: Element): Int = number(cell.selectFirst("sub.p")) ?: 0

    fun currentMatchday(html: String): Int = currentMatchday(Ksoup.parse(html))

    fun overview(html: String): MatchdayOverview {
        val document = Ksoup.parse(html)
        val matchday = currentMatchday(document)
        var kickoff = ""
        val matches = document.select("table#spielplanSpiele > tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            if (cells.size < 4) return@mapNotNull null
            kickoff = cells[0].text().trim().ifEmpty { kickoff }
            // The group stage of a tournament has another column for the group before the result.
            val result = cells.find { it.hasClass("ergebnis") } ?: cells[3]
            MatchResult(
                kickoff = kickoff,
                home = cells[1].text().trim(),
                away = cells[2].text().trim(),
                score = score(result),
                finished = result.selectFirst(".kicktipp-abpfiff") != null,
                quota = cells.drop(3).firstNotNullOfOrNull { quotaPattern.find(it.text())?.destructured }
                    ?.let { (home, draw, away) -> Quota(home.toInt(), draw.toInt(), away.toInt()) },
            )
        }
        return MatchdayOverview(
            matchday = matchday,
            // Archived seasons show a second menu for the season above the one for the matchday.
            label = document.select(".dropdowncontent .active-true a[href*=spieltagIndex=$matchday]")
                .lastOrNull()?.text()?.trim().orEmpty().ifEmpty { "$matchday. Spieltag" },
            lastMatchday = matchdayLinks(document).maxOrNull() ?: matchday,
            matches = matches,
            ranking = ranking(document),
            teamCodes = teamCodes(document, matches),
            matchdayNames = matchdayNames(document),
        )
    }

    /** The ranking has one column per match, in the same order as the list of matches. */
    private fun teamCodes(document: Document, matches: List<MatchResult>): Map<String, String> {
        val columns = document.select("table#ranking > thead th.ereignis")
            .map { column -> column.select(".headerbox").map { it.text().trim() } }
        if (columns.size != matches.size) return emptyMap()
        return matches.zip(columns).filter { (_, codes) -> codes.size >= 2 }
            .flatMap { (match, codes) -> listOf(codes[0] to match.home, codes[1] to match.away) }
            .toMap()
    }

    /** Null if the group has no league table, or tables of several groups as in a tournament. */
    fun leagueTeams(html: String): List<TableTeam>? {
        val tables = Ksoup.parse(html).select("#kicktipp-content table:has(td.mannschaft)")
        return tables.singleOrNull()?.select("tr:has(td.mannschaft)")?.mapNotNull { row ->
            val team = row.selectFirst("td.mannschaft") ?: return@mapNotNull null
            TableTeam(team.text().trim(), number(team.nextElementSibling()) ?: 0)
        }
    }

    /** All rules for matches on the rules page. A group can use several of them. */
    fun tipRules(html: String): List<TipRule> = Ksoup.parse(html).select("table").mapNotNull { table ->
        val rows = table.select("tbody > tr").map { row -> row.select("td").map { it.text().trim() } }
        val win = rows.find { it.firstOrNull() == "Sieg" }?.drop(1)?.map { it.toIntOrNull() }
        val draw = rows.find { it.firstOrNull() == "Unentschieden" }?.drop(1)?.map { it.toIntOrNull() }
        if (win?.size != 3 || draw?.size != 3) return@mapNotNull null
        TipRule(
            winTendency = win[0] ?: return@mapNotNull null,
            winDifference = win[1] ?: return@mapNotNull null,
            winExact = win[2] ?: return@mapNotNull null,
            drawTendency = draw[0] ?: return@mapNotNull null,
            drawExact = draw[2] ?: return@mapNotNull null,
            // Only this kind of rule has a second table with the limits, right before this one.
            usesQuota = "Minimale Punktzahl" in table.previousElementSibling()?.text().orEmpty(),
        )
    }

    fun chats(html: String): List<Chat> = Ksoup.parse(html).select("#chats .chat").mapNotNull { chat ->
        Chat(
            id = chat.selectFirst("a")?.attr("href")?.substringAfter("chatId=", "")?.substringBefore('&')?.ifEmpty { null } ?: return@mapNotNull null,
            title = chat.selectFirst(".title .text")?.text()?.trim().orEmpty(),
            date = chat.selectFirst(".title .date")?.text()?.trim().orEmpty(),
            preview = chat.selectFirst(".inhalt .text")?.text()?.trim().orEmpty(),
        )
    }

    /** Like in every messenger, the user's own messages are on the right, and the date is above all messages of a day. */
    fun chatMessages(html: String): List<ChatMessage> {
        var date = ""
        return Ksoup.parse(html).select(".daterow, [data-nachrichtid]").mapNotNull { row ->
            if (row.hasClass("daterow")) {
                date = datePattern.find(chatDay(row.text()))?.let { "${it.groupValues[1]}${it.groupValues[2]}" }.orEmpty()
                return@mapNotNull null
            }
            ChatMessage(
                id = row.attr("data-nachrichtid").toLongOrNull() ?: return@mapNotNull null,
                sender = row.selectFirst(".absender")?.text()?.trim().orEmpty(),
                text = row.selectFirst("pre")?.wholeText()?.trim().orEmpty(),
                isOwn = row.hasClass("right"),
                time = if (date.isEmpty()) "" else "$date ${row.selectFirst(".time")?.text()?.trim().orEmpty()}",
            )
        }
    }

    private val datePattern = Regex("""(\d{2}\.\d{2}\.)\d{2}(\d{2})""")

    /** The rules page spells this rule out. With different values it is unclear which one applies to a question. */
    fun bonusPointsPerAnswer(html: String): Int? = Regex("""(\d+) Punkte? gibt es für jeden richtigen Tipp""").findAll(Ksoup.parse(html).text())
        .map { it.groupValues[1].toInt() }.distinct().singleOrNull()

    private fun ranking(document: Document): List<RankingRow> {
        var position = 0
        return document.select(RANKING_ROWS).map { row ->
            // Participants who share a place may leave the cell empty.
            position = number(row.selectFirst("td.position")) ?: position
            val change = row.selectFirst("td.positionsdifferenz")
            val places = number(change) ?: 0
            RankingRow(
                participantId = row.attr("data-teilnehmer-id"),
                position = position,
                positionChange = if (change?.hasClass("position-icon-down") == true) -places else places,
                name = name(row),
                matchdayPoints = number(row.selectFirst("td.spieltagspunkte")) ?: 0,
                bonusPoints = number(row.selectFirst("td.bonus")) ?: 0,
                totalPoints = number(row.selectFirst("td.gesamtpunkte")) ?: 0,
                tips = row.select("td.ereignis").map { cell ->
                    val tip = score(cell)
                    RankedTip(tip, points(cell), placed = tip != null || cell.text().trim() == HIDDEN_TIP)
                },
            )
        }
    }

    private fun currentMatchday(document: Document): Int = document.selectFirst("input[name=spieltagIndex]")?.attr("value")?.toIntOrNull()
        ?: document.selectFirst(".dropdowncontent .active-true a[href*=spieltagIndex]")
            ?.let { matchdayParameter.find(it.attr("href")) }?.groupValues?.get(1)?.toInt()
        ?: Regex("""(\d+)\. Spieltag""").find(document.selectFirst(".pagetitle")?.text().orEmpty())
            ?.groupValues?.get(1)?.toInt()
        ?: throw KicktippException.UnexpectedPage()

    /** Other menus on the page have links with a matchday as well, but only its own menu has all of them. */
    private fun matchdayNames(document: Document): Map<Int, String> = document.select(".dropdowncontent").map { menu ->
        menu.select("a[href*=spieltagIndex]").mapNotNull { link ->
            val matchday = matchdayParameter.find(link.attr("href"))?.groupValues?.get(1)?.toInt()
            matchday?.let { it to link.text().trim() }
        }.toMap()
    }.maxByOrNull { it.size }.orEmpty()

    private fun matchdayLinks(document: Document): List<Int> = document.select(".dropdowncontent a[href*=spieltagIndex]")
        .mapNotNull { matchdayParameter.find(it.attr("href"))?.groupValues?.get(1)?.toInt() }

    /** Kicktipp prints a long and a short form of team names side by side, and "---" for a missing value. */
    private fun texts(cell: Element): List<String> {
        val withoutPoints = cell.clone().apply { select("sub").remove() }
        val longForms = withoutPoints.select(".visible-medium-block").map { it.text().trim() }
        // Several answers are only separated by markup, so every piece of text between two tags is one answer.
        val pieces = longForms.ifEmpty { withoutPoints.html().split(tagPattern).map { Ksoup.parse(it).text().trim() } }
        return pieces.filter { it.any(Char::isLetterOrDigit) }
    }

    fun score(cell: Element): Score? {
        val home = cell.selectFirst(".kicktipp-heim")
        val away = cell.selectFirst(".kicktipp-gast")
        if (home != null && away != null) return scoreOf(home.text(), away.text())
        // Points follow the tip in a <sub>; without removing it, "2:1" plus 3 points would read as "2:13".
        val text = cell.clone().apply { select("sub").remove() }.text()
        return scorePattern.find(text)?.destructured?.let { (h, a) -> scoreOf(h, a) }
    }

    private fun scoreOf(home: String, away: String): Score? {
        return Score(home.trim().toIntOrNull() ?: return null, away.trim().toIntOrNull() ?: return null)
    }

    private fun number(element: Element?): Int? = element?.let { numberPattern.find(it.text()) }?.value?.toIntOrNull()

    /** Slugs are derived from the group name, with different separators and umlauts spelled out. */
    private fun normalize(value: String): String = value.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .filter(Char::isLetterOrDigit)
}
