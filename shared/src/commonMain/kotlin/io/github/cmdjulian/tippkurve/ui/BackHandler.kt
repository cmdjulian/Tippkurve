package io.github.cmdjulian.tippkurve.ui

import androidx.compose.runtime.Composable

/** Reacts to the back gesture of Android. Other platforms have none, there Escape and the arrow do the same. */
@Composable
internal expect fun BackHandler(enabled: Boolean, onBack: () -> Unit)
