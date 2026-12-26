package io.github.cmdjulian.tippkurve.home

import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.Season

/** What a page of its own needs to know about the open group. A page loads again whenever [refreshes] changes. */
internal data class PageContext(
    val community: Community,
    /** Null is the current season. */
    val season: Season?,
    val refreshes: Int,
    val onSessionExpired: () -> Unit,
)
