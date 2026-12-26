package io.github.cmdjulian.tippkurve.groups

import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.FieldKind
import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import io.github.cmdjulian.tippkurve.kicktipp.KicktippHttp
import io.github.cmdjulian.tippkurve.kicktipp.KicktippPage
import io.github.cmdjulian.tippkurve.kicktipp.PageForm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MY_GROUPS = "/info/profil/meinetipprunden"
private const val CREATE = "/info/tippspiel/anlegen"
private const val SEARCH = "/info/tippspiel/suchen"
private const val OPEN_GROUPS = "/info/tippspiel/offen/"
private const val NOT_FOUND = 404

internal class GroupsRepository(private val http: KicktippHttp = KicktippHttp()) {
    suspend fun myGroups(): List<Community> = parse(http.page(MY_GROUPS), GroupsParser::myGroups) ?: throw KicktippException.UnexpectedPage()

    suspend fun createPage(): CreatePage {
        val page = http.open(CREATE)
        return parse(page.html) { GroupsParser.createPage(it, page.path) } ?: throw KicktippException.UnexpectedPage()
    }

    /** The first page, or the one at [path], see [OpenGroups.next]. */
    suspend fun openGroups(path: String = OPEN_GROUPS): OpenGroups {
        val page = http.open(path)
        return parse(page.html) { GroupsParser.openGroups(it, page.path) }
    }

    /** The group with exactly this [name], or null if Kicktipp does not know it. */
    suspend fun find(name: String): GroupLink? {
        val page = http.open(SEARCH)
        val form = parse(page.html) { GroupsParser.searchForm(it, page.path) } ?: throw KicktippException.UnexpectedPage()
        val field = form.fields.find { it.kind == FieldKind.Text } ?: throw KicktippException.UnexpectedPage()
        val fields = form.filledIn(mapOf(field.name to listOf(name))) ?: throw KicktippException.UnexpectedPage()
        return orNull { outsideOfGroup { http.send(form, fields) } }?.let { GroupsParser.slugOf(it.path) }?.let { GroupLink(it) }
    }

    /** Null if there is no such group. */
    suspend fun joinPage(link: GroupLink): JoinPage? {
        val path = "/${link.slug}/${GroupsParser.JOIN_PAGE}" + link.query?.let { "?$it" }.orEmpty()
        val page = orNull { outsideOfGroup { http.open(path) } } ?: return null
        return withContext(Dispatchers.Default) { GroupsParser.joinPage(page) }
    }

    /** Creates a group and makes sure that it exists afterwards. */
    suspend fun create(form: PageForm, changes: Map<String, List<String>>): GroupsAnswer<CreatePage> {
        val known = myGroups().map(Community::slug)
        return send(
            form,
            changes,
            read = { GroupsParser.createPage(it.html, it.path) },
            isJoined = { groups, path ->
                val new = groups.filter { it.slug !in known }
                val name = changes["name"]?.firstOrNull()?.trim()
                new.find { it.slug == path?.let(GroupsParser::slugOf) } ?: new.singleOrNull() ?: new.find { it.name.equals(name, ignoreCase = true) }
            },
        )
    }

    /** Answers a question of the group at [slug], and tells whether the user is a member afterwards. */
    suspend fun join(slug: String, form: PageForm, changes: Map<String, List<String>>): GroupsAnswer<JoinPage> =
        send(form, changes, read = GroupsParser::joinPage, isJoined = { groups, _ -> groups.find { it.slug == slug } })

    /** [isJoined] finds the group among those of the user, also with the path that Kicktipp led to if it answered. */
    private suspend fun <T> send(
        form: PageForm,
        changes: Map<String, List<String>>,
        read: (KicktippPage) -> T?,
        isJoined: (List<Community>, path: String?) -> Community?,
    ): GroupsAnswer<T> {
        val fields = form.filledIn(changes) ?: throw KicktippException.UnexpectedPage()
        val answer = try {
            Result.success(outsideOfGroup { http.send(form, fields) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: KicktippException.NotLoggedIn) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        val groups = try {
            myGroups()
        } catch (e: CancellationException) {
            throw e
        } catch (e: KicktippException.NotLoggedIn) {
            throw e
        } catch (_: Exception) {
            return GroupsAnswer.Unclear
        }
        isJoined(groups, answer.getOrNull()?.path)?.let { return GroupsAnswer.Joined(it) }
        // Without the group in the list nothing happened, so it is safe to try again.
        val page = answer.getOrThrow()
        return withContext(Dispatchers.Default) { GroupsAnswer.NotJoined(GroupsParser.messages(page.html), read(page)) }
    }

    /**
     * Kicktipp may ask for the login on pages of a group the user is not in. The session has only ended if the user's own
     * page says so as well.
     */
    private suspend fun <T> outsideOfGroup(block: suspend () -> T): T = try {
        block()
    } catch (_: KicktippException.NotLoggedIn) {
        http.page(MY_GROUPS)
        throw KicktippException.UnexpectedPage()
    }

    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: KicktippException.Unavailable) {
        if (e.status == NOT_FOUND) null else throw e
    }

    private suspend fun <T> parse(html: String, parser: (String) -> T): T = withContext(Dispatchers.Default) { parser(html) }
}
