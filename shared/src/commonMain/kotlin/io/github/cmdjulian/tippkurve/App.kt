package io.github.cmdjulian.tippkurve

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.home.HomeScreen
import io.github.cmdjulian.tippkurve.login.LoginScreen
import io.github.cmdjulian.tippkurve.login.WelcomeScreen
import io.github.cmdjulian.tippkurve.login.checkKicktippSession
import io.github.cmdjulian.tippkurve.login.clearKicktippSession
import io.github.cmdjulian.tippkurve.ui.footballerBackground
import kotlinx.coroutines.launch

private const val THEME_KEY = "theme"
private const val SIDEBAR_KEY = "sidebar"

private enum class Screen { Starting, Welcome, Login, Home }

/** [windowAppearance] adapts what is drawn around the app, on platforms where that belongs to the window. */
@Composable
fun App(windowAppearance: @Composable (ThemeMode) -> Unit = {}) {
    val settings = remember { Settings() }
    var themeMode by remember { mutableStateOf(themeModeOf(settings.getStringOrNull(THEME_KEY))) }
    val themeChoice = ThemeChoice(themeMode) {
        themeMode = it
        settings.putString(THEME_KEY, it.name)
    }
    var sidebarVisible by remember { mutableStateOf(settings.getBoolean(SIDEBAR_KEY, true)) }
    windowAppearance(themeMode)
    TippkurveTheme(themeChoice) {
        var screen by rememberSaveable { mutableStateOf(Screen.Starting) }
        // Gives every login its own state, so nothing from a previous account or session is left over.
        var loginCount by rememberSaveable { mutableIntStateOf(0) }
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
            AnimatedContent(screen, Modifier.fillMaxSize().footballerBackground()) { current ->
                val modifier = Modifier.fillMaxSize().padding(padding)
                val narrow = modifier.wrapContentWidth().widthIn(max = 600.dp).fillMaxSize()
                when (current) {
                    Screen.Starting -> Box(modifier)

                    Screen.Welcome -> WelcomeScreen(onLogin = { screen = Screen.Login }, modifier = narrow)

                    Screen.Login -> LoginScreen(
                        onLoggedIn = {
                            loginCount++
                            screen = Screen.Home
                            scope.launch { snackbarHostState.showSnackbar("Login Successful") }
                        },
                        onCancel = { screen = Screen.Welcome },
                        modifier = narrow,
                    )

                    Screen.Home -> HomeScreen(
                        sessionKey = "home-$loginCount",
                        onLogout = { clearKicktippSession { screen = Screen.Welcome } },
                        onSessionExpired = {
                            // Without this the stale cookie would count as a successful login right away.
                            clearKicktippSession {
                                screen = Screen.Login
                                scope.launch { snackbarHostState.showSnackbar("Bitte melde dich neu an.") }
                            }
                        },
                        sidebarVisible = sidebarVisible,
                        onShowSidebar = {
                            sidebarVisible = it
                            settings.putBoolean(SIDEBAR_KEY, it)
                        },
                        // The tabs at the bottom reach the edge of the screen.
                        modifier = Modifier.fillMaxSize().padding(
                            start = padding.calculateStartPadding(LocalLayoutDirection.current),
                            top = padding.calculateTopPadding(),
                            end = padding.calculateEndPadding(LocalLayoutDirection.current),
                        ),
                        bottomInset = padding.calculateBottomPadding(),
                    )
                }
            }
        }
    }
}
