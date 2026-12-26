package io.github.cmdjulian.tippkurve.admin

import androidx.compose.runtime.Composable
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext

/** What only the admin of the open group can change. */
@Composable
internal fun AdminPage(context: PageContext) {
    Message(context.community.name)
}
