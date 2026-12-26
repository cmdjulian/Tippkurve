package io.github.cmdjulian.tippkurve.league

import androidx.compose.runtime.Composable
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext

/** Fixtures, league table and rules of the open group. */
@Composable
internal fun LeaguePage(context: PageContext) {
    Message(context.community.name)
}
