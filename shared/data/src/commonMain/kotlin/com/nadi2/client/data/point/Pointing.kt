package com.nadi2.client.data.point

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A bot that can be asked about something on the screen. [color] is as in [ChatRow]. */
data class PointBot(val id: String, val name: String, val spaceId: String?, val color: String? = null)

/**
 * The bots of [list] that can be asked, the one of [lastChat] first and then those with the newest news. What is
 * on a person's screen goes only where nobody else reads it: to a bot each person has a chat of their own with,
 * or to one in a Space without others. The server checks the same.
 */
fun pointBots(list: ChatList, lastChat: String?): List<PointBot> = list.spaces
    .flatMap { space -> space.rows.filter { it.kind == ChatRow.Kind.BOT && (it.privateChat || space.shared == false) }.map { space to it } }
    .sortedWith(compareByDescending<Pair<ChatSpace, ChatRow>> { (_, row) -> row.id == lastChat }.thenByDescending { (_, row) -> row.updatedAt ?: Instant.DISTANT_PAST })
    .map { (space, row) -> PointBot(row.id, row.name, row.spaceId ?: space.spaceId, row.color) }

/** What the pointer is over. */
sealed interface PointHover {
    data class Thing(val pick: PointPick) : PointHover

    data class Refused(val why: PointRefusal) : PointHover

    /** One more was clicked than can be asked about. */
    data object TooMany : PointHover
}

/** Why there is no picture of [box]. It stays at the place [at], where the person asked for one. */
data class PointNote(val why: PointRefusal, val box: ScreenBox, val at: ScreenPlace)

data class PointingState(
    val bot: PointBot,
    val hover: PointHover? = null,
    val picks: List<PointPick> = emptyList(),
    /** What the person marks now, or what a picture is taken of. */
    val taking: PointPick? = null,
    val note: PointNote? = null,
)

/**
 * What a person picked, for [bot], with the place of the newest in [about]. Without any they only started to type. The
 * picture of the newest may still be on its way: [PointingState] has it, or why there is none, once that is known.
 */
data class PointQuestion(val bot: PointBot, val picks: List<PointPick>, val about: ScreenBox? = picks.lastOrNull()?.box)

/**
 * One time of pointing, from the shortcut to [ask], which is where the question begins. [look] is asked about one
 * place at a time, the newest, and gets [LOOK_MILLIS]: an app that is slow makes the outline late and nothing else.
 * All of it belongs to the thread of [scope]. A thing without text, and an area that is dragged over, become a
 * picture from [take], which gets [TAKE_MILLIS]. It is taken when the mouse button is let go, and the question does not
 * wait for it.
 */
