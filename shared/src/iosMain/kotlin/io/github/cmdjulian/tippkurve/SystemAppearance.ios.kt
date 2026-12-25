package io.github.cmdjulian.tippkurve

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIUserInterfaceStyle

@Composable
internal actual fun SystemAppearance(mode: ThemeMode, dark: Boolean) {
    val controller = LocalUIViewController.current
    LaunchedEffect(controller, mode) {
        // The status bar takes its color from the style of the whole window.
        (controller.view.window ?: controller.view).overrideUserInterfaceStyle = when (mode) {
            ThemeMode.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeMode.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeMode.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
    }
}
