package io.github.cmdjulian.tippkurve

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Tippkurve",
    ) {
        App()
    }
}
