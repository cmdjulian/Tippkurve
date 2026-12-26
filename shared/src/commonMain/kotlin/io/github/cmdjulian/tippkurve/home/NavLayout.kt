package io.github.cmdjulian.tippkurve.home

import androidx.compose.runtime.Composable

/** How to get from page to page. It depends on the device alone, so that no window size ever changes it. */
internal enum class NavLayout {
    /** For phones, where a thumb reaches the bottom of the screen. */
    Tabs,

    /** For tablets. The menu slides over the page and leaves it all the room. */
    OverlayMenu,

    /** For computers. The menu is a part of the window until the user hides it. */
    Sidebar,
}

@Composable
internal expect fun deviceNavLayout(): NavLayout
