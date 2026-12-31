package com.nadi2.client.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.LocalWindowZoom
import com.nadi2.client.ui.WindowPlace
import com.nadi2.client.ui.WindowZoom
import com.nadi2.client.ui.menu.WindowActions
import com.nadi2.client.ui.pointask.OrdinaryWindow
import com.nadi2.client.ui.pointask.putInFront
import java.awt.AWTEvent
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.desktop.AppReopenedListener
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * The app's one window. It opens where it was last time. On a Mac closing it leaves the app running,
 * for its notifications and the menu bar; the Dock, the menu bar icon, a link and a notification
 * bring it back. Elsewhere closing it quits.
 */
class MainWindow(private val preferences: LocalPreferences, private val commands: AppCommands) : WindowActions {
    /** Whether the window is the one in use; notifications wait for the background. */
    val active = MutableStateFlow(true)

    /** Ends the app; set once there is one. */
    var onQuit: () -> Unit = {}

    /** Whether quitting has to wait for the person, who is asked in the window; what it is given then quits. */
    var asksBeforeQuit: (quit: () -> Unit) -> Boolean = { false }

    /** Whether something has to end before the app does; it then quits by itself, a moment later. */
    var endsBeforeQuit: (quit: () -> Unit) -> Boolean = { false }

    private val zoom = WindowZoom(preferences)
    private var scale by mutableStateOf(zoom.scale)
    private var shown by mutableStateOf(true)
    private var frame: ComposeWindow? = null

