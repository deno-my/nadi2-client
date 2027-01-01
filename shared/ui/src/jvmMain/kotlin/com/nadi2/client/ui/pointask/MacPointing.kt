package com.nadi2.client.ui.pointask

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.PanelInUse
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.PointWords
import com.nadi2.client.data.point.Pointing
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.speech.VoiceTyping
import java.awt.MouseInfo
import java.awt.event.KeyEvent
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
internal class PointView(val pointing: Pointing, val manyBots: Boolean, val box: PointBox, /** Closes it and shows where pictures of the screen are allowed. */ val openSettings: () -> Unit = {}, val close: () -> Unit) {
    /** In the app's language, which the layer knows. */
    var words = PointWords()

    /** Where the pointer is; null when the system does not say. */
    var pointer: ScreenPlace? by mutableStateOf(null)

    /** Whether the key did something here. While an input method writes, its keys are its own. */
    fun press(event: KeyEvent): Boolean {
        box.writing.hear(event)
        // What is asked over the box has the keys.
        if (box.writing.text.composition != null || box.writing.asks) return false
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

    /** Gives the keyboard back and leaves the screen; null when they are not open. */
    suspend fun makeWay(): Way?

    fun close()
}

/**
 * From the shortcut to the answer: opens the clear layers, follows the pointer and takes the question, and once it is
 * sent shows the answer in a panel beside what was asked about. [missing] is told what keeps it from starting, and
 * [openApp] shows the app, to sign in or, with a bot, at its chat.
 */
class MacPointing internal constructor(
    private val scope: CoroutineScope,
    private val reader: PointReader,
    private val bots: StateFlow<List<PointBot>?>,
    private val screens: PointScreens,
    private val answers: AnswerScreen,
    private val pointer: () -> ScreenPlace?,
    private val locked: () -> Boolean,
    /** Holds the chat of a bot, which is null for one that is gone. Null itself where the server takes no question of this kind. */
    private val chats: () -> ((PointBot) -> PointChat?)?,
    private val faceOf: suspend (botId: String) -> BotFace?,
    private val openApp: (PointBot?) -> Unit,
    /** Shows where the system lets this app take pictures of the screen. */
    private val openSettings: () -> Unit,
    private val missing: (PointAskNeed?) -> Unit,
    /** Whether the main mouse button is down. */
    private val held: () -> Boolean = { true },
    /** Notes what closed or ended by itself. */
    private val log: (String) -> Unit = {},
    /** Voice typing in the chat of a bot, for as long as the scope lives; null where it has none. */
    private val voice: (PointBot, CoroutineScope) -> VoiceTyping? = { _, _ -> null },
) : OwnPanels {
    private enum class End {
        /** The person is done, so they go on in the app they were in. */
        DONE,

        /** The question is with the server, and its answer comes in the panel. */
        SENT,

        /** The screen went away under it. */
        LOST,
        NO_PERMISSION,

        /** They go on in the system's settings, which the layer would cover. */
        SETTINGS,

        /** The app has something to ask before it sends. */
        APP,
    }

    /** Who was asked, once it was, and [about] what. */
    private class Asked(val bot: PointBot, val about: ScreenBox?, val chat: PointChat)

    /** Makes the windows ahead once somebody is signed in and it is [on]. Turned off, it closes. */
    internal fun follow(on: Flow<Boolean>) {
        scope.launch {
            combine(on, bots) { on, bots -> on && bots != null }.first { it }
            screens.prepare()
            answers.prepare()
        }
        scope.launch { on.collect { if (!it) lose() } }
    }

    /** What the layer shows while it is open. */
    private var layer: PointView? = null

    /** The layer while it is away for something it would cover, such as the system's settings. The shortcut brings it back with its words. */
    private var outside: Way? = null
    private val drawing = scope.coroutineContext.minusKey(Job)
    private var running: Job? = null
    private var end = CompletableDeferred<End>()
    private var panel: AnswerPanel? = null
    private var panelLife: Job? = null

    /** Opens the layer, or closes it when it is open, as the shortcut does. With the panel open, what is asked there goes to its chat. From any thread. */
    fun toggle() {
        scope.launch {
            val away = outside
            if (away != null) {
                outside = null
                away.back(true)
            } else if (running?.isActive == true) {
                end.complete(End.DONE)
            } else {
                end = CompletableDeferred()
                running = scope.launch { point(end) }
            }
        }
    }

    /** Closes all of it, such as when the Mac goes to sleep. From any thread. */
    fun close() {
        scope.launch { lose() }
    }

    private fun lose() {
        end.complete(End.LOST)
        closePanel(gaveUp = false)
        scope.launch { letGo() }
    }

    override suspend fun <T> aside(work: suspend (OwnPanels.Room) -> T): T {
        val room = Making()
        try {
            return work(room)
        } finally {
            withContext(NonCancellable) { room.back() }
        }
    }

    /** What made way for one bot. Its parts are only used on the drawing thread. */
    private inner class Making : OwnPanels.Room {
        /** The layer that is away; null when it is the panel. */
        private var layerAway: PointView? = null
        private var way: Way? = null
        private var hadKeyboard = false

        override suspend fun clear(at: ScreenPlace?) = withContext(drawing) {
            // The layer is over all of it, so it left for good.
            if (layer != null && (layer === layerAway || outside != null)) return@withContext
            withTimeoutOrNull(BUSY_MILLIS) { while (inUse()) delay(PAUSE_MILLIS) } ?: throw PanelInUse()
            if (layer?.box?.writing?.asks == true) throw PanelAsks()
            // Also when the question came while it was away.
            if (layer == null && panel?.asks == true && (way != null || answers.isInTheWay(at))) throw PanelAsks()
            // One that only gave the keyboard back can be over the next place, and is one panel all the same.
            val made = (if (layer != null) screens.makeWay() else answers.makeWay(at)) ?: return@withContext
            way = made
            layerAway = layer
            hadKeyboard = hadKeyboard || made.hadKeyboard
            if (made.hadKeyboard) giveBack()
        }

        override suspend fun goBehind(process: Long, above: List<ScreenBox>) = Unit

        override suspend fun back() {
            withContext(drawing) {
                val made = way ?: return@withContext
                // A click or a key is on its way for a moment after it was sent.
                delay(ARRIVE_MILLIS)
                way = null
                layerAway = null
                made.back(hadKeyboard)
                hadKeyboard = false
            }
        }
    }

    /** Whether the person points or types here right now, or a picture is taken for them. */
    private suspend fun inUse(): Boolean = layer?.let { !it.box.writing.open || it.box.writing.typing || it.pointing.state.value.taking != null } ?: (panel?.writing?.typing == true && answers.hasKeyboard())

    /** macOS can still count this app as the one in front once its panel let go. Goes back only to where the person was. */
    private suspend fun giveBack() {
        goBack()
        delay(SETTLE_MILLIS)
        // Going back forgets the app, and the end of the panel needs it again.
        if (layer != null || panel != null) withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.begin() }
    }

