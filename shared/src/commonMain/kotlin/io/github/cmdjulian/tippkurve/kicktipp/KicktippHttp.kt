package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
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

internal class KicktippHttp(private val client: HttpClient = createHttpClient()) {
    // One request at a time: Kicktipp may renew the session cookie with any response, and it keeps the load low.
    private val mutex = Mutex()

    suspend fun page(path: String): String = mutex.withLock { load(path) }

    /**
     * Loads a page of an archived season. Kicktipp then keeps showing that season for the rest of the session,
     * so the archive is closed again before any other request can run.
     */
    suspend fun archivePage(community: String, path: String): String = mutex.withLock {
        try {
            load(path)
        } finally {
            withContext(NonCancellable) { load("/$community/gesamtuebersicht?archivClose=true") }
        }
    }

    private suspend fun load(path: String): String {
        var url = KICKTIPP_URL + path
        repeat(MAX_REDIRECTS) {
            val response = client.get(url) {
                header(HttpHeaders.Cookie, SessionCookies.header())
                header(HttpHeaders.UserAgent, "Tippkurve/1.0")
                header(HttpHeaders.AcceptLanguage, "de")
            }
            response.headers.getAll(HttpHeaders.SetCookie)?.let { SessionCookies.store(it) }
            if (response.status.value !in 300..399) {
                if (!response.status.isSuccess()) throw KicktippException.Unavailable(response.status.value)
                return response.bodyAsText()
            }
            val target = response.headers[HttpHeaders.Location].orEmpty()
            if ("/profil/login" in target) throw KicktippException.NotLoggedIn()
            url = when {
                target.startsWith("$KICKTIPP_URL/") -> target
                target.startsWith("/") && !target.startsWith("//") -> KICKTIPP_URL + target
                else -> throw KicktippException.UnexpectedPage() // never send the session anywhere else
            }
        }
        throw KicktippException.UnexpectedPage()
    }

    private companion object {
        const val MAX_REDIRECTS = 4
    }
}
