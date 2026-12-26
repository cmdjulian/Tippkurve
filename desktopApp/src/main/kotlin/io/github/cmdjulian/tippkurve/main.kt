package io.github.cmdjulian.tippkurve

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.window.WindowAppearance
import dev.nucleusframework.window.WindowAppearanceMode
import io.github.cmdjulian.tippkurve.save.OpenSaves
import kotlinx.coroutines.launch

/** For the taskbar on Windows and Linux. macOS takes the icon of the app bundle instead. */
private val windowIcon by lazy {
    val bytes = checkNotNull(object {}.javaClass.getResourceAsStream("/icon.png")).use { it.readBytes() }
    BitmapPainter(bytes.decodeToImageBitmap())
}

// Compose's own windows cannot show the system's web view, which the Kicktipp login needs.
fun main() = nucleusApplication {
    val scope = rememberCoroutineScope()
    Window(
        onCloseRequest = {
            scope.launch {
                OpenSaves.finish()
                exitApplication()
            }
        },
        state = rememberWindowState(size = DpSize(1340.dp, 860.dp)),
        title = "Tippkurve",
        icon = windowIcon,
    ) {
        // Leaves enough room for the page next to the sidebar.
        LaunchedEffect(Unit) { nucleusWindow.setMinimumSize(DpSize(760.dp, 540.dp)) }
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
