package io.github.cmdjulian.tippkurve.login

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup.LayoutParams
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled") // the login page and its security check require JavaScript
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
    var webView by remember { mutableStateOf<WebView?>(null) }
    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = LoginWebViewClient(
                    styleScript = { currentStyleScript },
                    onReady = { currentOnReady() },
                    onError = { currentOnError() },
                    onLoggedIn = { currentOnLoggedIn() },
                )
                setBackgroundColor(Color.TRANSPARENT)
                loadUrl(KICKTIPP_LOGIN_URL)
                webView = this
            }
        },
        onRelease = {
            webView = null
            it.destroy()
        },
    )
}

private class LoginWebViewClient(
    private val styleScript: () -> String,
    private val onReady: () -> Unit,
    private val onError: () -> Unit,
    private val onLoggedIn: () -> Unit,
) : WebViewClient() {
    private var reported = false

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        request.isForMainFrame && !(request.url.scheme == "https" && isKicktippHost(request.url.host))

    override fun onPageCommitVisible(view: WebView, url: String?) {
        view.evaluateJavascript(styleScript()) { onReady() }
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onError()
    }

    override fun onPageFinished(view: WebView, url: String?) {
        if (!reported && hasStoredLogin()) {
            reported = true
            CookieManager.getInstance().flush()
            onLoggedIn()
        }
    }
}

private fun hasStoredLogin(): Boolean =
    hasLoginCookie(parseCookieHeader(CookieManager.getInstance().getCookie(KICKTIPP_URL)))

internal actual fun checkKicktippSession(onResult: (Boolean) -> Unit) = onResult(hasStoredLogin())

internal actual fun clearKicktippSession(onCleared: () -> Unit) {
    val cookieManager = CookieManager.getInstance()
    cookieManager.removeAllCookies {
        cookieManager.flush()
        onCleared()
    }
}
