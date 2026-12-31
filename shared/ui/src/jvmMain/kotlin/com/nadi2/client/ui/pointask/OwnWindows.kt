package com.nadi2.client.ui.pointask

import androidx.compose.ui.awt.ComposeWindow
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.files.MacSharePicker
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The app's ordinary window, which goes behind another app when that is raised. For the drawing thread. */
interface OrdinaryWindow {
    /** Where it is; null while it is not on the screen. */
    val place: ScreenBox?
    val hasKeyboard: Boolean

    /** Whether it asks the person something. */
    val asks: Boolean

    /** In front again, where its keyboard was in the same place when it had it. */
    fun comeBack(withKeyboard: Boolean)
}

/**
 * All of the app's windows that make way for a bot: the [panels] of Point and Ask, and the [main] one. That one goes
 * behind by itself when the bot's window is raised, so it is only brought back.
 */
class OwnWindows internal constructor(
    private val panels: OwnPanels,
    private val main: OrdinaryWindow,
    /** The process of the app in front; null when the system does not say. */
    private val front: suspend () -> Long?,
    private val drawing: CoroutineContext = Dispatchers.Main,
) : OwnPanels {
    constructor(panels: OwnPanels?, main: OrdinaryWindow) : this(panels ?: NoPanels, main, ::frontProcess)

    override suspend fun <T> aside(work: suspend (OwnPanels.Room) -> T): T = panels.aside { room ->
        val making = Making(room)
        try {
            work(making)
        } finally {
            withContext(NonCancellable) { making.mainBack() }
        }
    }

    private inner class Making(private val room: OwnPanels.Room) : OwnPanels.Room {
        /** The app that was raised over the main window. */
        private var raised: Long? = null
        private var hadKeyboard = false

        override suspend fun clear(at: ScreenPlace?) {
            // A question that came while it was behind has to be seen first.
            if (raised != null && withContext(drawing) { main.asks }) throw PanelAsks()
            room.clear(at)
        }

        override suspend fun goBehind(process: Long, above: List<ScreenBox>) = withContext(drawing) {
            val place = main.place ?: return@withContext
            if (above.none { it.isAt(place) }) return@withContext
            if (main.asks) throw PanelAsks()
            hadKeyboard = main.hasKeyboard || raised != null && hadKeyboard
            raised = process
        }

        override suspend fun back() {
            mainBack()
            room.back()
        }

        /** Not when the person went to another app meanwhile. */
        suspend fun mainBack() {
            val process = raised ?: return
            raised = null
            // A click or a key is on its way for a moment after it was sent.
            delay(ARRIVE_MILLIS)
            if (front() == process) withContext(drawing) { if (main.place != null) main.comeBack(hadKeyboard) }
        }
    }

    private object NoPanels : OwnPanels {
        private object Nothing : OwnPanels.Room {
            override suspend fun clear(at: ScreenPlace?) = Unit
            override suspend fun goBehind(process: Long, above: List<ScreenBox>) = Unit
            override suspend fun back() = Unit
        }

        override suspend fun <T> aside(work: suspend (OwnPanels.Room) -> T): T = work(Nothing)
    }

    private companion object {
        const val ARRIVE_MILLIS = 100L

        /** Java and the window server may round differently. */
        fun ScreenBox.isAt(other: ScreenBox) = abs(x - other.x) <= 2 && abs(y - other.y) <= 2 && abs(width - other.width) <= 2 && abs(height - other.height) <= 2

        suspend fun frontProcess(): Long? = onMain {
            val app = send(send(cls("NSWorkspace"), "sharedWorkspace"), "frontmostApplication")
            app?.let { number(send(it, "processIdentifier")) and 0xFFFFFFFFL }
        }
    }
}

/** In front of other apps' windows without the keyboard, and without its app coming to the front. */
fun putInFront(window: ComposeWindow) {
    val native = window.native
    MacSharePicker.runOnMain { send(native, "orderFrontRegardless") }
}
