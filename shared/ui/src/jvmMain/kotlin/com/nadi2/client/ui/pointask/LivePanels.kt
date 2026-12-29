package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.isDeviceInDarkTheme
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.Dimension
import javax.swing.Timer

/** The windows of [ClearPanels] with Live Assist in them, and a small one for why nothing started. */
internal class LivePanels(private val settings: AppSettingsStore, keys: KeyGuard) : LiveScreens {
    private val panels = ClearPanels(keys, onKey = { event -> view?.press(event) == true }) { screen -> view?.let { Layer(it, screen) } }
    private var view by mutableStateOf<LiveView?>(null)
    private val icons = AppIcons()
    private var notice: ComposeWindow? = null
    private var why by mutableStateOf<LiveRefusal?>(null)
    private val noticeEnd = Timer(NOTICE_MILLIS) { leaveNotice() }.apply { isRepeats = false }

    override fun prepare() = panels.prepare()

    override suspend fun open(view: LiveView): List<Long> {
        leaveNotice()
        panels.prepare()
        this.view = view
        return panels.open(view.pointer)
    }

    override fun keyboardAt(place: ScreenPlace) = panels.pointerAt(place)

    override fun changed() = panels.changed()

    override fun close() {
        view = null
        icons.clear()
        panels.close()
    }

    override fun tell(why: LiveRefusal) {
        val screen = screens().first()
        val window = notice ?: pointWindow(screen, Dimension(NOTICE_WIDTH, NOTICE_HEIGHT)) { this.why?.let { LiveThemed(settings) { Box(Modifier.fillMaxSize().padding(24.dp), Alignment.TopCenter) { LiveNotStarted(it) } } } }.also { notice = it }
        this.why = why
        window.setLocation(screen.bounds.x + (screen.bounds.width - NOTICE_WIDTH) / 2, screen.bounds.y + NOTICE_TOP)
        window.isAutoRequestFocus = false
        window.isVisible = true
        val native = window.native
        MacSharePicker.runOnMain { overEverything(native, clearParts = false) }
        noticeEnd.restart()
    }

    private fun leaveNotice() {
        noticeEnd.stop()
        why = null
        notice?.isVisible = false
    }

    @Composable
    private fun Layer(view: LiveView, screen: ScreenBox) {
        val here by remember(view) { derivedStateOf { view.pointer?.let { it in screen } == true } }
        val density = LocalDensity.current
        val mouse = remember(view, density) {
            fun click(at: Offset) = view.click(ScreenPlace(screen.x + (at.x / density.density).toDouble(), screen.y + (at.y / density.density).toDouble()))
            // A hand that moves a little while it clicks still clicks.
            PointMouse({ at, _ -> click(at) }, { _, _ -> }, { at, _ -> click(at) }, {})
        }
        LiveThemed(settings) {
            Box(Modifier.fillMaxSize().then(if (view.asking != null) Modifier else Modifier.pointerHoverIcon(noCursor).onPick(mouse))) {
                LiveLayer(view, screen, pointer = { view.pointer?.takeIf { it in screen }?.let { DpOffset((it.x - screen.x).dp, (it.y - screen.y).dp) } }, here, icons::of)
            }
        }
    }

    private companion object {
        const val NOTICE_MILLIS = 8_000
        const val NOTICE_WIDTH = 480

        /** With room for large text. */
        const val NOTICE_HEIGHT = 320
        const val NOTICE_TOP = 40
    }
}

/** In the look and the language that the person chose for the app. */
@Composable
internal fun LiveThemed(settings: AppSettingsStore, content: @Composable () -> Unit) {
    val chosen by settings.settings.collectAsState()
    ProvideAppLanguage(chosen.language.tag) {
        Nadi2Theme(darkTheme = chosen.appearance.isDark(isDeviceInDarkTheme()), formFactor = Nadi2FormFactor.DESKTOP, content = content)
    }
}
