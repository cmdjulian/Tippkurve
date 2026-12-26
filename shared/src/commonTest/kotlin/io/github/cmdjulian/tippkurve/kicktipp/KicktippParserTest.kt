package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.groups.GroupsParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KicktippParserTest {
    @Test
    fun readsResultsAndRanking() {
        val overview = KicktippParser.overview(OVERVIEW)

        assertEquals(14, overview.matchday)
        assertEquals("14. Spieltag", overview.label)
        assertEquals(15, overview.lastMatchday)
        assertEquals(mapOf(14 to "14. Spieltag", 15 to "15. Spieltag"), overview.matchdayNames)
        assertEquals(
            listOf(
                MatchResult("18.12.26 20:30", "FC Bayern München", "Werder Bremen", Score(2, 0), finished = true),
                MatchResult("18.12.26 20:30", "FC Schalke 04", "Hamburger SV", null, finished = false),
            ),
            overview.matches,
        )
        assertEquals(
            RankingRow("1", 1, 2, "Anna", 5, 4, 381, listOf(RankedTip(Score(2, 1), 3), RankedTip(null, 0))),
            overview.ranking[0],
        )
        assertEquals(1, overview.ranking[1].position)
        assertEquals(-3, overview.ranking[1].positionChange)
    }

    @Test
    fun knowsWhoHasPlacedAHiddenTip() {
        val html = """<input type="hidden" name="spieltagIndex" value="15"><table id="ranking"><tbody>
            <tr data-teilnehmer-id="1"><td class="mg_class"><div class="mg_name">Anna</div></td>
            <td class="nw t ereignis ereignis0">-:-</td><td class="nw ereignis ereignis1"></td></tr></tbody></table>"""
        val tips = KicktippParser.overview(html).ranking.single().tips
        assertEquals(listOf(null, null), tips.map(RankedTip::tip))
        assertEquals(listOf(true, false), tips.map(RankedTip::placed))
    }

    @Test
    fun readsPlacedOpenAndMissedTips() {
        val own = KicktippParser.ownTips(OWN_TIPS)!!

        assertEquals(14, own.matchday)
        assertEquals(listOf(Score(2, 1), Score(3, 0), null, null), own.tips.map(OwnTip::tip))
        assertEquals(listOf(false, false, true, false), own.tips.map(OwnTip::isOpen))
        assertEquals("19.12.26 15:30", own.tips[2].kickoff)
        assertFalse(own.tips[3].editable)
    }

    @Test
    fun bonusPageHasNoMatchTips() {
        val html = """<form><input type="hidden" name="spieltagIndex" value="7"></form>"""
        assertNull(KicktippParser.ownTips(html))
        assertEquals(7, KicktippParser.currentMatchday(html))
    }

    @Test
    fun findsOnlyPredictionGroups() {
        val html = """<div id="kicktipp-content">
            <a href="/buero-runde/"><div class="menu-title-mit-tippglocke">Büro Runde</div><div>3 Tipps fehlen</div></a>
            <a href="/info/profil/">Profil</a><a href="/info/">Info</a><a href="/hilfe/">Etwas anderes</a>
        </div>"""
        assertEquals(listOf(Community("buero-runde", "Büro Runde")), KicktippParser.communities(html))
        // In the list of the profile everything is a group, also if the address differs from the name.
        val list = """<div id="kicktipp-content"><div class="pagecontent"><div class="menu"><div class="level0"><a href="/cafe-runde-2/">Café Runde</a></div>
            <div class="level0"><a href="/info/">Info</a></div></div><a href="/hilfe/">Etwas anderes</a></div></div>"""
        assertEquals(listOf(Community("cafe-runde-2", "Café Runde")), KicktippParser.communities(list))
        // Deleted groups follow in a list of their own.
        val former = """<h2>Ehemalige Tipprunden</h2><div class="menu"><div class="level0"><a href="/alte-runde/">Alte Runde</a></div></div>"""
        val both = """<div id="kicktipp-content"><div class="pagecontent"><div class="menu"><a href="/neue-runde/">Neue Runde</a></div>$former</div></div>"""
        assertEquals(listOf("neue-runde"), KicktippParser.communities(both).map(Community::slug))
        assertEquals(listOf("neue-runde"), GroupsParser.myGroups(both)?.map(Community::slug))
    }

    @Test
    fun readsOwnBonusTips() {
        val html = """<table id="tippabgabeFragen"><tbody>
            <tr><td>28.08.26 20:30</td><td>Meister?</td><td><select><option value="-1">-</option><option value="8" selected>FC Bayern</option></select></td></tr>
            <tr><td></td><td>Absteiger?</td><td><select><option value="-1" selected>-</option></select><select><option value="5" selected="selected">Köln</option></select></td></tr>
            <tr><td></td><td>Torjäger?</td><td>FC Bayern<sub class="p">4</sub></td></tr>
            <tr><td></td><td>Herbstmeister?</td><td>---</td></tr>
            <tr><td></td><td>Plätze 16-18?</td><td><div>M&ouml;nchengladbach</div><div>Bremen<br>Paderborn &amp; Co</div></td></tr>
        </tbody></table>"""
        assertEquals(
            listOf(
                OwnBonusTip("28.08.26 20:30", "Meister?", listOf("FC Bayern"), slots = 1, editable = true),
                OwnBonusTip("28.08.26 20:30", "Absteiger?", listOf("Köln"), slots = 2, editable = true),
                OwnBonusTip("28.08.26 20:30", "Torjäger?", listOf("FC Bayern"), slots = 1, editable = false),
                OwnBonusTip("28.08.26 20:30", "Herbstmeister?", emptyList(), slots = 1, editable = false),
                OwnBonusTip(
                    "28.08.26 20:30",
                    "Plätze 16-18?",
                    listOf("Mönchengladbach", "Bremen", "Paderborn & Co"),
                    slots = 1,
                    editable = false,
                ),
            ),
            KicktippParser.ownBonusTips(html).map { it.copy(choices = emptyList()) },
        )
        assertEquals(
            listOf(false, true, false, false, false),
            KicktippParser.ownBonusTips(html).map { BonusTip(it, question = null).isOpen },
        )
    }

    @Test
    fun readsBonusResultsAndPoints() {
        fun answer(long: String, short: String) =
            """<tr><td><div class="visible-medium-block">$long</div><div class="visible-small-block">$short</div></td></tr>"""
        val html = """<table id="spielplanFragen"><tbody>
            <tr data-url="/r/frage?bonus=true&amp;tippfrageId=11"><td>28.08.26 20:30</td><td>Absteiger?</td><td>Ab</td><td><table>${answer("1. FC Köln", "KOE")}${answer(
            "---",
            "---",
        )}</table></td><td>4 Punkte</td></tr>
            <tr data-url="/r/frage?bonus=true&amp;tippfrageId=12"><td></td><td>Meister?</td><td>DM</td><td><table>${answer("---", "---")}</table></td><td>6 Punkte</td></tr>
            </tbody></table>
            <table id="ranking"><thead><tr><th class="ereignis" data-frageid="11"></th><th class="ereignis" data-frageid="11"></th><th class="ereignis" data-frageid="12"></th></tr></thead>
            <tbody><tr data-teilnehmer-id="1"><td class="position">1.</td><td><div class="mg_name">Anna</div></td><td class="ereignis">KOE<sub class="p">4</sub></td><td class="ereignis">HSV<sub class="p">4</sub></td><td class="ereignis">FCB</td><td class="gesamtpunkte">90</td></tr></tbody></table>"""
        assertEquals(
            listOf(
                BonusQuestion(
                    "11",
                    "28.08.26 20:30",
                    "Absteiger?",
                    listOf("1. FC Köln"),
                    "4 Punkte",
                    listOf(BonusAnswer("1", "Anna", listOf("KOE", "HSV"), 8, 90, correct = listOf("KOE", "HSV"))),
                ),
                BonusQuestion("12", "28.08.26 20:30", "Meister?", emptyList(), "6 Punkte", listOf(BonusAnswer("1", "Anna", listOf("FCB"), 0, 90))),
            ),
            KicktippParser.bonusQuestions(html),
        )
    }

    @Test
    fun readsPointsOfAllMatchdaysAndTheArchive() {
        val html = """<table id="ranking"><tbody><tr data-teilnehmer-id="1"><td class="position">1.</td>
            <td><div class="mg_name">Anna</div></td><td class="spieltag spieltag1" data-index="1">12</td>
            <td class="spieltag spieltag2" data-index="2">0</td><td class="spieltag spieltag3" data-index="3"></td>
            <td class="bonus">4</td><td class="punkte">16</td></tr></tbody></table>
            <div class="menu"><a href="/r/gesamtuebersicht?tippsaisonId=7">Archivierte Tippsaisons</a></div>"""
        assertEquals(
            SeasonOverview(listOf(SeasonPlayer("1", 1, "Anna", mapOf(1 to 12, 2 to 0), 4, 16)), "7"),
            KicktippParser.seasonOverview(html),
        )
    }

    @Test
    fun readsArchivedSeasons() {
        val menu = """<div class="dropdowncontent"><a href="/r/gesamtuebersicht?tippsaisonId=7">Bundesliga 2025/26</a>
            <a href="/r/gesamtuebersicht?tippsaisonId=5">Bundesliga 2024/25</a></div>"""
        assertEquals(
            listOf(Season("7", "Bundesliga 2025/26"), Season("5", "Bundesliga 2024/25")),
            KicktippParser.archivedSeasons(menu, "7"),
        )
        assertEquals(listOf(Season("7", "Letzte Saison")), KicktippParser.archivedSeasons("<p></p>", "7"))
    }

    @Test
    fun readsTheLeagueTable() {
        fun table(team: String) = """<table><tr><th class="mannschaft"></th></tr>
            <tr><td>1.</td><td class="mannschaft"><div>$team</div></td><td>14</td><td>31</td></tr></table>"""
        fun page(content: String) = """<div id="kicktipp-content">$content</div>"""
        assertEquals(listOf(TableTeam("1. FC Köln", 14)), KicktippParser.leagueTeams(page(table("1. FC Köln"))))
        assertNull(KicktippParser.leagueTeams(page(table("A") + table("B"))))
        assertNull(KicktippParser.leagueTeams(page("")))
    }

    @Test
    fun readsBonusPointsOnlyIfTheyAreClear() {
        val rule = "<p>4 Punkte gibt es für jeden richtigen Tipp.</p>"
        assertEquals(4, KicktippParser.bonusPointsPerAnswer(rule + rule))
        assertNull(KicktippParser.bonusPointsPerAnswer(rule + "<p>6 Punkte gibt es für jeden richtigen Tipp.</p>"))
        assertNull(KicktippParser.bonusPointsPerAnswer("<p>Punkteregel: 2 - 4 Punkte</p>"))
    }

    @Test
    fun readsFixedAndQuotaRules() {
        fun rule(win: String, draw: String) = "<table><tbody><tr><td><b>Sieg</b></td>$win</tr><tr><td><b>Unentschieden</b></td>$draw</tr></tbody></table>"
        val fixed = rule("<td>2</td><td>3</td><td>4</td>", "<td>2</td><td>-</td><td>4</td>")
        val limits = "<table><tbody><tr><td><b>Minimale Punktzahl</b></td><td>3</td></tr></tbody></table>"
        val quota = "<div>" + limits + rule("<td>0</td><td>1</td><td>2</td>", "<td>0</td><td>-</td><td>2</td>") + "</div>"
        assertEquals(
            listOf(TipRule(2, 3, 4, 2, 4, usesQuota = false), TipRule(0, 1, 2, 0, 2, usesQuota = true)),
            KicktippParser.tipRules("<div>$fixed</div>$quota"),
        )
    }

    @Test
    fun unknownPageIsReported() {
        assertTrue(runCatching { KicktippParser.overview("<p>Wartung</p>") }.exceptionOrNull() is KicktippException)
    }

    @Test
    fun readsResultsNextToTheColumnForTheGroup() {
        val html = """<input type="hidden" name="spieltagIndex" value="2"><table id="spielplanSpiele"><tbody>
            <tr><td>14.06.26 19:00</td><td>Deutschland</td><td>Curaçao</td><td>Gruppe E</td><td class="nw ergebnis"><span class="kicktipp-abschnitt kicktipp-abpfiff"><span class="kicktipp-heim">7</span>:<span class="kicktipp-gast">1</span></span></td><td>3 - 6 - 9</td></tr>
            </tbody></table>"""
        val match = KicktippParser.overview(html).matches.single()
        assertEquals(Score(7, 1), match.score)
        assertTrue(match.finished)
        assertEquals(Quota(3, 6, 9), match.quota)
    }

    @Test
    fun readsChats() {
        val list = """<div id="chats"><div class="chat"><a href="/r/chat?chatId=7"><div class="title"><div class="text">Logbuch</div><div class="date">30.08.2026</div></div>
            <div class="inhalt"><div class="text">Neue Regel…</div></div></a></div>
            <div class="chat"><a href="/r/chat?chatId=8"><div class="title"><div class="text">Forum</div></div><div class="inhalt"><div class="text">Keine Nachrichten vorhanden.</div></div></a></div></div>"""
        assertEquals(
            listOf(Chat("7", "Logbuch", "30.08.2026", "Neue Regel…"), Chat("8", "Forum", "", "Keine Nachrichten vorhanden.")),
            KicktippParser.chats(list),
        )
        val chat = """<div class="daterow"><div class="tagbox">30.08.2026</div></div><div data-nachrichtid="12" class="nachrichtrow left"><div class="absender absender51">Ben</div><div class="time">14:21</div><div class="text"><pre>Hallo</pre></div></div>
            <div data-nachrichtid="11" class="nachrichtrow right"><div class="absender">Anna</div><div class="time">09:05</div><div class="text"><pre>Hi</pre></div></div>"""
        assertEquals(
            listOf(
                ChatMessage(12, "Ben", "Hallo", isOwn = false, time = "30.08.26 14:21"),
                ChatMessage(11, "Anna", "Hi", isOwn = true, time = "30.08.26 09:05"),
            ),
            KicktippParser.chatMessages(chat),
        )
    }

    private companion object {
        const val OVERVIEW = """<div class="pagetitle">Tippübersicht</div>
            <div class="prevnextTitle"><a>1. Bundesliga 2025/26</a></div>
            <div class="dropdowncontent"><div class="active-true"><a href="/r/tippuebersicht?tippsaisonId=1">1. Bundesliga 2025/26</a></div></div>
            <div class="prevnextTitle"><a>14. Spieltag</a></div>
            <div class="dropdowncontent">
              <div class="active-true"><a href="/r/tippuebersicht?tippsaisonId=1&amp;spieltagIndex=14">14. Spieltag</a></div>
              <div class="active-false"><a href="/r/tippuebersicht?tippsaisonId=1&amp;spieltagIndex=15">15. Spieltag</a></div>
            </div>
            <table id="spielplanSpiele"><tbody>
              <tr><td>18.12.26 20:30</td><td>FC Bayern München</td><td>Werder Bremen</td><td><span class="kicktipp-abschnitt kicktipp-abpfiff"><span class="kicktipp-heim">2</span>:<span class="kicktipp-gast">0</span></span></td></tr>
              <tr><td></td><td>FC Schalke 04</td><td>Hamburger SV</td><td><span class="kicktipp-abschnitt"><span class="kicktipp-heim">-</span>:<span class="kicktipp-gast">-</span></span></td></tr>
            </tbody></table>
            <table id="ranking"><tbody>
              <tr data-teilnehmer-id="1"><td class="position"><div>1.</div></td><td class="positionsdifferenz position-icon-up"><span>2</span></td><td><div class="mg_name">Anna</div></td><td class="t ereignis ereignis0">2:1<sub class="p">3</sub></td><td class="ereignis ereignis1"></td><td class="spieltagspunkte">5</td><td class="bonus">4</td><td class="gesamtpunkte">381</td></tr>
              <tr data-teilnehmer-id="2"><td class="position"></td><td class="positionsdifferenz position-icon-down"><span>3</span></td><td><div class="mg_name">Ben</div></td><td class="spieltagspunkte">0</td><td class="bonus">0</td><td class="gesamtpunkte">381</td></tr>
            </tbody></table>"""

        const val OWN_TIPS = """<input type="hidden" name="spieltagIndex" value="14">
            <table id="tippabgabeSpiele"><tbody>
              <tr><td>18.12.26 20:30</td><td>A</td><td>B</td><td class="nichttippbar">2:1<sub class="p">3</sub></td><td></td></tr>
              <tr><td>19.12.26 15:30</td><td>C</td><td>D</td><td><input id="s_1_heimTipp" value="3"><input id="s_1_gastTipp" value="0"></td><td></td></tr>
              <tr><td></td><td>E</td><td>F</td><td><input id="s_2_heimTipp" value=""><input id="s_2_gastTipp" value=""></td><td></td></tr>
              <tr><td></td><td>G</td><td>H</td><td class="nichttippbar"></td><td></td></tr>
            </tbody></table>"""
    }
}
