package io.github.cmdjulian.tippkurve

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import dev.nucleusframework.application.SingleInstanceRestoreEffect
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.autolaunch.AutoLaunch
import dev.nucleusframework.tray.Tray
import dev.nucleusframework.window.WindowAppearance
import dev.nucleusframework.window.WindowAppearanceMode
import io.github.cmdjulian.tippkurve.save.OpenSaves
import kotlinx.coroutines.launch

/** For the taskbar on Windows and Linux. macOS takes the icon of the app bundle instead. */
private val windowIcon by lazy {
    val bytes = checkNotNull(object {}.javaClass.getResourceAsStream("/icon.png")).use { it.readBytes() }
    BitmapPainter(bytes.decodeToImageBitmap())
}

/** The background of the app icon would be a plain square in the menu bar, so this is just the curve. */
private val trayIcon = ImageVector.Builder("Tippkurve", 24.dp, 24.dp, 24f, 24f)
    .addPath(PathParser().parsePathString("M3.5,18.49l6,-6.01 4,4L22,6.92l-1.41,-1.41 -7.09,7.97 -4,-4L2,16.99z").toNodes(), fill = SolidColor(Color.Black))
    .build()

/**
 * What Nucleus' own Gradle plugin would write into the package. It names the entry for the autostart and the lock that
 * keeps the app from running twice.
 */
private fun describeApp() {
    if (!BackgroundApp.isInstalled) return
    val system = System.getProperty("os.name")
    System.setProperty("nucleus.app.id", "io.github.cmdjulian.tippkurve")
    System.setProperty("nucleus.app.name", "Tippkurve")
    val type = when {
        system.startsWith("Mac") -> "dmg"

        system.startsWith("Windows") -> "msi"

        // Set by the AppImage itself, which the autostart has to start instead of what is unpacked for this run only.
        System.getenv("APPIMAGE") != null -> "appimage"

        else -> "deb"
    }
    System.setProperty("nucleus.executable.type", type)
}

// Compose's own windows cannot show the system's web view, which the Kicktipp login needs.
fun main(args: Array<String>) {
    describeApp()
    nucleusApplication(args, dockIconFollowsWindows = true) {
        val scope = rememberCoroutineScope()
        // Started by the system, the app stays in the background until somebody wants to see it.
        var visible by remember { mutableStateOf(!(BackgroundApp.isOn && AutoLaunch.wasStartedAtLogin(args))) }
        fun open() {
            scope.launch { visible = true }
        }
        fun quit() {
            scope.launch {
                OpenSaves.finish()
                exitApplication()
            }
        }
        LaunchedEffect(Unit) {
            BackgroundApp.onOpen = ::open
            BackgroundApp.run()
        }
        SingleInstanceRestoreEffect { visible = true }
        if (BackgroundApp.isOn) {
            Tray(icon = trayIcon, tooltip = "Tippkurve", primaryAction = ::open) {
                Item(label = "Tippkurve öffnen") { open() }
                Divider()
                Item(label = "Beenden") { quit() }
            }
        }
        Window(
            onCloseRequest = {
                if (BackgroundApp.isOn && !isQuitting) {
                    visible = false
                    scope.launch { OpenSaves.finish() }
                } else {
                    quit()
                }
            },
            visible = visible,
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
}
