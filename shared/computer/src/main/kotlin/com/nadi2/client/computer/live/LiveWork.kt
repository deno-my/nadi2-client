package com.nadi2.client.computer.live

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.host.BotHold
import com.nadi2.client.computer.host.ScreenAction
import com.nadi2.client.computer.live.LiveOrder.Companion.short
import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveOnce
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveScreen
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.PanelInUse
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How long the session waits for things, in milliseconds. */
internal class LiveTimes(
    /** For an answer to a question. */
    val question: Long = 30_000,
    /** A yes is for an action that comes within this. */
    val yes: Long = 5_000,
    /** After an action it still says that the bot works, as the next one mostly follows. */
    val busy: Long = 1_500,
    /** A hand on its way to the bar or a question gets there in this time, and leaves it in this. */
    val way: Long = 1_500,
    /** Without a word, a click or a key of the person for this long, the session ends. */
    val silence: Long = 600_000,
    /** The bar says so this long before. */
    val warning: Long = 60_000,
)

/**
 * What the bot does in one live session: one action at a time, from the view it was chosen in. Before each, the window
 * is read again and [BuyingCheck] decides whether the person is asked. The person's own hand stops everything until
 * [resume]. Nothing the server sends changes any of that.
 */
internal class LiveWork(
    private val live: LiveWindow,
    private val yes: LiveYes,
    private val scope: CoroutineScope,
    private val time: TimeSource,
    private val times: LiveTimes,
    private val hold: BotHold,
    private val screen: () -> LiveScreen?,
    /** Whether a press that this process made is the person's. */
    private val isPersons: (maker: Long) -> Boolean,
    private val panels: () -> OwnPanels,
    /** The person's click on Allow. */
    private var heard: TimeMark,
    private val show: (LiveNow) -> Unit,
) {
    private class View(val id: String, val window: Long, val controls: List<UiControl>)

    /** All that a yes is for. */
    private data class Meant(val view: String, val window: Long, val action: ScreenAction, val control: UiControl?, val ask: LiveAsk, val order: LiveOrder)

    private class Asked(val question: LiveQuestion, val meant: Meant, val held: AutoCloseable, val answer: CompletableDeferred<Boolean>)

    private class Allowed(val meant: Meant, val at: TimeMark)

    private val lock = Any()

    /** One reading, action or switch at a time. */
    private val using = Mutex()
    private var running: Job? = null
    private var ended = false
    private var closed = false
    private var paused: LiveDoing? = null
    private var pausedAt: TimeMark? = null
    private var onlyMoved = false
    private var overOurs: TimeMark? = null
    private var view: View? = null
    private var note: LiveNote? = null
    private var asked: Asked? = null
    private var allowed: Allowed? = null
    private var steps = 0
    private var isWorking = false
    private var endsSoon = false

    /** The answers to questions of this session, by the name the server has for them. */
    private val answers = mutableMapOf<String, CompletableDeferred<Boolean>>()

    val window: ChosenWindow get() = live.window

    /** The app's name, as both sides use it. */
    val app: String get() = window.app.take(MOST_APP).ifBlank { "App" }

    /** Names the last reading. */
    val snapshot: String? get() = synchronized(lock) { view?.id }

    init {
        tell()
    }

    /** Listens to the person's hand until it is cancelled. */
    suspend fun listen() = coroutineScope {
        launch { live.presses.collect { if (isPersons(it)) alive() } }
        live.person.collect(::person)
    }

    private fun tell(): Unit = synchronized(lock) {
        if (ended) return
        val doing = paused ?: if (asked != null) LiveDoing.NeedsYou else if (isWorking) LiveDoing.Working else LiveDoing.Listening
        show(LiveNow(yes, window.toTarget().takeUnless { closed }, doing, note, asked?.question, endsSoon))
    }

    suspend fun letThrough(layers: List<Long>) = live.lookThrough(layers)

    // The window

    suspend fun observe(): Pair<String, LiveRows> = step { _ ->
        val reading = live.read()
        val seen = View(UUID.randomUUID().toString(), window.id, reading.controls)
        synchronized(lock) {
            mayGoOn()
            view = seen
        }
        seen.id to reading.rows
    }

    suspend fun picture(quality: Int): ByteArray {
        synchronized(lock) { if (paused != null) throw stopped() }
        return live.picture(quality).jpeg.also { synchronized(lock) { if (paused != null) throw stopped() } }
    }

    /** Says that this session stays in its window, where it does. */
    fun cannotSwitch(name: String?) {
        if (!yes.switching) say(LiveNote.CannotSwitch(name?.short(MOST_NAME)))
    }

    /** Goes on in the front window of the app called [name], or in the one with that title. Whether it did. */
    suspend fun switchTo(name: String?): Boolean {
        if (!yes.switching) {
            cannotSwitch(name)
            return false
        }
        if (name == null) return false
        return step { _ ->
            val others = live.others()
            fun same(text: String) = BuyingWords.plain(text) == BuyingWords.plain(name)
            val other = others.firstOrNull { same(it.app) } ?: others.firstOrNull { same(it.title) } ?: return@step false
            synchronized(lock) { view = null }
            screen()?.hidePointer()
            live.goTo(other)
            synchronized(lock) {
                mayGoOn()
                closed = false
                allowed = null
            }
            say(LiveNote.Switched(app.short(MOST_NAME)))
            true
        }
    }

    /** The window as it is now. It may have another title or place. */
    fun seen(now: ChosenWindow) {
        val before = window
        live.keep(now)
        if (window != before) tell()
    }

    /** The window is gone, and the session goes on: the bot may go to another one. */
    fun windowClosed(which: ChosenWindow) {
        synchronized(lock) {
            if (closed || window.id != which.id) return
            closed = true
            forget()
        }
        screen()?.hidePointer()
        tell()
    }

    // The person

    /** The person spoke, clicked or pressed a key, so the time without them starts again. */
    fun alive() {
        synchronized(lock) {
            heard = time.markNow()
            if (!endsSoon) return
            endsSoon = false
        }
        tell()
    }

    /** Whether the person was silent for too long. The bar says a while before that this will end it. */
    fun isForgotten(): Boolean {
        synchronized(lock) {
            if (!heard.isWithin(times.silence)) return true
            val isSoon = !heard.isWithin(times.silence - times.warning)
            if (isSoon == endsSoon) return false
            endsSoon = isSoon
        }
        tell()
        return false
    }

    private fun person(what: PersonInput) {
        val isOver = screen()?.isOverOurs() == true
        synchronized(lock) {
            if (ended) return
            if (isOver) {
                overOurs = time.markNow()
                // The hand was on its way here, and nothing else.
                if (paused == LiveDoing.Paused && onlyMoved && pausedAt.isWithin(times.way)) resume()
                return
            }
            val isMove = what == PersonInput.Move
            when {
                paused != null -> if (!isMove) onlyMoved = false
                // On the way to the answer, or back from it.
                isMove && (asked != null || overOurs.isWithin(times.way)) -> Unit
                else -> {
                    onlyMoved = isMove
                    pause(LiveDoing.Paused, LiveNote.TookOver(byMouse = what != PersonInput.Key))
                }
            }
        }
    }

    private fun pause(how: LiveDoing, why: LiveNote) {
        synchronized(lock) {
            if (ended || paused != null) return
            paused = how
            pausedAt = time.markNow()
            note = why
            forget()
        }
        screen()?.hidePointer()
        tell()
    }

    /** Goes on after a pause, and only with a new look at the window: what was chosen before is thrown away. */
    fun resume() {
        synchronized(lock) {
            if (paused == null) return
            paused = null
            note = null
            isWorking = false
        }
        tell()
    }

    /** Stops what runs, and throws away the view, the question and the yes. */
    private fun forget() {
        running?.cancel()
        view = null
        allowed = null
        close(false)
    }

    fun end() {
        synchronized(lock) {
            ended = true
            forget()
            answers.values.forEach { it.complete(false) }
        }
        screen()?.hidePointer()
    }

    // The question

    fun allow(once: LiveOnce) {
        synchronized(lock) {
            val now = asked?.takeIf { it.question.number == once.question } ?: return
            allowed = Allowed(now.meant, time.markNow())
            close(true)
        }
        tell()
    }

    fun deny() {
        synchronized(lock) { close(false) }
        tell()
    }

    /** The person's answer to the question the server was told of, once there is one. */
    suspend fun answer(needsYes: String): Boolean = synchronized(lock) { answers[needsYes] }?.await() == true

    private fun close(answer: Boolean) {
        val old = asked ?: return
        asked = null
        old.held.close()
        old.answer.complete(answer)
    }

    /** Asks the person and holds nothing up: the server is told at once that nothing was done. */
    private fun ask(meant: Meant, step: LiveStep): JsonObject {
        val name = UUID.randomUUID().toString()
        val order = meant.order
        val question = LiveQuestion(numbers.incrementAndGet(), meant.ask, order.item, order.total, order.seller, step, app.short(MOST_NAME), meant.control?.bounds?.toBox())
        val held = hold.take()
        synchronized(lock) {
            if (ended || paused != null) {
                held.close()
                throw stopped()
            }
            val answer = CompletableDeferred<Boolean>().also { answers[name] = it }
            asked = Asked(question, meant, held, answer)
            note = null
        }
        tell()
        scope.launch {
            delay(times.question.milliseconds)
            synchronized(lock) { if (asked?.question === question) close(false) }
            tell()
        }
        return refused(NEEDS_YES, name)
    }

    // The actions

    /**
     * Does [action], which was chosen in the view [snapshot], or says why not. With [ask] the person is asked about
     * that first, also when [BuyingCheck] finds nothing.
     */
    suspend fun act(snapshot: String?, action: ScreenAction, ask: String? = null): JsonObject {
        synchronized(lock) { if (asked != null) return refused("A question is open. The person has to answer it first.") }
        val wanted = when (ask) {
            null -> null
            "buying" -> LiveAsk.MayBuy
            "card" -> LiveAsk.CardDetails
            else -> return refused(CANNOT_ASK)
        }
        // There is no question about it that would be true.
        if (wanted != null && action is ScreenAction.Scroll) return refused(CANNOT_ASK)
        var isSent = false
        return try {
            step { from -> perform(from?.takeIf { it.id == snapshot && it.window == window.id } ?: throw changed(), action, wanted) { isSent = true } }
        } catch (stopped: LiveRefused) {
            if (stopped.why == LiveRefusal.Password) pause(LiveDoing.NeedsYou, LiveNote.Password)
            if (!isSent && stopped.why !in SAID_BY_ITSELF) return refused("The window changed before this step, so nothing was done.")
            throw stopped
        }
    }

    /** [sends] is called right before anything is done to the window. */
    private suspend fun perform(from: View, action: ScreenAction, wanted: LiveAsk?, sends: () -> Unit): JsonObject {
        val chosen = action.element?.let { from.controls.getOrNull(it) ?: throw changed() } ?: (action as? ScreenAction.Fill)?.let { fieldOf(from.controls, it.label) }
        if (action is ScreenAction.Fill && chosen == null) return refused("The field is no longer empty or available.")
        // Before the last look at the window, so that nothing stands between that and the action.
        val place = (chosen?.bounds ?: window.bounds.takeIf { action is ScreenAction.Scroll })?.center
        if (place != null) screen()?.pointTo(place.toPlace(), chosen?.takeIf(LivePage::isField)?.bounds?.toBox())

        val reading = live.read()
        val page = LivePage(reading.controls, reading.dialogs)
        val control = chosen?.let { old -> reading.controls.firstOrNull { it.id == old.id && it.role == old.role && it.name == old.name && it.bounds == old.bounds } ?: throw changed() }
        words(action, control, page)?.let { return refused(it) }

        val check = BuyingCheck(page)
        val asks = check.of(action, control, page)
        if (asks.isPress && check.refusesPresses) return refused("A payment dialog is open, or the window can't be read. The person has to do this step.")
        // One yes is never for both.
        if (wanted != null && asks.why != null && (wanted == LiveAsk.CardDetails) != (asks.why == LiveAsk.CardDetails)) return refused("This may buy something and enters card details. Do one at a time.")
        val why = asks.why ?: wanted
        if (why != null) {
            val meant = Meant(from.id, from.window, action, control ?: page.focused, why, LiveOrder.on(page, control ?: page.focused))
            val isAllowed = synchronized(lock) { allowed?.takeIf { it.meant == meant && it.at.isWithin(times.yes) }.also { allowed = null } } != null
            if (!isAllowed) return ask(meant, stepOf(action, control))
        }
        synchronized(lock) {
            mayGoOn()
            // Whatever comes of it, the next action needs a new look.
            view = null
        }
        sends()
        val done = send(action, control, page)
        val at = done.at?.toPlace()
        if (at != null) screen()?.run { if (action is ScreenAction.Click) clicked(at) else used(at, done.bounds?.toBox()?.takeIf { action !is ScreenAction.Scroll && action !is ScreenAction.Key }) }
        say(noteOf(action, control, why))
        return buildJsonObject { put("completed", 1) }
    }

    /** What cannot be done here, in words for the bot. */
    private fun words(action: ScreenAction, control: UiControl?, page: LivePage): String? = when (action) {
        is ScreenAction.Click if control == null || action.button == "right" || action.double -> "Click one of the controls by its number, once."
        is ScreenAction.Menu, is ScreenAction.Wait -> "That can't be done in Live Assist."
        is ScreenAction.Scroll if action.direction != "up" && action.direction != "down" -> "Only scrolling up and down works on this computer."
        is ScreenAction.Type if control != null && !control.focused && !(control.editable && control.text.isEmpty()) -> "Click the field first."
        is ScreenAction.Key if control != null && !control.focused -> "Click it first."
        // Where the second key goes cannot be told before the first.
        is ScreenAction.Type if action.text.any { it.isISOControl() && it != '\n' && it != '\r' } && page.focused?.role != "AXTextArea" -> "Type only text, one field at a time."
        else -> null
    }

    private suspend fun send(action: ScreenAction, control: UiControl?, page: LivePage): ActedAt = when (action) {
        is ScreenAction.Click -> live.press(checkNotNull(control))
        is ScreenAction.SetValue if control?.role == "AXPopUpButton" -> live.pick(control, action.value)
        is ScreenAction.SetValue -> live.fill(checkNotNull(control), action.value)
        is ScreenAction.Fill -> live.fill(checkNotNull(control), action.value)
        is ScreenAction.Type if control != null && !control.focused -> live.fill(control, action.text)
        is ScreenAction.Type -> beside(null) { live.type(action.text) }
        // The key that says Delete on a Mac takes away what is before the cursor.
        is ScreenAction.Key -> beside(null) { live.keys(action.modifiers + if (action.key.equals("delete", ignoreCase = true)) "backspace" else action.key) }
        is ScreenAction.Scroll -> {
            val clicks = action.amount ?: 3
            val place = checkNotNull((control?.bounds ?: window.bounds).center) { "nothing to scroll" }
            beside(place) { live.scroll(place, if (action.direction == "up") clicks else -clicks) }
        }
        is ScreenAction.Menu, is ScreenAction.Wait -> error("refused before")
    }

    /** Does [act] once our answer panel is out of the way. The bar of the session never is one of those. */
    private suspend fun beside(at: ScreenPoint?, act: suspend () -> ActedAt): ActedAt = try {
        panels().aside { room ->
            room.clear(at?.toPlace())
            act()
        }
    } catch (_: PanelInUse) {
        throw LiveRefused(LiveRefusal.NotInFront, "The person uses a panel of this app")
    } catch (_: PanelAsks) {
        throw LiveRefused(LiveRefusal.NotInFront, "A panel of this app asks the person something")
    }

    private fun noteOf(action: ScreenAction, control: UiControl?, ask: LiveAsk?): LiveNote {
        val name = control?.let(::nameOf)
        val app = app.short(MOST_NAME)
        fun filled(value: String): LiveNote {
            val before = control?.text.orEmpty().trim()
            val isShown = ask == null && name != null && before.isNotEmpty() && maxOf(before.length, value.length) <= MOST_VALUE
            return if (isShown) LiveNote.Changed(name, before.short(MOST_VALUE), value.short(MOST_VALUE)) else LiveNote.Filled(name, app)
        }
        return when (action) {
            is ScreenAction.Click -> LiveNote.Clicked(name, app)
            is ScreenAction.SetValue -> filled(action.value)
            is ScreenAction.Key -> LiveNote.Pressed(keyName(action), app)
            is ScreenAction.Scroll -> LiveNote.Scrolled(app)
            else -> LiveNote.Filled(name, app)
        }
    }

    private fun stepOf(action: ScreenAction, control: UiControl?): LiveStep = when (action) {
        is ScreenAction.Click -> LiveStep.Click(control?.let(::nameOf))
        is ScreenAction.Key -> LiveStep.Press(keyName(action))
        else -> LiveStep.Fill(control?.let(::nameOf))
    }

    private fun say(what: LiveNote) {
        synchronized(lock) { if (paused == null) note = what }
        tell()
    }

    /** One step at a time, which the person's hand and Stop cancel. */
    private suspend fun <T> step(work: suspend (View?) -> T): T = using.withLock {
        supervisorScope {
            val job = synchronized(lock) {
                mayGoOn()
                isWorking = true
                steps++
                async { work(view) }.also { running = it }
            }
            tell()
            try {
                job.await()
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw stopped()
            } finally {
                synchronized(lock) { if (running === job) running = null }
                rest(steps)
            }
        }
    }

    private fun rest(after: Int) {
        scope.launch {
            delay(times.busy.milliseconds)
            val isOver = synchronized(lock) { (steps == after && isWorking && running == null).also { if (it) isWorking = false } }
            if (isOver) tell()
        }
    }

    private fun mayGoOn() {
        if (ended || paused != null) throw stopped()
        if (asked != null) throw LiveRefused(LiveRefusal.NotAllowed, "A question is open")
    }

    private fun stopped() = LiveRefused(if (synchronized(lock) { ended }) LiveRefusal.Stopped else LiveRefusal.Person, "The person stopped it")

    private fun TimeMark?.isWithin(millis: Long) = this != null && elapsedNow() < millis.milliseconds

    private companion object {
        const val NEEDS_YES = "This may buy something or enter card details, so nothing was done yet. The person has to allow it on the screen."
        const val CANNOT_ASK = "This can't be asked here, so nothing was done."

        /** The server is told these in words of their own. */
        val SAID_BY_ITSELF = setOf(LiveRefusal.Private, LiveRefusal.Person, LiveRefusal.Password, LiveRefusal.Command, LiveRefusal.NotAllowed)
        const val MOST_APP = 200
        const val MOST_NAME = 80
        const val MOST_VALUE = 24
        val numbers = AtomicLong()

        fun changed() = LiveRefused(LiveRefusal.Changed, "It is not as it was in that view")

        fun refused(why: String, needsYes: String? = null) = buildJsonObject {
            put("completed", 0)
            put("error", why)
            needsYes?.let { put("needsYes", it) }
        }

        fun nameOf(control: UiControl) = LivePage.words(control).firstOrNull()?.short(MOST_NAME)

        fun fieldOf(controls: List<UiControl>, label: String): UiControl? =
            controls.filter { LivePage.isField(it) && it.text.isBlank() && BuyingWords.plain(it.name) == BuyingWords.plain(label) }.singleOrNull()

        fun keyName(action: ScreenAction.Key) = (action.modifiers + action.key).joinToString("+") { it.replaceFirstChar(Char::uppercase) }.short(MOST_NAME)

        val ScreenAction.element: Int? get() = when (this) {
            is ScreenAction.Click -> element
            is ScreenAction.SetValue -> element
            is ScreenAction.Type -> element
            is ScreenAction.Key -> element
            is ScreenAction.Scroll -> element
            is ScreenAction.Fill, is ScreenAction.Menu, is ScreenAction.Wait -> null
        }

        fun ScreenPoint.toPlace() = ScreenPlace(x, y)

        fun ControlBounds.toBox() = ScreenBox(x, y, width, height)
    }
}
