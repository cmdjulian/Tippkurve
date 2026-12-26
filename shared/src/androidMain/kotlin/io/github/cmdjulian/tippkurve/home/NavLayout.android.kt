package io.github.cmdjulian.tippkurve.home

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

/** The usual limit between phones and tablets, for the shorter side of the screen. */
private const val TABLET_DP = 600

@Composable
internal actual fun deviceNavLayout(): NavLayout {
    // Changes when a foldable is opened.
    val configuration = LocalConfiguration.current
    return remember(configuration) {
        // The whole screen, unlike the configuration of an app in split screen.
        val screen = Resources.getSystem().displayMetrics
        val shorterSide = minOf(screen.widthPixels, screen.heightPixels) / screen.density
        if (shorterSide >= TABLET_DP) NavLayout.OverlayMenu else NavLayout.Tabs
    }
}