class Pointing(
    private val scope: CoroutineScope,
    /** Never empty; the first is the one to ask, until the person changes it. */
    private val bots: List<PointBot>,
    private val look: suspend (ScreenPlace) -> PointAnswer,
    private val take: suspend (ScreenBox) -> PointTaken,
    private val words: () -> PointWords = ::PointWords,
    private val ask: (PointQuestion) -> Unit,
) {
    /** [more] is null where the pointer only went by, and otherwise whether a click there adds to the picks and goes on. */
    private class Next(val place: ScreenPlace, val more: Boolean?, /** The area that was dragged over, up to [place]. */ val area: PointPick? = null)

    private val mutableState = MutableStateFlow(PointingState(bots.first()))
    val state: StateFlow<PointingState> = mutableState.asStateFlow()

    private var next: Next? = null
    private var looking: Job? = null

    /** The place looked at now was clicked. */
    private var clicked = false

    /** Where the pointer went while nothing else was looked at. */
    private var after: ScreenPlace? = null
    private var over = false

    /** Something was clicked or marked and has no answer yet. */
    private val busy: Boolean get() = clicked || next?.more != null

    /** How far the area was marked, for a button that is let go unseen. */
    private var marked: ScreenPlace? = null

    /** An area is being marked, so the button is down. */
    val marks: Boolean get() = !over && !busy && state.value.taking != null
    private var noteLeaves: Job? = null

    fun move(place: ScreenPlace) = seek(Next(place, null))

    fun click(place: ScreenPlace, more: Boolean) {
        clearNote()
        seek(Next(place, more))
    }

    /** The main button is held and marks the area between [from] and [to]. */
    fun drag(from: ScreenPlace, to: ScreenPlace) {
        // A picture that is being taken stays as it was asked for.
        if (over || busy) return
        clearNote()
        val now = state.value
        // What it began on says whose window it is, until the picture says it for certain.
        val began = now.taking?.takeIf { it.marked } ?: (now.hover as? PointHover.Thing)?.pick?.takeIf { from in it.box }
        val area = PointPick(PointSource(began?.source?.app.orEmpty(), PointRole.REGION, words().area), boxBetween(from, to), began?.processId, marked = true)
        marked = to
        mutableState.update { it.copy(taking = area, hover = null) }
    }

    /**
     * The button was let go at [place], and what was marked becomes a picture. Unless [more] is wanted the question
     * opens at once, as a picture can take seconds. A tiny area is a slip of the hand.
     */
    fun drop(place: ScreenPlace, more: Boolean) {
        val area = state.value.taking?.takeIf { marks } ?: return
        if (minOf(area.box.width, area.box.height) >= LEAST_AREA) {
            seek(Next(place, more, area))
            if (!more) finish()
            return
        }
        mutableState.update { it.copy(taking = null) }
        seek(Next(place, null))
    }

    /** The button was let go without a word of it, so the area ends where it was marked last. */
    fun letGo() {
        marked?.let { drop(it, more = false) }
    }

    /** The person read why there is no picture. */
    fun leaveNote() {
        clearNote()
        after?.let(::move)
    }

    private fun clearNote() {
        noteLeaves?.cancel()
        mutableState.update { it.copy(note = null) }
    }

    /** Takes [pick] out again, also once the question is being written. */
    fun remove(pick: PointPick) = mutableState.update { it.copy(picks = it.picks - pick) }

    fun changeBot(step: Int) {
        if (!over) mutableState.update { it.copy(bot = bots[(bots.indexOf(it.bot) + step).mod(bots.size)]) }
    }

    /**
     * Goes on to the question with what was picked so far, such as when the person starts to type. A picture that is
     * being taken still comes, and why there is none stays to be read.
     */
    fun finish() {
        if (over) return
        val coming = state.value.taking.takeIf { busy }
        over = true
        after = null
        if (coming == null) looking?.cancel()
        noteLeaves?.cancel()
        mutableState.update { it.copy(hover = null, taking = coming) }
        val now = state.value
        ask(PointQuestion(now.bot, now.picks, coming?.box ?: now.note?.box ?: now.picks.lastOrNull()?.box))
    }

    /** Nothing is asked any more, and an answer that is on its way changes nothing. */
    fun end() {
        over = true
        looking?.cancel()
        noteLeaves?.cancel()
        mutableState.update { it.copy(hover = null, taking = null, note = null) }
    }

    private fun seek(at: Next) {
        if (over) return
        // A click waits for its answer, and what the pointer does meanwhile does not change it.
        // Nothing else is looked at either while they mark an area or read a note about one.
        if (busy || at.more == null && state.value.run { taking != null || note != null }) {
            after = at.place
            return
        }
        after = null
        next = at
        if (looking?.isActive != true) looking = scope.launch { lookOn() }
    }

    private suspend fun lookOn() {
        while (true) {
            val at = next ?: return
            next = null
            clicked = at.more != null
            if (at.area != null) {
                takePicture(at.area, at.place, at.more == true)
                continue
            }
            val answer = withTimeoutOrNull(LOOK_MILLIS.milliseconds) { look(at.place) } ?: PointAnswer.Refused(PointRefusal.UNREADABLE)
            val hover = when (answer) {
                is PointAnswer.Seen -> PointHover.Thing(pickAt(answer.at, at.place))
                is PointAnswer.Refused -> PointHover.Refused(answer.why)
                PointAnswer.Nothing -> null
            }
            // The pointer went on meanwhile, so this is of use only where it is still over the same thing.
            val now = next?.place ?: at.place
            val shown = now == at.place || hover is PointHover.Thing && now in hover.pick.box
            if (shown && state.value.run { taking == null && note == null }) mutableState.update { it.copy(hover = hover) }
            if (at.more != null && hover is PointHover.Thing) {
                if (hover.pick.source.text == null) {
                    takePicture(hover.pick, at.place, at.more)
                    continue
                }
                pick(hover.pick, at.more)
            }
            goOn()
        }
    }

    /** The click has its answer, and the pointer is followed again. */
    private fun goOn() {
        clicked = false
        if (state.value.run { note != null || taking != null }) return
        if (next == null) next = after?.let { Next(it, null) }
        after = null
    }

    /** Has the picture of [wanted] taken and picks it, or says why there is none. */
    private suspend fun takePicture(wanted: PointPick, place: ScreenPlace, more: Boolean) {
        if (state.value.picks.count { !it.isSameThing(wanted) } >= MOST_PICKS) {
            mutableState.update { it.copy(taking = null) }
            pick(wanted, more)
            return goOn()
        }
        mutableState.update { it.copy(taking = wanted, hover = null) }
        if (!more) finish()
        val taken = inTime(wanted.box)
        mutableState.update { it.copy(taking = null, note = (taken as? PointTaken.Refused)?.let { no -> PointNote(no.why, wanted.box, place) }) }
        if (taken is PointTaken.Picture) pick(picturePick(wanted, taken, words()), more)
        // In the question it stays, and so does what to allow until the person did something about it.
        if (!over && state.value.note?.why?.let { it != PointRefusal.NO_RECORDING } == true) noteLeaves = scope.launch {
            delay(NOTE_MILLIS.milliseconds)
            leaveNote()
        }
        goOn()
    }

    /** Not kept longer by one that cannot be stopped at once, such as while a helper that hangs is ended. */
    private suspend fun inTime(area: ScreenBox): PointTaken {
        val taken = scope.async { take(area) }
        try {
            return withTimeoutOrNull(TAKE_MILLIS.milliseconds) { taken.await() } ?: PointTaken.Refused(PointRefusal.UNREADABLE)
        } finally {
            taken.cancel()
        }
    }

    private fun pick(pick: PointPick, more: Boolean) {
        val others = state.value.picks.filterNot(pick::isSameThing)
        when {
            others.size < MOST_PICKS -> mutableState.update { it.copy(picks = others + pick) }
            more -> mutableState.update { it.copy(hover = PointHover.TooMany) }
        }
        if (!more) finish()
    }

    companion object {
        /** As many as the server takes. */
        const val MOST_PICKS = 8
        const val LOOK_MILLIS = 500
        const val TAKE_MILLIS = 5_000
        private const val NOTE_MILLIS = 4_000

        /** In points, each way. */
        private const val LEAST_AREA = 12

        /** In whole points, and all of what is marked. */
        private fun boxBetween(a: ScreenPlace, b: ScreenPlace): ScreenBox {
            val left = floor(minOf(a.x, b.x)).toInt()
            val top = floor(minOf(a.y, b.y)).toInt()
            return ScreenBox(left, top, ceil(maxOf(a.x, b.x)).toInt() - left, ceil(maxOf(a.y, b.y)).toInt() - top)
        }
    }
}
