package io.github.cmdjulian.tippkurve.kicktipp

import android.webkit.CookieManager
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

internal actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) { followRedirects = false }

internal actual object SessionCookies {
    actual suspend fun header(): String = CookieManager.getInstance().getCookie(KICKTIPP_URL).orEmpty()

    actual suspend fun store(setCookieHeaders: List<String>) {
        val cookieManager = CookieManager.getInstance()
        setCookieHeaders.forEach { cookieManager.setCookie(KICKTIPP_URL, it) }
        cookieManager.flush()
    }
}
