package io.github.cmdjulian.tippkurve.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import dev.nucleusframework.webview.cookie.Cookie
import dev.nucleusframework.webview.request.RequestInterceptor
import dev.nucleusframework.webview.request.WebRequest
import dev.nucleusframework.webview.request.WebRequestInterceptResult
import dev.nucleusframework.webview.web.LoadingState
import dev.nucleusframework.webview.web.WebContent
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import io.github.cmdjulian.tippkurve.kicktipp.SessionCookie
import io.github.cmdjulian.tippkurve.kicktipp.SessionCookies
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

private const val COOKIE_CHECK_MILLIS = 500L

/** Reported when a newer navigation replaces one, or when [KicktippOnly] refuses it. The page stays usable. */
private val harmlessErrors = setOf(-999, 102)

@Composable
internal actual fun KicktippLoginView(
    styleScript: String,
    onReady: () -> Unit,
    onError: () -> Unit,
    onLoggedIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val currentStyleScript by rememberUpdatedState(styleScript)
    val currentOnLoggedIn by rememberUpdatedState(onLoggedIn)
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnError by rememberUpdatedState(onError)
    val state = remember {
        WebViewState(WebContent.Url(KICKTIPP_LOGIN_URL)).apply {
            webSettings.desktopWebSettings.apply {
                // The session is handed over to SessionCookies, so the web view itself must not keep anything.
                incognito = true
                transparent = true
            }
        }
    }
    val navigator = rememberWebViewNavigator(requestInterceptor = KicktippOnly)

    LaunchedEffect(state) {
        snapshotFlow { state.loadingState to state.lastLoadedUrl }
            .filter { (loading, url) -> loading is LoadingState.Finished && url != null }
            .collect {
                if (state.errorsForCurrentRequest.any { it.isFromMainFrame && it.code !in harmlessErrors }) {
                    currentOnError()
                } else {
                    navigator.evaluateJavaScript(currentStyleScript)
                    currentOnReady()
                }
            }
    }
    LaunchedEffect(state) {
        while (true) {
            delay(COOKIE_CHECK_MILLIS)
            if (state.isLoading) continue
            val cookies = state.cookieManager.getCookies(KICKTIPP_URL)
            if (!hasLoginCookie(cookies.associate { it.name to it.value })) continue
            withContext(Dispatchers.IO) { SessionCookies.jar.update(cookies.map(Cookie::toSessionCookie)) }
            currentOnLoggedIn()
            break
        }
    }
    WebView(state, modifier, navigator)
}

private object KicktippOnly : RequestInterceptor {
    override fun onInterceptUrlRequest(request: WebRequest, navigator: WebViewNavigator): WebRequestInterceptResult {
        val uri = runCatching { URI(request.url) }.getOrNull()
        val allowed = !request.isForMainFrame || (uri?.scheme == "https" && isKicktippHost(uri.host))
        return if (allowed) WebRequestInterceptResult.Allow else WebRequestInterceptResult.Reject
    }
}

private fun Cookie.toSessionCookie() = SessionCookie(name, value, expiresDate)

internal actual fun checkKicktippSession(onResult: (Boolean) -> Unit) =
    onResult(hasLoginCookie(SessionCookies.jar.cookies()))

internal actual fun clearKicktippSession(onCleared: () -> Unit) {
    SessionCookies.jar.clear()
    onCleared()
}
