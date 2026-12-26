package io.github.cmdjulian.tippkurve.ui

import androidx.compose.ui.window.DialogProperties

/** For a dialog that also fills the edges of the screen, and keeps its content away from them by itself. */
internal expect fun fullScreenDialog(): DialogProperties
