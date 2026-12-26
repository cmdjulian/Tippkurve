package io.github.cmdjulian.tippkurve.groups

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.ui.AppDialog

/** Create, find and join groups. [onJoined] gets the slug of a group the user is a member of now. */
@Composable
internal fun GroupsSheet(onJoined: (String) -> Unit, onSessionExpired: () -> Unit, onDismiss: () -> Unit) {
    AppDialog("Neue Runde", maxWidth = 560.dp, onDismiss) { Text("") }
}
