package io.github.cmdjulian.tippkurve.kicktipp

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

internal actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) { followRedirects = false }

// There is no login on the desktop yet, so there is no session either.
internal actual object SessionCookies {
    actual suspend fun header(): String = ""

    actual suspend fun store(setCookieHeaders: List<String>) = Unit
}
