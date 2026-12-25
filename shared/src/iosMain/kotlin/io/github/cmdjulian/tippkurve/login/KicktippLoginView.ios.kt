package io.github.cmdjulian.tippkurve.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequest
import platform.Foundation.distantPast
import platform.UIKit.UIColor
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun KicktippLoginView(
    styleScript: String,
    onReady: () -> Unit,
    onError: () -> Unit,
    onLoggedIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val currentOnLoggedIn by rememberUpdatedState(onLoggedIn)
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnError by rememberUpdatedState(onError)
    // WKWebView only holds a weak reference to its delegate, so the composition has to keep it alive.
    val delegate = remember {
        LoginNavigationDelegate(
            onReady = { currentOnReady() },
            onError = { currentOnError() },
            onLoggedIn = { currentOnLoggedIn() },
        )
    }
    UIKitView(
        modifier = modifier,
        factory = {
            val configuration = WKWebViewConfiguration().apply {
                userContentController.addUserScript(
                    WKUserScript(
                        source = styleScript,
                        injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentEnd,
                        forMainFrameOnly = true,
                    ),
                )
            }
            WKWebView(frame = CGRectZero.readValue(), configuration = configuration).apply {
                setOpaque(false)
                backgroundColor = UIColor.clearColor
                allowsBackForwardNavigationGestures = true
                navigationDelegate = delegate
                loadRequest(NSURLRequest(uRL = NSURL(string = KICKTIPP_LOGIN_URL)))
            }
        },
    )
}

private class LoginNavigationDelegate(
    private val onReady: () -> Unit,
    private val onError: () -> Unit,
    private val onLoggedIn: () -> Unit,
) :
    NSObject(),
    WKNavigationDelegateProtocol {
    private var reported = false

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val url = decidePolicyForNavigationAction.request.URL
        val isSubframe = decidePolicyForNavigationAction.targetFrame?.mainFrame == false
        val allowed = isSubframe || (url?.scheme == "https" && isKicktippHost(url.host))
        decisionHandler(
            if (allowed) {
                WKNavigationActionPolicy.WKNavigationActionPolicyAllow
            } else {
                WKNavigationActionPolicy.WKNavigationActionPolicyCancel
            },
        )
    }

    override fun webView(
        webView: WKWebView,
        didFailProvisionalNavigation: WKNavigation?,
        withError: NSError,
    ) {
        // Blocked and superseded navigations are reported as errors too, but the current page stays usable.
        val isNetworkError = withError.domain == NSURLErrorDomain && withError.code != NSURLErrorCancelled
        if (isNetworkError) onError()
    }

    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        onReady()
        checkKicktippSession { loggedIn ->
            if (!reported && loggedIn) {
                reported = true
                onLoggedIn()
            }
        }
    }
}

internal actual fun checkKicktippSession(onResult: (Boolean) -> Unit) {
    WKWebsiteDataStore.defaultDataStore().httpCookieStore.getAllCookies { cookies ->
        val kicktippCookies = cookies.orEmpty()
            .filterIsInstance<NSHTTPCookie>()
            .filter { isKicktippHost(it.domain.removePrefix(".")) }
            .associate { it.name to it.value }
        onResult(hasLoginCookie(kicktippCookies))
    }
}

internal actual fun clearKicktippSession(onCleared: () -> Unit) {
    WKWebsiteDataStore.defaultDataStore().removeDataOfTypes(
        dataTypes = WKWebsiteDataStore.allWebsiteDataTypes(),
        modifiedSince = NSDate.distantPast,
        completionHandler = onCleared,
    )
}
