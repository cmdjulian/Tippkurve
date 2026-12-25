package io.github.cmdjulian.tippkurve

import androidx.compose.runtime.Composable

/** The title bar belongs to the window, so the desktop app adapts it itself. */
@Composable
internal actual fun SystemAppearance(mode: ThemeMode, dark: Boolean) = Unit
