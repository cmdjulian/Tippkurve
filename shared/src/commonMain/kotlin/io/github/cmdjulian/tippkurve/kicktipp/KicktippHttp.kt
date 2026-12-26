package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.formUrlEncode
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** An HTTP client that neither follows redirects nor keeps cookies of its own. */
internal expect fun createHttpClient(): HttpClient

/** The session the user created by signing in, shared with the login web view. */
internal expect object SessionCookies {
    suspend fun header(): String
    suspend fun store(setCookieHeaders: List<String>)
}

/** One request at a time: Kicktipp may renew the session cookie with any response, and it keeps the load low. */
internal class KicktippHttp private constructor(private val client: HttpClient, private val sessionHeader: suspend () -> String, private val mutex: Mutex) {
    /** For the session of the user. All of these wait for each other, see [sessionMutex]. */
    constructor() : this(createHttpClient(), SessionCookies::header, sessionMutex)

    /** For another session, which has nothing to do with the one of the user. */
    constructor(client: HttpClient, sessionHeader: suspend () -> String) : this(client, sessionHeader, Mutex())

    suspend fun page(path: String): String = open(path).html

    /** The same, and also tells where Kicktipp led to. [archiveOf] is the group if the page belongs to an archived season. */
    suspend fun open(path: String, archiveOf: String? = null): KicktippPage = mutex.withLock { closingArchive(archiveOf) { load(path) } }

    /** Loads a page of an archived season. */
    suspend fun archivePage(community: String, path: String): String = open(path, archiveOf = community).html

    /**
     * Kicktipp keeps showing an archived season for the rest of the session once it was opened,
     * so the archive is closed again before any other request can run.
     */
    private suspend fun closingArchive(community: String?, request: suspend () -> KicktippPage): KicktippPage = try {
        request()
    } finally {
        if (community != null) withContext(NonCancellable) { load("/$community/gesamtuebersicht?archivClose=true") }
    }

    /** Sends a form and returns the page that Kicktipp shows afterwards. */
    suspend fun submit(path: String, fields: List<Pair<String, String>>): String = mutex.withLock { load(path, fields).html }

    /** Sends [form] with [fields], see [PageForm.filledIn], and returns where Kicktipp led to. */
    suspend fun send(form: PageForm, fields: List<Pair<String, String>>, archiveOf: String? = null): KicktippPage {
        // Never anywhere else, because the session goes with it.
        if (!form.action.startsWith("/") || form.action.startsWith("//")) throw KicktippException.UnexpectedPage()
        if (form.isPost) return mutex.withLock { closingArchive(archiveOf) { load(form.action, fields) } }
        val query = parameters { fields.forEach { (name, value) -> append(name, value) } }.formUrlEncode()
        return open(form.action.substringBefore('?') + "?" + query, archiveOf)
    }

    private suspend fun load(path: String, form: List<Pair<String, String>>? = null): KicktippPage {
        var url = KICKTIPP_URL + path
        var fields = form
        repeat(MAX_REDIRECTS) {
            val response = client.request(url) {
                fields?.let {
                    method = HttpMethod.Post
                    header(HttpHeaders.Origin, KICKTIPP_URL)
                    header(HttpHeaders.Referrer, KICKTIPP_URL + path)
                    setBody(FormDataContent(parameters { it.forEach { (name, value) -> append(name, value) } }))
                }
                header(HttpHeaders.Cookie, sessionHeader())
                header(HttpHeaders.UserAgent, "Tippkurve/1.0")
                header(HttpHeaders.AcceptLanguage, "de")
            }
            response.headers.getAll(HttpHeaders.SetCookie)?.let { SessionCookies.store(it) }
            if (response.status.value !in 300..399) {
                if (!response.status.isSuccess()) throw KicktippException.Unavailable(response.status.value)
                return KicktippPage(url.removePrefix(KICKTIPP_URL), response.bodyAsText())
            }
            val target = response.headers[HttpHeaders.Location].orEmpty()
            if ("/profil/login" in target) throw KicktippException.NotLoggedIn()
            fields = null // Like a browser, which only loads the page it is sent to after a form.
            url = when {
                target.startsWith("$KICKTIPP_URL/") -> target
                target.startsWith("/") && !target.startsWith("//") -> KICKTIPP_URL + target
                else -> throw KicktippException.UnexpectedPage() // never send the session anywhere else
            }
        }
        throw KicktippException.UnexpectedPage()
    }

    private companion object {
        // Shared with reminders, which must not run into an archived season that is open just then.
        val sessionMutex = Mutex()
        const val MAX_REDIRECTS = 4
    }
}
