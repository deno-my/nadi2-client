package com.nadi2.client.ui.pointask

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointQuestion
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.Pointing
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.AppShell
import java.awt.MouseInfo
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One time of pointing, as the layer shows it. */
internal class PointView(val pointing: Pointing, val manyBots: Boolean, val close: () -> Unit) {
    /** Where the pointer is; null when the system does not say. */
    var pointer: ScreenPlace? by mutableStateOf(null)

    fun press(key: PointKey) = when (key) {
        PointKey.Close -> close()
        is PointKey.ChangeBot -> pointing.changeBot(key.step)
        is PointKey.Finish -> pointing.finish(key.typed)
    }
}

/** The clear layers, one over each screen. All of it is called on the drawing thread. */
internal interface PointScreens {
    /** Makes them, or others when the screens changed. The first time takes long enough to notice, so it is done ahead. */
    fun prepare()

    /** Shows them, with the keyboard, and answers their window numbers. */
    suspend fun open(view: PointView): List<Long>

    /** The keyboard belongs to the layer the pointer is on. */
    fun pointerAt(place: ScreenPlace)

    /** Whether the screens are other ones than when the layers were made. */
    fun changed(): Boolean

    fun close()
}

/**
 * From the shortcut to a question: opens the clear layers, follows the pointer and closes them again. [missing] is
 * told what keeps it from starting, and [openApp] shows the app, to sign in.
 */
class MacPointing internal constructor(
    private val scope: CoroutineScope,
    private val reader: PointReader,
    private val bots: StateFlow<List<PointBot>?>,
    private val screens: PointScreens,
    private val pointer: () -> ScreenPlace?,
    private val locked: () -> Boolean,
    private val openApp: () -> Unit,
    private val missing: (PointAskNeed?) -> Unit,
) {
    private enum class End {
        /** The person is done, so they go on in the app they were in. */
        DONE,

        /** The screen went away under it. */
        LOST,
        NO_PERMISSION,
    }

    /** Makes the layers ahead once somebody is signed in and [wanted]. */
    internal fun prepare(wanted: Flow<Boolean>) {
        scope.launch {
            combine(wanted, bots) { on, bots -> on && bots != null }.first { it }
            screens.prepare()
        }
    }

    private var running: Job? = null
    private var end = CompletableDeferred<End>()

    /** Opens the layer, or closes it when it is open, as the shortcut does. From any thread. */
    fun toggle() {
        scope.launch {
            if (running?.isActive == true) {
                end.complete(End.DONE)
            } else {
                end = CompletableDeferred()
                running = scope.launch { point(end) }
            }
        }
    }

    /** Closes it, such as when the Mac goes to sleep. From any thread. */
    fun close() {
        scope.launch { end.complete(End.LOST) }
    }

    private suspend fun point(end: CompletableDeferred<End>) {
        val bots = bots.value ?: return openApp()
        if (bots.isEmpty()) return missing(PointAskNeed.BOT)
        // Before the layer opens, as the app in front is the one to go back to. One that takes too long is only not remembered.
        when (withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.begin() }) {
            PointRefusal.NO_PERMISSION -> return missing(PointAskNeed.ACCESSIBILITY)
            PointRefusal.LOCKED -> return
            else -> missing(null)
        }
        if (end.isCompleted) return
        when (pointUntil(end, bots)) {
            End.DONE -> withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.restore() }
            End.LOST -> Unit
            End.NO_PERMISSION -> missing(PointAskNeed.ACCESSIBILITY)
        }
    }

    private suspend fun pointUntil(end: CompletableDeferred<End>, bots: List<PointBot>): End = coroutineScope {
        var layers = emptyList<Long>()
        val pointing = Pointing(
            this, bots,
            look = { place -> reader.at(place, layers).also { if (it == PointAnswer.Refused(PointRefusal.NO_PERMISSION)) end.complete(End.NO_PERMISSION) } },
            ask = { question -> ask(question, end) },
        )
        val view = PointView(pointing, manyBots = bots.size > 1) { end.complete(End.DONE) }
        try {
            view.pointer = pointer()
            layers = screens.open(view)
            launch { follow(view) }
            launch {
                while (!withContext(Dispatchers.Default) { locked() } && !screens.changed()) delay(WATCH_MILLIS)
                end.complete(End.LOST)
            }
            launch {
                this@MacPointing.bots.first { it == null }
                end.complete(End.LOST)
            }
            end.await()
        } finally {
            pointing.end()
            screens.close()
            coroutineContext.cancelChildren()
        }
    }

    private suspend fun follow(view: PointView) {
        var last: ScreenPlace? = null
        while (true) {
            val place = pointer()
            if (place != null && place != last) {
                view.pointer = place
                screens.pointerAt(place)
                view.pointing.move(place)
                last = place
            }
            delay(FOLLOW_MILLIS)
        }
    }

    /** The one place a pick ends. The question box opens here, in the layer's own window; it is not built yet, so pointing ends. */
    private fun ask(@Suppress("unused") question: PointQuestion, end: CompletableDeferred<End>) {
        end.complete(End.DONE)
    }

    companion object {
        /** Pointing on this Mac while it is [on], for the bots [shell] knows, in the look and the language of [settings]. */
        fun create(on: Flow<Boolean>, reader: PointReader, shell: AppShell, settings: AppSettingsStore, locked: () -> Boolean, openApp: () -> Unit, missing: (PointAskNeed?) -> Unit) = MacPointing(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), reader, shell.pointBots, PointPanels(settings),
            pointer = { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, locked, openApp, missing,
        ).also { it.prepare(on) }

        private const val BEGIN_MILLIS = 500
        private const val WATCH_MILLIS = 500L

        /** A little more often than most screens draw. */
        private const val FOLLOW_MILLIS = 8L
    }
}
