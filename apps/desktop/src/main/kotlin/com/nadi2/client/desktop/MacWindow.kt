package com.nadi2.client.desktop

import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import com.nadi2.client.ui.MacWindowButtons
import com.nadi2.client.ui.TitleBarAction
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.files.LocalTrackpadPinch
import com.nadi2.client.ui.files.TrackpadPinch
import com.nadi2.client.ui.macSetting
import com.nadi2.client.ui.onDoublePress
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.titleBarAction
import java.awt.Frame
import java.lang.reflect.Proxy
import javax.swing.JComponent

/** True on macOS, where the window keeps its native traffic lights over a transparent title bar. */
val isMac: Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")

/**
 * The native window around the app. On macOS the title bar turns transparent and the app's content
 * runs up under it: the traffic lights stand in the middle of the app's top strip ([MacWindowButtons]), which
 * takes the title bar's place, the window can be dragged by them, and a double-click on them does what System Settings
 * has for title bars. Other systems keep their own title bar.
 */
@Composable
fun FrameWindowScope.NativeWindowChrome(/** What the content is drawn larger by; the window's own buttons stay as they are. */ scale: Float = 1f, content: @Composable () -> Unit) {
    val buttons = remember(window) { if (isMac) MacWindowButtons(window) else null }
    val chrome = remember(window, scale) {
        if (isMac) {
            window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
            window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
            window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
            WindowChrome(
                // The traffic lights end about 70 points from the left edge.
                titleBarInset = 72.dp / scale,
                dragArea = { modifier, inner -> WindowDraggableArea(modifier.onDoublePress { titleBarDoubleClicked(window) }) { inner() } },
            )
        } else {
            WindowChrome()
        }
    }
    DisposableEffect(window, scale) {
        buttons?.center(Nadi2Layout.windowStripHeight.value * scale)
        onDispose {}
    }
    DisposableEffect(buttons) { onDispose { buttons?.stop() } }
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

/** Tells [onZoom] of each step of a trackpad pinch over [pane], and returns what stops it; null when Java has no gestures here. */
private fun onTrackpadPinch(pane: JComponent, onZoom: (Float) -> Unit): (() -> Unit)? {
    val magnification = runCatching { Class.forName("com.apple.eawt.event.MagnificationEvent").getMethod("getMagnification") }.getOrNull() ?: return null
    return onGesture(pane, "MagnificationListener") { method, event -> if (method == "magnify") onZoom(1f + (magnification.invoke(event) as Double).toFloat()) }
}

/** Tells [onSwipe] of a three-finger swipe to the left (-1) or right (1) over [pane], and returns what stops it. */
internal fun onTrackpadSwipe(pane: JComponent, onSwipe: (Int) -> Unit): (() -> Unit)? = onGesture(pane, "SwipeListener") { method, _ ->
    when (method) {
        "swipedLeft" -> onSwipe(-1)
        "swipedRight" -> onSwipe(1)
    }
}

/**
 * Java has the Mac's gestures only in a package of its own that the app's `--add-exports` opens, so
 * its [listener] is called by name.
 */
private fun onGesture(pane: JComponent, listener: String, heard: (method: String, event: Any) -> Unit): (() -> Unit)? = runCatching {
    val type = Class.forName("com.apple.eawt.event.$listener")
    val proxy = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
        when (method.name) {
            "equals" -> self === args[0]
            "hashCode" -> System.identityHashCode(self)
            "toString" -> "Nadi Bot $listener"
            else -> heard(method.name, args[0]).let { null }
        }
    }
    val gestures = Class.forName("com.apple.eawt.event.GestureUtilities")
    val gestureListener = Class.forName("com.apple.eawt.event.GestureListener")
    gestures.getMethod("addGestureListenerTo", JComponent::class.java, gestureListener).invoke(null, pane, proxy)
    val remove = gestures.getMethod("removeGestureListenerFrom", JComponent::class.java, gestureListener)
    val stop: () -> Unit = { remove.invoke(null, pane, proxy) }
    stop
}.onFailure { System.err.println("Nadi Bot: no trackpad gestures: $it") }.getOrNull()
