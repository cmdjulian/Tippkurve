package io.github.cmdjulian.tippkurve.groups

import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val LOGIN = "->/info/profil/login"

class GroupsRepositoryTest {
    private val kicktipp = FakeGroupPages()
    private val repository = kicktipp.repository
    private val changes = mapOf("wettbewerbangebotForm.saisonId" to listOf("22"), "name" to listOf("Neue Freunde"), "tippername" to listOf("Anna"))

    @Test
    fun createsAGroupAndFindsItInTheList(): Unit = runTest {
        kicktipp.onPost = { _, fields ->
            kicktipp.groups["neu"] = fields["name"]!!
            "->/neu/"
        }
        assertEquals(GroupsAnswer.Joined(Community("neu", "Neue Freunde")), repository.create(repository.createPage().form, changes))
        val sent = kicktipp.sent.single()
        assertEquals(listOf("22", "Neue Freunde", "Anna", ""), listOf("wettbewerbangebotForm.saisonId", "name", "tippername", "submitbutton").map { sent[it] })
    }

    @Test
    fun showsWhatKicktippRejects(): Unit = runTest {
        kicktipp.onPost = { _, _ -> createHtml("Schon vergeben") }
        val answer = assertIs<GroupsAnswer.NotJoined<CreatePage>>(repository.create(repository.createPage().form, changes))
        assertEquals(mapOf("name" to "Schon vergeben"), answer.messages.byField)
        assertEquals(2, answer.page?.sections?.size)
    }

    @Test
    fun noticesAGroupThatWasCreatedWithoutAnAnswer(): Unit = runTest {
        val form = repository.createPage().form
        kicktipp.onPost = { _, _ ->
            kicktipp.groups["neu"] = "Neue Freunde"
            error("connection lost")
        }
        assertIs<GroupsAnswer.Joined>(repository.create(form, changes))
        kicktipp.onPost = { _, _ -> error("connection lost") }
        assertFailsWith<IllegalStateException> { repository.create(form, changes) }
        kicktipp.onPost = { _, _ ->
            kicktipp.isOffline = true
            error("connection lost")
        }
        assertEquals(GroupsAnswer.Unclear, repository.create(form, changes))
    }

    @Test
    fun neverMistakesAnotherPageForTheListOfGroups(): Unit = runTest {
        val form = repository.createPage().form
        kicktipp.pages["/info/profil/meinetipprunden"] = "<p>Wartung</p>"
        // Without the groups from before, any of them could be taken for the new one.
        assertFailsWith<KicktippException.UnexpectedPage> { repository.create(form, changes) }
        assertEquals(emptyList(), kicktipp.sent)
        kicktipp.pages -= "/info/profil/meinetipprunden"
        kicktipp.onPost = { _, _ ->
            kicktipp.pages["/info/profil/meinetipprunden"] = "<p>Wartung</p>"
            "->/neu/"
        }
        assertEquals(GroupsAnswer.Unclear, repository.create(form, changes))
    }

    @Test
    fun findsGroupsByTheirExactName(): Unit = runTest {
        kicktipp.onPost = { _, fields -> if (fields["name"] == "Neue Freunde") "->/neu/" else SEARCH_HTML }
        assertEquals(GroupLink("neu"), repository.find("Neue Freunde"))
        assertNull(repository.find("Unbekannt"))
        kicktipp.pages["/info/tippspiel/suchen"] = content("Wartung")
        assertFailsWith<KicktippException.UnexpectedPage> { repository.find("Neue Freunde") }
    }

    @Test
    fun joinsWithWhateverTheGroupAsks(): Unit = runTest {
        val page = repository.joinPage(GroupLink("neu"))!!
        kicktipp.onPost = { path, fields ->
            assertEquals("/neu/mitgliedwerden" to "1", path to fields["step"])
            if (fields["kennwort"] == "tor") kicktipp.groups["neu"] = "Neue Freunde"
            "->/neu/"
        }
        val answer = repository.join("neu", page.form!!, mapOf("kennwort" to listOf("falsch")))
        assertNull(assertIs<GroupsAnswer.NotJoined<JoinPage>>(answer).page?.form)
        assertIs<GroupsAnswer.Joined>(repository.join("neu", page.form, mapOf("kennwort" to listOf("tor"))))
        assertFailsWith<KicktippException.UnexpectedPage> { repository.join("neu", page.form, mapOf("other" to listOf("1"))) }
        assertNull(repository.joinPage(GroupLink("fehlt")))
    }

    @Test
    fun tellsAClosedGroupFromAnExpiredSession(): Unit = runTest {
        kicktipp.pages["/zu/mitgliedwerden"] = LOGIN
        assertFailsWith<KicktippException.UnexpectedPage> { repository.joinPage(GroupLink("zu")) }
        kicktipp.pages["/info/profil/meinetipprunden"] = LOGIN
        assertFailsWith<KicktippException.NotLoggedIn> { repository.joinPage(GroupLink("zu")) }
    }
}
