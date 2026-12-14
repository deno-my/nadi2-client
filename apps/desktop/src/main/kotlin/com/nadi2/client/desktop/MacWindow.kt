package com.nadi2.client.desktop

import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import com.nadi2.client.ui.TitleBarAction
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.macSetting
import com.nadi2.client.ui.onDoublePress
import com.nadi2.client.ui.titleBarAction
import java.awt.Frame

/** True on macOS, where the window keeps its native traffic lights over a transparent title bar. */
val isMac: Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")

/**
 * The native window around the app. On macOS the title bar turns transparent and the app's content
 * runs up under it: the traffic lights stay where they are, the app's 52-point top bars take the
 * title bar's place, the window can be dragged by them, and a double-click on them does what System Settings
 * has for title bars. Other systems keep their own title bar.
 */
@Composable
fun FrameWindowScope.NativeWindowChrome(content: @Composable () -> Unit) {
    val chrome = remember(window) {
        if (isMac) {
            window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
            window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
            window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
            WindowChrome(
                // The traffic lights end about 70 points from the left edge.
                titleBarInset = 72.dp,
                dragArea = { modifier, inner -> WindowDraggableArea(modifier.onDoublePress { titleBarDoubleClicked(window) }) { inner() } },
            )
        } else {
            WindowChrome()
        }
    }
    CompositionLocalProvider(LocalWindowChrome provides chrome, content = content)
}

/** Zooms the window, or puts it back, as a double-click on a native title bar does. */
private fun titleBarDoubleClicked(window: Frame) {
    when (titleBarAction(macSetting("AppleActionOnDoubleClick"))) {
        TitleBarAction.ZOOM -> window.extendedState = window.extendedState xor Frame.MAXIMIZED_BOTH
        TitleBarAction.MINIMIZE -> window.extendedState = window.extendedState or Frame.ICONIFIED
        TitleBarAction.NOTHING -> Unit
    }
}
