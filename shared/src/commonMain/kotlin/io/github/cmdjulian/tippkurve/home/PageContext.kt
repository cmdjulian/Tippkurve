package io.github.cmdjulian.tippkurve.home

import androidx.compose.ui.input.key.KeyEvent
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.Season

/** What a page of its own needs to know about the open group. A page loads again whenever [refreshes] changes. */
internal data class PageContext(
    val community: Community,
    /** Null is the current season. */
    val season: Season?,
    val refreshes: Int,
    val onSessionExpired: () -> Unit,
    val hooks: PageHooks = PageHooks(),
)

/** What the open page decides before the screen around it does. */
internal class PageHooks {
    /** Returns true for the keys that the page uses itself. */
    var onKey: (KeyEvent) -> Boolean = { false }

    /** Returns true if the page first asks the user, and goes on with the given action afterwards. */
    var onLeave: (() -> Unit) -> Boolean = { false }
}
