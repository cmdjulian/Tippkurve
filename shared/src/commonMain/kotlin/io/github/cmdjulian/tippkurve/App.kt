package io.github.cmdjulian.tippkurve

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.login.LoginScreen
import io.github.cmdjulian.tippkurve.login.WelcomeScreen
import io.github.cmdjulian.tippkurve.login.checkKicktippSession
import io.github.cmdjulian.tippkurve.login.clearKicktippSession
import kotlinx.coroutines.launch

private enum class Screen { Starting, Welcome, Login, Home }

@Composable
fun App() {
    TippkurveTheme {
        var screen by rememberSaveable { mutableStateOf(Screen.Starting) }
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            if (screen == Screen.Starting) {
                checkKicktippSession { loggedIn -> screen = if (loggedIn) Screen.Home else Screen.Welcome }
            }
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            AnimatedContent(screen, Modifier.fillMaxSize().padding(padding)) { current ->
                val modifier = Modifier.fillMaxSize()
                when (current) {
                    Screen.Starting -> Box(modifier)

                    Screen.Welcome -> WelcomeScreen(onLogin = { screen = Screen.Login }, modifier = modifier)

                    Screen.Login -> LoginScreen(
                        onLoggedIn = {
                            screen = Screen.Home
                            scope.launch { snackbarHostState.showSnackbar("Login Successful") }
                        },
                        onCancel = { screen = Screen.Welcome },
                        modifier = modifier,
                    )

                    Screen.Home -> HomeScreen(
                        onLogout = { clearKicktippSession { screen = Screen.Welcome } },
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(onLogout: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Du bist drin!", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Text("Mit Kicktipp verbunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onLogout) { Text("Abmelden") }
    }
}
