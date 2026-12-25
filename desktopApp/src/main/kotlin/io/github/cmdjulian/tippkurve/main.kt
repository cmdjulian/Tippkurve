package io.github.cmdjulian.tippkurve

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.window.WindowAppearance
import dev.nucleusframework.window.WindowAppearanceMode

// Compose's own windows cannot show the system's web view, which the Kicktipp login needs.
fun main() = nucleusApplication {
    Window(
        onCloseRequest = ::exitApplication,
        state = rememberWindowState(size = DpSize(1340.dp, 860.dp)),
        title = "Tippkurve",
    ) {
        App { mode ->
            WindowAppearance(
                when (mode) {
                    ThemeMode.System -> WindowAppearanceMode.System
                    ThemeMode.Light -> WindowAppearanceMode.Light
                    ThemeMode.Dark -> WindowAppearanceMode.Dark
                },
            )
        }
    }
}
