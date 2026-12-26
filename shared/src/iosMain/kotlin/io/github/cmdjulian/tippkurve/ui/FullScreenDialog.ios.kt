package io.github.cmdjulian.tippkurve.ui

import androidx.compose.ui.window.DialogProperties

internal actual fun fullScreenDialog(): DialogProperties =
    DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)
