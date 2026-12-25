package io.github.cmdjulian.tippkurve.kicktipp

import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.github.cmdjulian.tippkurve.login.isKicktippHost
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURL
import platform.WebKit.WKHTTPCookieStore
import platform.WebKit.WKWebsiteDataStore
import kotlin.coroutines.resume

internal actual fun createHttpClient(): HttpClient = HttpClient(Darwin) {
    followRedirects = false
    engine {
        configureSession {
            HTTPShouldSetCookies = false
            HTTPCookieStorage = null
            HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
        }
    }
}

// WebKit's cookie store may only be used on the main thread.
internal actual object SessionCookies {
    private val cookieStore: WKHTTPCookieStore get() = WKWebsiteDataStore.defaultDataStore().httpCookieStore

    actual suspend fun header(): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            cookieStore.getAllCookies { cookies ->
                val header = cookies.orEmpty()
                    .filterIsInstance<NSHTTPCookie>()
                    .filter { isKicktippHost(it.domain.removePrefix(".")) }
                    .joinToString("; ") { "${it.name}=${it.value}" }
                continuation.resume(header)
            }
        }
    }

    actual suspend fun store(setCookieHeaders: List<String>) = withContext(Dispatchers.Main) {
        setCookieHeaders
            .flatMap {
                NSHTTPCookie.cookiesWithResponseHeaderFields(
                    headerFields = mapOf<Any?, Any?>(HttpHeaders.SetCookie to it),
                    forURL = NSURL(string = KICKTIPP_URL),
                )
            }
            .filterIsInstance<NSHTTPCookie>()
            .forEach { cookie ->
                suspendCancellableCoroutine { continuation ->
                    cookieStore.setCookie(cookie) { continuation.resume(Unit) }
                }
            }
    }
}
