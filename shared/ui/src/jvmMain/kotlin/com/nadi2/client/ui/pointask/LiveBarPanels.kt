package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.sun.jna.Pointer
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.GraphicsConfiguration
import java.awt.Rectangle
import kotlin.math.ceil

/**
 * A clear window over each screen for the bot's pointer, which lets every click through, and one for the bar that is
 * only as large as what it shows. None of them ever has the keyboard, so no key of the bot can end up in them.
 */
internal class LiveBarPanels(private val settings: AppSettingsStore) : LiveBarScreens {
    private class Panel(val window: ComposeWindow, val screen: ScreenBox)

    private var view by mutableStateOf<LiveBarView?>(null)
    private var layers = emptyList<Panel>()
    private var bar: Panel? = null
    private val icons = AppIcons()

    /** Where the bar is, and where it was until [leftAt]. */
    @Volatile private var over: ScreenBox? = null

    @Volatile private var left: Pair<ScreenBox, Long>? = null

    override suspend fun open(view: LiveBarView): List<Long> {
        val screens = screens()
        if (layers.map { it.screen } != screens.map { it.bounds.toScreenBox() }) dispose()
        this.view = view
        if (layers.isEmpty()) layers = screens.map { screen -> screen.bounds.toScreenBox().let { box -> Panel(barWindow(screen) { Layer(box) }, box) } }
        val screen = screenOf(view)
        val box = screen.bounds.toScreenBox()
        if (bar?.screen != box) {
            bar?.window?.dispose()
            bar = Panel(barWindow(screen, Dimension(FIRST_WIDTH, FIRST_HEIGHT)) { Bar(box) }, box)
        }
        val bar = checkNotNull(bar)
        val through = layers.map { it.window }
        for (window in through + bar.window) if (!window.isVisible) window.isVisible = true
        return onMain {
            // Java sets the level each time it shows a window, so this comes after. The bar is above the pointer.
            for (window in through) window.native.let {
                overEverything(it, clearParts = false)
                send(it, "setIgnoresMouseEvents:", true)
            }
            overEverything(bar.window.native, clearParts = false)
            // Only those that macOS itself says let clicks through.
            through.map { it.native }.filter { it.letsClicksThrough() }.map { number(send(it, "windowNumber")) }
        }.orEmpty()
    }

    /** The one that the middle of the bot's window is on. While there is none the bar stays where it is. */
    private fun screenOf(view: LiveBarView): GraphicsConfiguration {
        val at = view.now.place?.box?.let { ScreenPlace(it.x + it.width / 2.0, it.y + it.height / 2.0) }
        val screens = screens()
        return screens.firstOrNull { at != null && at in it.bounds.toScreenBox() } ?: screens.firstOrNull { it.bounds.toScreenBox() == bar?.screen } ?: screens.first()
    }

    override fun changed(): Boolean {
        val view = view ?: return false
        return layers.map { it.screen } != screens().map { it.bounds.toScreenBox() } || bar?.screen != screenOf(view).bounds.toScreenBox()
    }

    override fun close() {
        view = null
        over = null
        left = null
        icons.clear()
        // The next session begins with nothing of this one.
        dispose()
    }

    private fun dispose() {
        (layers + listOfNotNull(bar)).forEach { it.window.dispose() }
        layers = emptyList()
        bar = null
    }

    override fun isOver(place: ScreenPlace): Boolean =
        over?.contains(place) == true || left?.let { (box, at) -> System.nanoTime() - at < LEFT_NANOS && place in box } == true

    @Composable
    private fun Layer(screen: ScreenBox) {
        view?.let { LiveThemed(settings) { LiveHandLayer(it, screen) } }
    }

    @Composable
    private fun Bar(screen: ScreenBox) {
        val view = view ?: return
        LiveThemed(settings) {
            val density = LocalDensity.current.density
            val room = DpOffset((screen.width - 2 * SHADOW).dp, (screen.height - TOP - 2 * SHADOW).dp)
            Box(
                Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true)
                    .onSizeChanged { size -> EventQueue.invokeLater { fit(screen, ceil(size.width / density).toInt(), ceil(size.height / density).toInt()) } }.padding(SHADOW.dp),
            ) { LiveBar(view, room, icons::of) }
        }
    }

    /** Makes the window as large as the bar and its shadow, so that it is over as little as can be. */
    private fun fit(screen: ScreenBox, width: Int, height: Int) {
        val window = bar?.takeIf { it.screen == screen }?.window ?: return
        window.bounds = Rectangle(screen.x + (screen.width - width) / 2, screen.y + TOP - SHADOW, width, height)
        over?.let { left = it to System.nanoTime() }
        over = ScreenBox(window.x + SHADOW, window.y + SHADOW, width - 2 * SHADOW, height - 2 * SHADOW)
    }

    private companion object {
        const val FIRST_WIDTH = 610
        const val FIRST_HEIGHT = 120
        const val TOP = 40
        const val SHADOW = 20

        /** A click on something is told of after it may have gone. */
        const val LEFT_NANOS = 700_000_000L
    }
}

/** One that never has the keyboard, so the question in it is answered with the mouse alone. */
internal fun barWindow(screen: GraphicsConfiguration, size: Dimension? = null, content: @Composable () -> Unit) = pointWindow(screen, size, content = content).apply {
    focusableWindowState = false
    isAutoRequestFocus = false
}

/** An Objective-C BOOL is one byte; the rest is not defined. */
internal fun Pointer.letsClicksThrough(): Boolean = number(send(this, "ignoresMouseEvents")) and 0xFF != 0L