    /** Keeps nothing for a panel that closed. While the person points, the end of that does it. */
    private suspend fun letGo() {
        if (panel == null && running?.isActive != true) reader.end()
    }

    private suspend fun point(end: CompletableDeferred<End>) {
        val bots = bots.value ?: return openApp(null)
        val chats = chats() ?: return missing(PointAskNeed.SERVER)
        if (bots.isEmpty()) return missing(PointAskNeed.BOT)
        try {
            pointAndAsk(end, bots, chats)
        } finally {
            // Closing the panel still goes back to the app that was in front.
            if (panel == null) reader.end()
        }
    }

    private suspend fun pointAndAsk(end: CompletableDeferred<End>, bots: List<PointBot>, chats: (PointBot) -> PointChat?) {
        // Before the layer opens, as the app in front is the one to go back to. One that takes too long is only not remembered.
        when (withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.begin() }) {
            PointRefusal.NO_PERMISSION -> return missing(PointAskNeed.ACCESSIBILITY)
            PointRefusal.LOCKED -> return
            else -> missing(null)
        }
        if (end.isCompleted) return
        val open = panel
        if (open != null) {
            open.writing.hush()
            answers.hide()
        }
        var asked: Asked? = null
        val how = if (open == null) pointUntil(end, bots, chats) { asked = it } else open.talk.value.let { talk -> pointUntil(end, listOf(talk.bot), { talk.chat }) { asked = it } }
        // The panel is back before anything else, unless it was closed meanwhile.
        if (panel != null && how != End.APP) answers.show()
        when (how) {
            End.DONE -> if (panel == null) goBack()
            End.SENT -> if (open == null) asked?.let(::openPanel)
            End.LOST -> Unit
            End.NO_PERMISSION -> missing(PointAskNeed.ACCESSIBILITY)
            End.SETTINGS -> openSettings()
            End.APP -> openChat(asked?.bot)
        }
    }

    private suspend fun goBack() {
        withTimeoutOrNull(BEGIN_MILLIS.milliseconds) { reader.restore() }
    }

    /** Points and takes the question, for [bots] with their chats from [chatOf]. */
    private suspend fun pointUntil(end: CompletableDeferred<End>, bots: List<PointBot>, chatOf: (PointBot) -> PointChat?, onAsk: (Asked) -> Unit): End = coroutineScope {
        var layers = emptyList<Long>()
        var bot: PointBot? = null
        var view: PointView? = null
        var chat: PointChat? = null
        val sender = PointSender(this, onSent = { end.complete(End.SENT) }, onAsking = { end.complete(End.APP) })
        val writing = sender.writing
        fun send() {
            val asked = bot ?: return
            if (view?.pointing?.state?.value?.taking != null) {
                writing.waits = writing.text.text.isNotBlank()
                return
            }
            // They read it, and go on without the picture.
            view?.pointing?.leaveNote()
            if (chat == null) chat = chatOf(asked)?.also { onAsk(Asked(asked, writing.about, it)) }
            sender.send(chat, view?.pointing?.state?.value?.picks.orEmpty())
        }
        val pointing = Pointing(
            this, bots,
            look = { place -> reader.at(place, layers).also { if (it == PointAnswer.Refused(PointRefusal.NO_PERMISSION)) end.complete(End.NO_PERMISSION) } },
            take = { area -> reader.take(area, layers).also { if (it == PointTaken.Refused(PointRefusal.NO_PERMISSION)) end.complete(End.NO_PERMISSION) } },
            words = { view?.words ?: PointWords() },
            ask = {
                bot = it.bot
                writing.about = it.about
                writing.voice = voice(it.bot, this)?.with(showApp = { openApp(null) }, ::goOutside)
                writing.open = true
            },
        )
        val box = PointBox(writing, faceOf, onType = pointing::finish, onRemove = { if (sender.takeBack()) pointing.remove(it) }, onSend = { writing.sendSaid(::send) })
        val shown = PointView(pointing, manyBots = bots.size > 1, box, openSettings = { end.complete(End.SETTINGS) }) { end.complete(End.DONE) }
        view = shown
        try {
            shown.pointer = pointer()
            layer = shown
            layers = screens.open(shown)
            launch { follow(shown) }
            launch {
                pointing.state.collect {
                    if (it.taking != null || !writing.waits) return@collect
                    writing.waits = false
                    // Without the picture they decide again.
                    if (it.note == null) send()
                }
            }
            launch {
                while (!isLocked()) {
                    if (screens.changed() && end.complete(End.LOST)) log("Point and Ask closed: the screens changed")
                    delay(WATCH_MILLIS)
                }
                log("Point and Ask closed: the screen is locked")
                lose()
            }
            launch {
                this@MacPointing.bots.first { it == null }
                log("Point and Ask closed: nobody is signed in")
                lose()
            }
            end.await()
        } finally {
            val how = if (end.isCompleted) end.getCompleted() else End.LOST
            pointing.end()
            writing.hush()
            layer = null
            outside = null
            screens.close()
            // Closed by the person, a question that failed is given up. Closed by anything else it stays in the chat.
            if (how == End.DONE) sender.giveUp()
            // The panel keeps the chat, whether it is open already or opens now.
            if (how != End.SENT && chat !== panel?.talk?.value?.chat) chat?.close()
            coroutineContext.cancelChildren()
        }
    }

    /** Has the layer leave, as it takes every click, and then does [show]. */
    private fun goOutside(show: () -> Unit) {
        scope.launch {
            if (layer != null && outside == null) outside = screens.makeWay()
            runCatching(show)
        }
    }

    private suspend fun follow(view: PointView) {
        var last: ScreenPlace? = null
        var up = 0L
        while (!view.box.writing.open) {
            // Its release can go to another window. A real one comes first, as it is only on its way for a moment.
            up = if (view.pointing.marks && !held()) up + FOLLOW_MILLIS else 0
            if (up >= UNSEEN_MILLIS) {
                log("Point and Ask: the button was let go unseen")
                view.pointing.letGo()
                up = 0
            }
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

    private fun openPanel(asked: Asked) {
        val life = Job(scope.coroutineContext[Job])
        val scope = CoroutineScope(scope.coroutineContext + life)
        val panel = AnswerPanel(scope, asked.bot, asked.chat, bots, chatOf = { chats()?.invoke(it) }, faceOf, onOpenChat = ::openChat, onClose = {
            closePanel(gaveUp = true)
            this.scope.launch {
                goBack()
                letGo()
            }
        }, voiceOf = { voice(it, scope)?.with(showApp = { openApp(null) }, outside = { show -> show() }) })
        this.panel = panel
        panelLife = life
        val about = asked.about ?: pointer().let { ScreenBox(it?.x?.toInt() ?: 0, it?.y?.toInt() ?: 0, 1, 1) }
        answers.open(panel, about)
        scope.launch { watch(panel) }
    }

    /** Closes [panel] with the screen, the sign-in, or once others can read the chat of its bot. */
    private suspend fun watch(panel: AnswerPanel) = coroutineScope {
        launch {
            while (!isLocked()) {
                // While the person points it is not on the screen.
                if (running?.isActive != true) answers.stayInSight()
                delay(WATCH_MILLIS)
            }
            lose()
        }
        combine(bots, panel.talk) { bots, talk -> bots?.none { it.id == talk.bot.id } != false }.first { it }
        lose()
    }

    /** The bot goes on. */
    private fun closePanel(gaveUp: Boolean) {
        val open = panel ?: return
        panel = null
        answers.close()
        open.close(gaveUp)
        panelLife?.cancel()
    }

    /** At the chat of [bot], which takes the place of the panel. A question that is not sent waits there. */
    private fun openChat(bot: PointBot?) {
        openApp(bot)
        closePanel(gaveUp = false)
        scope.launch { letGo() }
    }

    private suspend fun isLocked() = withContext(Dispatchers.Default) { locked() }

    companion object {
        /** Pointing on this Mac while it is [on], for the bots [shell] knows, in the look and the language of [settings]. */
        fun create(on: Flow<Boolean>, reader: PointReader, shell: AppShell, settings: AppSettingsStore, preferences: LocalPreferences, locked: () -> Boolean, openApp: (PointBot?) -> Unit, openSettings: () -> Unit, missing: (PointAskNeed?) -> Unit) = MacPointing(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), reader, shell.pointBots, PointPanels(settings, CarbonKeys), AnswerWindow(settings, shell, preferences, CarbonKeys),
            pointer = { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, locked,
            chats = { shell.pointChat }, faceOf = { shell.faceOf(it) }, openApp, openSettings, missing, MouseButton::isDown, ::macLog, voice = { bot, life -> shell.pointVoice?.invoke(bot, life) },
        ).also { it.follow(on) }

        private const val BEGIN_MILLIS = 500
        private const val WATCH_MILLIS = 500L

        /** How long a bot waits for the person to pause, and how often it looks. */
        private const val BUSY_MILLIS = 3_000L
        private const val PAUSE_MILLIS = 100L

        /** For macOS to move the keyboard to the other app. */
        private const val SETTLE_MILLIS = 150L
        private const val ARRIVE_MILLIS = 100L

        /** How long the button is up before an area that is still being marked ends. */
        private const val UNSEEN_MILLIS = 300L

        /** A little more often than most screens draw. */
        private const val FOLLOW_MILLIS = 8L
    }
}
