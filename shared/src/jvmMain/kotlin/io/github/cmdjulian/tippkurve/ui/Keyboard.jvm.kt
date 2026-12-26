package io.github.cmdjulian.tippkurve.ui

internal actual val shortcutPrefix: String? = if (System.getProperty("os.name").startsWith("Mac")) "⌘" else "Strg+"
