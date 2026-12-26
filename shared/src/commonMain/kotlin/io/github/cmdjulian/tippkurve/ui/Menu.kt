package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.extraColors

/** A drop-down menu that also works with the keyboard, which includes closing it with Escape. */
@Composable
internal fun Menu(expanded: Boolean, onDismiss: () -> Unit, offsetX: Dp = 0.dp, border: BorderStroke? = null, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded,
        onDismiss,
        offset = DpOffset(offsetX, 0.dp),
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.extraColors.menu,
        border = border,
    ) {
        val scroll = remember { KeyboardScroll() }
        // Inside the menu, because outside it would move the focus of the screen behind.
        Column(
            Modifier.keyNavigation(scroll, frameGap = (-3).dp) { event -> (event.key == Key.Escape).also { if (it) onDismiss() } },
            content = content,
        )
    }
}
