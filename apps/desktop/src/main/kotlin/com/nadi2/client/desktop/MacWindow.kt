package com.nadi2.client.desktop

import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import com.nadi2.client.ui.TitleBarAction
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.files.LocalTrackpadPinch
import com.nadi2.client.ui.files.TrackpadPinch
import com.nadi2.client.ui.macSetting
import com.nadi2.client.ui.onDoublePress
import com.nadi2.client.ui.titleBarAction
import java.awt.Frame
import java.lang.reflect.Proxy
import javax.swing.JComponent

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
    val pinch = remember(window) { if (isMac) TrackpadPinch() else null }
    DisposableEffect(pinch) {
        val stop = pinch?.let { onTrackpadPinch(window.rootPane, it::zoomBy) }
        onDispose { stop?.invoke() }
    }
    CompositionLocalProvider(LocalWindowChrome provides chrome, LocalTrackpadPinch provides pinch, content = content)
}

/** Zooms the window, or puts it back, as a double-click on a native title bar does. */
private fun titleBarDoubleClicked(window: Frame) {
    when (titleBarAction(macSetting("AppleActionOnDoubleClick"))) {
        TitleBarAction.ZOOM -> window.extendedState = window.extendedState xor Frame.MAXIMIZED_BOTH
        TitleBarAction.MINIMIZE -> window.extendedState = window.extendedState or Frame.ICONIFIED
        TitleBarAction.NOTHING -> Unit
    }
}

/**
 * Tells [onZoom] of each step of a trackpad pinch over [pane], and returns what stops it. Java has
 * the Mac's gestures only in a package of its own that the app's `--add-exports` opens, so it is
 * called by name; null when it is not there.
 */
private fun onTrackpadPinch(pane: JComponent, onZoom: (Float) -> Unit): (() -> Unit)? = runCatching {
    val listenerType = Class.forName("com.apple.eawt.event.MagnificationListener")
    val magnification = Class.forName("com.apple.eawt.event.MagnificationEvent").getMethod("getMagnification")
    val listener = Proxy.newProxyInstance(listenerType.classLoader, arrayOf(listenerType)) { proxy, method, args ->
        when (method.name) {
            "magnify" -> onZoom(1f + (magnification.invoke(args[0]) as Double).toFloat())
            "equals" -> proxy === args[0]
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "Nadi2 pinch listener"
            else -> null
        }
    }
    val gestures = Class.forName("com.apple.eawt.event.GestureUtilities")
    val gestureListener = Class.forName("com.apple.eawt.event.GestureListener")
    gestures.getMethod("addGestureListenerTo", JComponent::class.java, gestureListener).invoke(null, pane, listener)
    val remove = gestures.getMethod("removeGestureListenerFrom", JComponent::class.java, gestureListener)
    val stop: () -> Unit = { remove.invoke(null, pane, listener) }
    stop
}.onFailure { System.err.println("Nadi Bot: no trackpad pinch: $it") }.getOrNull()
