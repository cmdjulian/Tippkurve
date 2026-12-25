package io.github.cmdjulian.tippkurve.kicktipp

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.Cookie
import io.ktor.http.parseServerSetCookieHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import kotlin.io.path.Path

internal actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) { followRedirects = false }

internal actual object SessionCookies {
    private val file: Path = run {
        val home = System.getProperty("user.home")
        if (System.getProperty("os.name").startsWith("Mac")) {
            Path(home, "Library", "Application Support", "Tippkurve", "session")
        } else {
            Path(home, ".tippkurve", "session")
        }
    }
    val jar = SessionFile(file)

    actual suspend fun header(): String = withContext(Dispatchers.IO) { jar.header() }

    actual suspend fun store(setCookieHeaders: List<String>) = withContext(Dispatchers.IO) {
        jar.update(setCookieHeaders.map { parseServerSetCookieHeader(it).toSessionCookie() })
    }
}

private fun Cookie.toSessionCookie() = SessionCookie(
    name = name,
    value = value,
    expiresAt = maxAge?.let { System.currentTimeMillis() + it * 1000L } ?: expires?.timestamp,
)
