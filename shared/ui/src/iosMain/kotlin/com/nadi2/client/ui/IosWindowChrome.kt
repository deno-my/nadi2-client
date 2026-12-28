package com.nadi2.client.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.uikit.LocalUIView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.nadi2.client.ui.components.WindowChrome
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPhone
import platform.UIKit.UIView
import platform.UIKit.statusBarManager

/** What iOS draws at the top of the app. */
internal val IosWindowChrome = WindowChrome(topInsets = { ClockInsets(LocalUIView.current, WindowInsets.statusBars) })

/**
 * The top of [bars]. An iPhone on its side hides its clock, but Compose still names a space there,
 * for the screen's round corners. Nothing of the app is in those, so it takes none. An iPad's window
 * always does: with no clock over it, it has the window's buttons.
 */
private class ClockInsets(private val view: UIView, private val bars: WindowInsets) : WindowInsets {
    override fun getTop(density: Density): Int = if (clockHidden()) 0 else bars.getTop(density)
    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getBottom(density: Density): Int = 0

    private fun clockHidden(): Boolean =
        UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPhone && view.window?.windowScene?.statusBarManager?.statusBarHidden == true

    override fun equals(other: Any?): Boolean = other is ClockInsets && other.view == view && other.bars == bars

    override fun hashCode(): Int = 31 * view.hashCode() + bars.hashCode()
}
