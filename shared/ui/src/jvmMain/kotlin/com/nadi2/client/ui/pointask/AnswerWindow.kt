package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.isDeviceInDarkTheme
import com.nadi2.client.ui.theme.LocalNadi2Colors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.Dimension
import java.awt.MouseInfo
import java.awt.Toolkit
import java.awt.event.KeyEvent
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The window of the answer panel. All of it is called on the drawing thread. */
internal interface AnswerScreen {
    /** Makes it ahead, as for [PointScreens.prepare]. */
    fun prepare()

    /** Shows [panel] with the keyboard on the screen of what was asked [about]: where the person last put it there, or else beside that. */
    fun open(panel: AnswerPanel, about: ScreenBox)

    /** Makes room while the person points at more. */
    fun hide()

    /** Is back where it was, with the keyboard. */
    fun show()

    /** Whether keys go to it. */
    suspend fun hasKeyboard(): Boolean

    /** Whether [makeWay] would do anything. */
    suspend fun isInTheWay(at: ScreenPlace?): Boolean

    /** Gives the keyboard back, and leaves the screen while it is over [at]. Null when it was not in the way. */
    suspend fun makeWay(at: ScreenPlace?): Way?

    /** Moves it into sight when its screen is gone. */
    fun stayInSight()

    fun close()
}

/**
 * A panel like those of [PointPanels], over other apps and without its app coming to the front. It has the keyboard
 * when it opens and when it is clicked. The app behind takes it back as soon as it is clicked itself.
 */
internal class AnswerWindow(private val settings: AppSettingsStore, private val shell: AppShell, private val preferences: LocalPreferences, private val keys: KeyGuard) : AnswerScreen {
    private var window: ComposeWindow? = null
    private var panel by mutableStateOf<AnswerPanel?>(null)

    /** Changes each time it is shown or hidden, so that [makeWay] brings back only what is still wanted. */
    private var turn = 0

    /** Where the panel itself is, without the room for its shadow. */
    private var place: ScreenBox
        get() = window!!.location.let { ScreenBox(it.x + SHADOW, it.y + SHADOW, PanelPlace.WIDTH, PanelPlace.HEIGHT) }
        set(value) = window!!.setLocation(value.x - SHADOW, value.y - SHADOW)

    /** Dropped, all of it is in sight on the screen under the pointer, as it opens there again. */
    private val drag = PanelDrag(CoroutineScope(SupervisorJob() + Dispatchers.Main), { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, MouseButton::isDown, { place }, { place = it }) { box, at ->
        val dropped = PanelPlace.dropped(box, at, usable())
        place = dropped
        PanelPlace.save(preferences, dropped)
    }

    override fun prepare() {
        if (window == null) window = pointWindow(screens().first(), Dimension(PanelPlace.WIDTH + SHADOW * 2, PanelPlace.HEIGHT + SHADOW * 2), onKey = ::hear, onKeyLeft = ::press) { panel?.let { Panel(it) } }
    }

    override fun open(panel: AnswerPanel, about: ScreenBox) {
        prepare()
        this.panel = panel
        place = PanelPlace.first(preferences, about, usable())
        show()
    }

    override fun show() {
        val window = window ?: return
        turn++
        val native = window.native
        window.appear(withKeyboard = true)
        // The guard hears every key pressed in this app, and the person may be in its own window.
        keys.keep { chord ->
            val here = native.isKey()
            if (here && chord.closesPanel) SwingUtilities.invokeLater { panel?.onClose?.invoke() }
            here && chord.keptFromApp
        }
    }

    private fun ComposeWindow.appear(withKeyboard: Boolean) {
        isAutoRequestFocus = withKeyboard
        isVisible = true
        val native = native
        MacSharePicker.runOnMain { overEverything(native, clearParts = false) }
        if (withKeyboard) takeKeyboard()
    }

    override suspend fun hasKeyboard() = window?.hasKeyboard() == true

    override suspend fun isInTheWay(at: ScreenPlace?): Boolean = window?.takeIf { it.isVisible }?.let { it.isOver(at) || it.hasKeyboard() } == true

    /** With the room for its shadow, as that counts for the helper too. */
    private fun ComposeWindow.isOver(at: ScreenPlace?) = at != null && at in bounds.toScreenBox()

    override suspend fun makeWay(at: ScreenPlace?): Way? {
        val window = window?.takeIf { it.isVisible } ?: return null
        val before = turn
        val hadKeyboard = window.hasKeyboard()
        val over = window.isOver(at)
        if (turn != before || !hadKeyboard && !over) return null
        val now = ++turn
        val way = Way(hadKeyboard) { withKeyboard ->
            if (turn == now) {
                if (!window.isVisible) window.appear(withKeyboard) else if (withKeyboard) window.takeKeyboard()
            }
        }
        way.unlessItFails {
            // macOS gives the keyboard back to the app behind only when the window that has it leaves the screen.
            window.leaveNow()
            if (!over && turn == now) window.appear(withKeyboard = false)
        }
        return way
    }

    override fun hide() {
        turn++
        drag.end()
        keys.keep(null)
        window?.leaveScreen()
    }

    override fun stayInSight() {
        if (drag.active) return
        val now = place
        val seen = PanelPlace.inSight(now, usable())
        if (seen != now) place = seen
    }

    override fun close() {
        panel = null
        hide()
    }

    private fun hear(event: KeyEvent): Boolean {
        panel?.writing?.hear(event)
        return false
    }

    private fun press(event: KeyEvent): Boolean {
        if (event.id != KeyEvent.KEY_PRESSED || event.keyCode != KeyEvent.VK_ESCAPE) return false
        val panel = panel ?: return false
        if (panel.writing.text.composition != null || panel.writing.asks) return false
        panel.onClose()
        return true
    }

    @Composable
    private fun Panel(panel: AnswerPanel) {
        val chosen by settings.settings.collectAsState()
        LetsSystemAsk(panel.writing) { under -> window?.let { onMain { it.native.goUnder(under) } } }
        ProvideAppLanguage(chosen.language.tag) {
            Nadi2Theme(darkTheme = chosen.appearance.isDark(isDeviceInDarkTheme()), formFactor = Nadi2FormFactor.DESKTOP) {
                // A question over the panel would otherwise also dim the clear parts around it.
                CompositionLocalProvider(LocalNadi2Colors provides Nadi2Theme.colors.copy(overlay = Color.Transparent)) {
                    shell.aroundMessages {
                        Box(Modifier.fillMaxSize().takesKeyboard().padding(SHADOW.dp)) { AnswerView(panel, bar = Modifier.drags(drag)) }
                    }
                }
            }
        }
    }

    /** Java does not notice by itself that a click gave this window the keyboard. */
    private fun Modifier.takesKeyboard() = pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press && window?.isFocused == false) window?.takeKeyboard()
            }
        }
    }

    private companion object {
        /** The room around the panel for its shadow. */
        const val SHADOW = 40

        fun usable(): List<PanelScreen> = screens().map { screen ->
            val taken = Toolkit.getDefaultToolkit().getScreenInsets(screen)
            val all = screen.bounds.toScreenBox()
            PanelScreen(all, ScreenBox(all.x + taken.left, all.y + taken.top, all.width - taken.left - taken.right, all.height - taken.top - taken.bottom))
        }
    }
}
