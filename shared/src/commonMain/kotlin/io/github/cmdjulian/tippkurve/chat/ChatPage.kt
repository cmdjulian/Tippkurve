package io.github.cmdjulian.tippkurve.chat

import androidx.compose.runtime.Composable
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext

/** The chats of the open group. */
@Composable
internal fun ChatPage(context: PageContext) {
    Message(context.community.name)
}
