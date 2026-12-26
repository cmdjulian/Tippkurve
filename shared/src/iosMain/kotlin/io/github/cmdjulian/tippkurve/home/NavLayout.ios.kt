package io.github.cmdjulian.tippkurve.home

import androidx.compose.runtime.Composable
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad

@Composable
internal actual fun deviceNavLayout(): NavLayout =
    if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) NavLayout.OverlayMenu else NavLayout.Tabs
