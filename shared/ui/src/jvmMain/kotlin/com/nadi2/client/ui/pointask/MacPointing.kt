package com.nadi2.client.ui.pointask

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointMessage
import com.nadi2.client.data.point.PointQuestion
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.Pointing
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.BotFace
import java.awt.MouseInfo
import java.awt.event.KeyEvent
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
internal class PointView(val pointing: Pointing, val manyBots: Boolean, val box: PointBox, val close: () -> Unit) {
    /** Where the pointer is; null when the system does not say. */
    var pointer: ScreenPlace? by mutableStateOf(null)

    /** Whether the key did something here. While an input method writes, its keys are its own. */
    fun press(event: KeyEvent): Boolean {
        if (box.writing.text.composition != null) return false
        press(PointKey.of(event, box.writing.open) ?: return false)
        return true
    }

    fun press(key: PointKey) = when (key) {
        PointKey.Close -> close()
        is PointKey.ChangeBot -> pointing.changeBot(key.step)
        PointKey.Finish -> pointing.finish()
        PointKey.Send -> box.onSend()
        PointKey.Nothing -> Unit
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
 * From the shortcut to a question on its way: opens the clear layers, follows the pointer, takes the question and
 * closes them once it is sent. [missing] is told what keeps it from starting, and [openApp] shows the app, to sign in
 * or, with a bot, at its chat.
 */
class MacPointing internal constructor(
    private val scope: CoroutineScope,
    private val reader: PointReader,
    private val bots: StateFlow<List<PointBot>?>,
    private val screens: PointScreens,
    private val pointer: () -> ScreenPlace?,
    private val locked: () -> Boolean,
    /** Makes the message to a bot, which is null for one that is gone. Null itself where the server takes no question of this kind. */
    private val messages: () -> ((PointBot) -> PointMessage?)?,
    private val faceOf: suspend (botId: String) -> BotFace?,
    private val openApp: (PointBot?) -> Unit,
    private val missing: (PointAskNeed?) -> Unit,
) {
    private enum class End {
        /** The person is done, so they go on in the app they were in. */
        DONE,

        /** The screen went away under it. */
        LOST,
        NO_PERMISSION,

        /** The app has something to ask before it sends. */
        APP,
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
        val bots = bots.value ?: return openApp(null)
        if (messages() == null) return missing(PointAskNeed.SERVER)
        if (bots.isEmpty()) return missing(PointAskNeed.BOT)
        // Before the layer opens, as the app in front is the one to go back to. One that takes too long is only not remembered.
        when (withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.begin() }) {
            PointRefusal.NO_PERMISSION -> return missing(PointAskNeed.ACCESSIBILITY)
            PointRefusal.LOCKED -> return
            else -> missing(null)
        }
        if (end.isCompleted) return
        var asked: PointBot? = null
        when (pointUntil(end, bots) { asked = it }) {
            End.DONE -> withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.restore() }
            End.LOST -> Unit
            End.NO_PERMISSION -> missing(PointAskNeed.ACCESSIBILITY)
            End.APP -> openApp(asked)
        }
    }

    private suspend fun pointUntil(end: CompletableDeferred<End>, bots: List<PointBot>, onAsk: (PointBot) -> Unit): End = coroutineScope {
        var layers = emptyList<Long>()
        val writing = PointWriting()
        var question: PointQuestion? = null
        var message: PointMessage? = null
        fun send() {
            val asked = question ?: return
            val text = writing.text.text.toString().ifBlank { return }
            val sent = message ?: messages()?.invoke(asked.bot)?.also {
                message = it
                launch { follow(it, writing, end) }
            }
            if (sent != null) sent.send(text, asked.picks) else writing.sending = PointSending.Failed(Nadi2Error.Http(404, ""), mayHaveIt = false)
        }
        val pointing = Pointing(
            this, bots,
            look = { place -> reader.at(place, layers).also { if (it == PointAnswer.Refused(PointRefusal.NO_PERMISSION)) end.complete(End.NO_PERMISSION) } },
            ask = {
                question = it
                onAsk(it.bot)
                writing.open = true
            },
        )
        val view = PointView(pointing, manyBots = bots.size > 1, PointBox(writing, faceOf, onType = pointing::finish, onSend = ::send)) { end.complete(End.DONE) }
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
            // Closed by the person, a question that failed is given up. Closed by anything else it stays in the chat.
            message?.close(gaveUp = end.isCompleted && end.getCompleted() == End.DONE)
            coroutineContext.cancelChildren()
        }
    }

    private suspend fun follow(view: PointView) {
        var last: ScreenPlace? = null
        while (!view.box.writing.open) {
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

    /** Shows how far [message] is, and closes the layer once it is sent or the app has something to ask first. */
    private suspend fun follow(message: PointMessage, writing: PointWriting, end: CompletableDeferred<End>) = message.state.collect {
        writing.sending = it
        if (it == PointSending.Sent) end.complete(End.DONE)
        if (it == PointSending.Asking) end.complete(End.APP)
    }

    companion object {
        /** Pointing on this Mac while it is [on], for the bots [shell] knows, in the look and the language of [settings]. */
        fun create(on: Flow<Boolean>, reader: PointReader, shell: AppShell, settings: AppSettingsStore, locked: () -> Boolean, openApp: (PointBot?) -> Unit, missing: (PointAskNeed?) -> Unit) = MacPointing(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), reader, shell.pointBots, PointPanels(settings, CarbonKeys),
            pointer = { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, locked,
            messages = { shell.pointMessage }, faceOf = { shell.faceOf(it) }, openApp, missing,
        ).also { it.prepare(on) }

        private const val BEGIN_MILLIS = 500
        private const val WATCH_MILLIS = 500L

        /** A little more often than most screens draw. */
        private const val FOLLOW_MILLIS = 8L
    }
}