    private val screens = GraphicsEnvironment.getLocalGraphicsEnvironment().let { all ->
        (listOf(all.defaultScreenDevice) + all.screenDevices).distinct().map { device ->
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(device.defaultConfiguration)
            device.defaultConfiguration.bounds.let { Rectangle(it.x + insets.left, it.y + insets.top, it.width - insets.left - insets.right, it.height - insets.top - insets.bottom) }
        }
    }
    private var place = WindowPlace.saved(preferences, screens) ?: WindowPlace.first(screens.first())
    private val state = WindowState(
        placement = if (place.fullScreen) WindowPlacement.Fullscreen else if (place.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = WindowPosition(place.bounds.x.dp, place.bounds.y.dp),
        size = DpSize(place.bounds.width.dp, place.bounds.height.dp),
    )

    @Composable
    fun Content(title: String, content: @Composable FrameWindowScope.() -> Unit) {
        val keys = WindowKeys(commands, ::scale)
        Window(onCloseRequest = ::close, state = state, visible = shown, title = title, onPreviewKeyEvent = keys::preview, onKeyEvent = keys::rest) {
            DisposableEffect(window) {
                frame = window
                window.minimumSize = Dimension(390, 480)
                val focus = object : WindowFocusListener {
                    override fun windowGainedFocus(e: WindowEvent?) { active.value = true }
                    override fun windowLostFocus(e: WindowEvent?) { active.value = false }
                }
                window.addWindowFocusListener(focus)
                // The side buttons of a mouse, as in a browser.
                val sides = AWTEventListener { event ->
                    if (event is MouseEvent && event.id == MouseEvent.MOUSE_PRESSED) when (event.button) {
                        SIDE_BACK -> commands.send(AppCommand.Back)
                        SIDE_FORWARD -> commands.send(AppCommand.Forward)
                    }
                }
                Toolkit.getDefaultToolkit().addAWTEventListener(sides, AWTEvent.MOUSE_EVENT_MASK)
                val stopSwipes = if (isMac) onTrackpadSwipe(window.rootPane) { commands.send(if (it < 0) AppCommand.Back else AppCommand.Forward) } else null
                onDispose {
                    stopSwipes?.invoke()
                    Toolkit.getDefaultToolkit().removeAWTEventListener(sides)
                    window.removeWindowFocusListener(focus)
                    frame = null
                }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { listOf(state.position, state.size, state.placement, state.isMinimized) }.collectLatest {
                    delay(SAVE_MS)
                    save()
                }
            }
            NativeWindowChrome(scale) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale), LocalWindowZoom provides scale) { content() }
            }
        }
    }

    /** Has the Dock, and Quit and Settings of the app menu, reach the window. Call it before the app starts. */
    fun listen() {
        if (!Desktop.isDesktopSupported()) return
        val desktop = Desktop.getDesktop()
        if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) desktop.addAppEventListener(AppReopenedListener { show() })
        if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) desktop.setPreferencesHandler {
            show()
            commands.send(AppCommand.Settings)
        }
        if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) desktop.setQuitHandler { _, response ->
            if (asksBeforeQuit(::end)) {
                show()
                response.cancelQuit()
            } else {
                save()
                if (!endsBeforeQuit(response::performQuit)) response.performQuit()
            }
        }
    }

    private fun save() {
        if (state.isMinimized || !shown) return
        val at = state.position
        val floating = state.placement == WindowPlacement.Floating && at.isSpecified
        val bounds = if (floating) Rectangle(at.x.value.roundToInt(), at.y.value.roundToInt(), state.size.width.value.roundToInt(), state.size.height.value.roundToInt()) else place.bounds
        place = WindowPlace(bounds, maximized = state.placement == WindowPlacement.Maximized, fullScreen = state.placement == WindowPlacement.Fullscreen)
        place.save(preferences)
    }

    override fun show() = SwingUtilities.invokeLater {
        shown = true
        state.isMinimized = false
        // Once the window is there again.
        SwingUtilities.invokeLater {
            frame?.let {
                if (it.extendedState and Frame.ICONIFIED != 0) it.extendedState = it.extendedState and Frame.ICONIFIED.inv()
                // The keyboard goes back to where it was; the frame itself takes no typing.
                it.toFront()
            }
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) Desktop.getDesktop().requestForeground(true)
        }
    }

    /** This window for a bot that raises another app over it. */
    internal fun asOwnWindow(shell: AppShell) = object : OrdinaryWindow {
        override val place get() = frame?.takeIf { it.isShowing && it.extendedState and Frame.ICONIFIED == 0 }?.bounds?.let { ScreenBox(it.x, it.y, it.width, it.height) }
        override val hasKeyboard get() = frame?.isFocused == true
        override val asks get() = shell.asking
        override fun comeBack(withKeyboard: Boolean) = if (withKeyboard) show() else frame?.let(::putInFront) ?: Unit
    }

    /**
     * Has the person see a question that came by itself: a hidden or minimised window is shown, one behind other
     * apps bounces the Dock icon once. The keyboard stays with the app the person types in.
     */
    fun attend() = SwingUtilities.invokeLater {
        when (attentionFor(shown, state.isMinimized, active.value)) {
            Attention.SHOW -> {
                frame?.isAutoRequestFocus = false
                shown = true
                state.isMinimized = false
                // Once the window is there again, as it takes the keyboard only when asked to.
                SwingUtilities.invokeLater {
                    frame?.let { if (it.extendedState and Frame.ICONIFIED != 0) it.extendedState = it.extendedState and Frame.ICONIFIED.inv() }
                    SwingUtilities.invokeLater { frame?.isAutoRequestFocus = true }
                }
            }
            Attention.BOUNCE -> runCatching {
                Taskbar.getTaskbar().takeIf { it.isSupported(Taskbar.Feature.USER_ATTENTION) }?.requestUserAttention(true, false)
            }
            Attention.NONE -> Unit
        }
    }

    override fun close() {
        save()
        if (!isMac) return onQuit()
        val hide = {
            shown = false
            active.value = false
        }
        if (state.placement != WindowPlacement.Fullscreen) return hide()
        // Hidden while it has the whole screen, it would leave an empty one behind.
        state.placement = WindowPlacement.Floating
        Timer(LEAVE_FULL_SCREEN_MS) { hide() }.apply { isRepeats = false }.start()
    }

    override fun minimize() {
        state.isMinimized = true
    }

    override fun zoom() {
        state.placement = if (state.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized
    }

    override fun toggleFullScreen() {
        state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen
    }

    override fun scale(by: Int) {
        zoom.change(by)
        scale = zoom.scale
    }

    override fun quit() {
        if (asksBeforeQuit(::end)) show() else end()
    }

    private fun end() {
        save()
        if (!endsBeforeQuit { onQuit() }) onQuit()
    }

    private companion object {
        const val SAVE_MS = 500L
        const val LEAVE_FULL_SCREEN_MS = 1_000
        const val SIDE_BACK = 4
        const val SIDE_FORWARD = 5
    }
}

/** What a question that came by itself asks of the window. */
internal enum class Attention { SHOW, BOUNCE, NONE }

/** Nothing while the window is in front, so that nothing moves under the person's hands. */
internal fun attentionFor(shown: Boolean, minimized: Boolean, inFront: Boolean): Attention = when {
    !shown || minimized -> Attention.SHOW
    !inFront -> Attention.BOUNCE
    else -> Attention.NONE
}
