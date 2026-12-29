package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2Layout

/** The least that is left between the window's top strip and a keyboard: about the message box. */
private val LeastRoom = 80.dp

/**
 * Ends what is under the window's top strip over the keyboard. An iPad's small keyboard can float
 * anywhere, and all below its top is reported as covered. One near the top would leave nothing, so
 * it takes no room.
 */
@Composable
internal fun Modifier.overKeyboard(): Modifier =
    windowInsetsPadding(KeyboardRoom(WindowInsets.ime, LocalWindowChrome.current.topInsets(), LocalWindowInfo.current.containerSize.height))

private data class KeyboardRoom(val keyboard: WindowInsets, val top: WindowInsets, val window: Int) : WindowInsets {
    override fun getBottom(density: Density): Int {
        val covered = keyboard.getBottom(density)
        val left = window - covered - top.getTop(density) - with(density) { Nadi2Layout.windowStripHeight.roundToPx() }
        return if (left < with(density) { LeastRoom.roundToPx() }) 0 else covered
    }

    override fun getTop(density: Density): Int = 0
    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int = 0
}
