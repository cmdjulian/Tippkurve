package io.github.cmdjulian.tippkurve.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon

private enum class PageState { Loading, Ready, Failed }

@Composable
internal fun LoginScreen(onLoggedIn: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var pageState by remember { mutableStateOf(PageState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }

    Column(modifier) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            ActionIcon(AppIcon.Back, "Zurück", Modifier.align(Alignment.CenterStart), onClick = onCancel)
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Anmelden", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "kicktipp.de",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (pageState != PageState.Failed) {
                key(attempt) {
                    KicktippLoginView(
                        styleScript = loginPageStyleScript(MaterialTheme.colorScheme),
                        onReady = { if (pageState == PageState.Loading) pageState = PageState.Ready },
                        onError = { pageState = PageState.Failed },
                        onLoggedIn = onLoggedIn,
                        onBack = onCancel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            PageOverlay(
                pageState = pageState,
                onRetry = {
                    attempt++
                    pageState = PageState.Loading
                },
            )
        }
    }
}

@Composable
private fun PageOverlay(pageState: PageState, onRetry: () -> Unit) {
    AnimatedVisibility(pageState != PageState.Ready, enter = fadeIn(), exit = fadeOut()) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (pageState == PageState.Failed) {
                Text("Kicktipp ist gerade nicht erreichbar.")
                Button(onClick = onRetry, colors = brandButtonColors()) { Text("Erneut versuchen") }
            } else {
                CircularProgressIndicator()
            }
        }
    }
}
