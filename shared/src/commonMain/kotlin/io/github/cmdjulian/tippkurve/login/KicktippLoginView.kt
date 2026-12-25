package io.github.cmdjulian.tippkurve.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Shows Kicktipp's own login page. The user signs in there directly, including the security check,
 * so the app never reads the password. [onReady] is called once the page is visible, [onError] if it could not be
 * loaded, and [onLoggedIn] once Kicktipp has established a session. [styleScript] runs on every page.
 */
@Composable
internal expect fun KicktippLoginView(
    styleScript: String,
    onReady: () -> Unit,
    onError: () -> Unit,
    onLoggedIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
)

/** Checks whether a Kicktipp session from an earlier login is still stored on this device. */
internal expect fun checkKicktippSession(onResult: (Boolean) -> Unit)

/** Removes the Kicktipp session from this device. */
internal expect fun clearKicktippSession(onCleared: () -> Unit)
