package io.github.cmdjulian.tippkurve

import androidx.compose.ui.window.ComposeUIViewController

/** Named like a class, because it creates one for Swift. */
@Suppress("ktlint:standard:function-naming", "FunctionName", "kotlin:S100")
fun MainViewController() = ComposeUIViewController { App() }
