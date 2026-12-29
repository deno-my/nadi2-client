package com.nadi2.client.ui.pointask

import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveOnce
import com.nadi2.client.data.live.LiveScreen
import com.nadi2.client.data.live.LiveSession
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.computers.SETTLE_MILLIS
import com.nadi2.client.ui.theme.MacReduceMotion
import java.awt.MouseInfo
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The windows of a running session. All but [isOver] is called on the drawing thread. */
internal interface LiveBarScreens {
    /** Shows the bar and the pointer's layers, without the keyboard, and answers the numbers of those that let clicks through. */
    suspend fun open(view: LiveBarView): List<Long>

    /** Whether the screens, or the one the bot's window is on, are other ones than when it opened. */
    fun changed(): Boolean

    fun close()

    /** Whether [place] is on the bar or the question, or was a moment ago. From any thread. */
    fun isOver(place: ScreenPlace): Boolean
}

/**
 * Shows the bar while a session runs, asks the person before anything is bought, and draws the bot's pointer. It says
 * nothing that does not come from [session], and has no way to change what was allowed. While it asks or is paused,
 * presses that a program makes are not heard ([guard]), and only the person's own can say yes or go on.
 */
class MacLiveBar internal constructor(
    private val scope: CoroutineScope,
    private val session: LiveSession,
    private val bots: StateFlow<List<PointBot>?>,
    private val screens: LiveBarScreens,
    private val guard: PressGuard,
    private val pointer: () -> ScreenPlace?,
    private val reducesMotion: () -> Boolean,
    private val faceOf: suspend (botId: String) -> BotFace?,
) : LiveScreen {
    private var view: LiveBarView? = null
    private var guarded = false
    private var noting: Job? = null
    private var settling: Job? = null
    private var watching: Job? = null
    private var ringing: Job? = null

    init {
        session.screen = this
        scope.launch { session.now.collect(::show) }
    }

    private suspend fun show(now: LiveNow?) {
        val before = view
        if (now == null || before != null && before.now.yes != now.yes) close()
        if (now == null) return
        val view = view ?: open(now)
        val asked = now.question
        if (asked?.number != before?.now?.question?.number) settle(view, asked?.number)
        // The same thing may happen twice in a row.
        if (now.note != before?.now?.note || now.note != null && now.note !== before?.now?.note) tell(view, now.note)
        view.now = now
        widen(view)
        guard(asked != null || view.canResume)
        if (view !== before) session.letThrough(screens.open(view))
    }

    private fun open(now: LiveNow): LiveBarView {
        val bot = bots.value?.firstOrNull { it.id == now.yes.botId } ?: PointBot(now.yes.botId, "", now.yes.spaceId)
        val view = LiveBarView(bot, faceOf, now, guard::isPerson, session::stop, session::resume, onAllow = { session.allow(LiveOnce(it.number)) }, session::deny)
        this.view = view
        watching = scope.launch {
            while (true) {
                delay(WATCH_MILLIS)
                widen(view)
                if (screens.changed()) session.letThrough(screens.open(view))
            }
        }
        return view
    }

    private fun close() {
        listOf(noting, settling, watching, ringing).forEach { it?.cancel() }
        view = null
        guard(false)
        screens.close()
    }

    /** A press that is meant for what was there before the question must not answer it. */
    private fun settle(view: LiveBarView, question: Long?) {
        settling?.cancel()
        view.settled = false
        if (question != null) settling = scope.launch {
            delay(SETTLE_MILLIS)
            view.settled = true
        }
    }

    private fun tell(view: LiveBarView, note: LiveNote?) {
        noting?.cancel()
        view.note = note
        // How to go on stays for as long as it waits for that.
        if (note != null && note !is LiveNote.TookOver && note != LiveNote.Password) noting = scope.launch {
            delay(if (note is LiveNote.CannotSwitch) READ_MILLIS else NOTE_MILLIS)
            view.note = null
        }
    }

    private fun widen(view: LiveBarView) {
        view.wide = view.canResume || view.wide && isOverOurs()
    }

    private fun guard(on: Boolean) {
        if (on == guarded) return
        guarded = on
        guard.guard(on)
    }

    // The pointer

    override suspend fun pointTo(at: ScreenPlace, field: ScreenBox?) = withContext(scope.coroutineContext.minusKey(Job)) {
        val hand = view?.hand ?: return@withContext
        hand.field = null
        val from = hand.place ?: pointer()
        if (from != null && !reducesMotion()) {
            val millis = (hypot(at.x - from.x, at.y - from.y) / 2).toLong().coerceIn(SHORT_GLIDE, LONG_GLIDE)
            for (step in FRAME..millis step FRAME) {
                val part = step.toDouble() / millis
                // Slows down as it arrives.
                val way = 1 - (1 - part) * (1 - part) * (1 - part)
                hand.place = ScreenPlace(from.x + (at.x - from.x) * way, from.y + (at.y - from.y) * way)
                delay(FRAME)
            }
        }
        hand.place = at
        hand.field = field
    }

    override fun clicked(at: ScreenPlace) = used(at, null) { hand ->
        ringing?.cancel()
        ringing = scope.launch {
            hand.ring = at
            val still = reducesMotion()
            for (step in 0..RING_MILLIS step FRAME) {
                hand.ringGrowth = if (still) STILL_RING else step.toFloat() / RING_MILLIS
                delay(FRAME)
            }
            hand.ring = null
        }
    }

    override fun used(at: ScreenPlace, field: ScreenBox?) = used(at, field) {}

    private fun used(at: ScreenPlace, field: ScreenBox?, then: (LiveHand) -> Unit) {
        scope.launch {
            val hand = view?.hand ?: return@launch
            hand.place = at
            hand.field = field
            then(hand)
        }
    }

    override fun hidePointer() {
        scope.launch {
            val hand = view?.hand ?: return@launch
            ringing?.cancel()
            hand.place = null
            hand.field = null
            hand.ring = null
        }
    }

    override fun isOverOurs(): Boolean = pointer()?.let(screens::isOver) == true

    companion object {
        /** The bar on this Mac, in the look and the language of [settings]. */
        fun create(session: LiveSession, bots: StateFlow<List<PointBot>?>, settings: AppSettingsStore, faceOf: suspend (String) -> BotFace?) = MacLiveBar(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), session, bots, LiveBarPanels(settings), MacPressGuard,
            pointer = { MouseInfo.getPointerInfo()?.location?.let { ScreenPlace(it.x.toDouble(), it.y.toDouble()) } }, MacReduceMotion::isOn, faceOf,
        )

        private const val WATCH_MILLIS = 500L
        private const val NOTE_MILLIS = 5_000L
        private const val READ_MILLIS = 12_000L
        private const val FRAME = 8L
        private const val SHORT_GLIDE = 120L
        private const val LONG_GLIDE = 350L
        private const val RING_MILLIS = 450L
        private const val STILL_RING = 0.5f
    }
}
