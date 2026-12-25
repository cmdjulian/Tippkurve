package io.github.cmdjulian.tippkurve.login

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

// Compose Desktop has no built-in web view, so signing in is only available on Android and iOS for now.
@Composable
internal actual fun KicktippLoginView(
    onReady: () -> Unit,
    onError: () -> Unit,
    onLoggedIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    LaunchedEffect(Unit) { onReady() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Text("Der Login ist auf dem Desktop noch nicht verfügbar.")
    }
}

internal actual fun checkKicktippSession(onResult: (Boolean) -> Unit) = onResult(false)

internal actual fun clearKicktippSession(onCleared: () -> Unit) = onCleared()
