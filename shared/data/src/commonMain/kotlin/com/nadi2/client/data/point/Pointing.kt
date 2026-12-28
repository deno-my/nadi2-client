package com.nadi2.client.data.point

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A bot that can be asked about something on the screen. [color] and [logo] are as in [ChatRow]. */
data class PointBot(val id: String, val name: String, val spaceId: String?, val color: String? = null, val logo: Boolean = false)

/**
 * The bots of [list] that can be asked, the one of [lastChat] first and then those with the newest news. What is
 * on a person's screen goes only where nobody else reads it: to a bot each person has a chat of their own with,
 * or to one in a Space without others. The server checks the same.
 */
fun pointBots(list: ChatList, lastChat: String?): List<PointBot> = list.spaces
    .flatMap { space -> space.rows.filter { it.kind == ChatRow.Kind.BOT && (it.privateChat || space.shared == false) }.map { space to it } }
    .sortedWith(compareByDescending<Pair<ChatSpace, ChatRow>> { (_, row) -> row.id == lastChat }.thenByDescending { (_, row) -> row.updatedAt ?: Instant.DISTANT_PAST })
    .map { (space, row) -> PointBot(row.id, row.name, row.spaceId ?: space.spaceId, row.color, row.logoAvatar) }

/** What the pointer is over. */
sealed interface PointHover {
    data class Thing(val pick: PointPick) : PointHover

    data class Refused(val why: PointRefusal) : PointHover

    /** One more was clicked than can be asked about. */
    data object TooMany : PointHover
}

data class PointingState(val bot: PointBot, val hover: PointHover? = null, val picks: List<PointPick> = emptyList())

/** What a person picked, for [bot]. Without [picks] they only started to type. */
data class PointQuestion(val bot: PointBot, val picks: List<PointPick>)

/**
 * One time of pointing, from the shortcut to [ask], which is where the question begins. [look] is asked about one
 * place at a time, the newest, and gets [LOOK_MILLIS]: an app that is slow makes the outline late and nothing else.
 * All of it belongs to the thread of [scope].
 */
class Pointing(
    private val scope: CoroutineScope,
    /** Never empty; the first is the one to ask, until the person changes it. */
    private val bots: List<PointBot>,
    private val look: suspend (ScreenPlace) -> PointAnswer,
    private val ask: (PointQuestion) -> Unit,
) {
    /** [more] is null where the pointer only went by, and otherwise whether a click there adds to the picks and goes on. */
    private class Next(val place: ScreenPlace, val more: Boolean?)

    private val mutableState = MutableStateFlow(PointingState(bots.first()))
    val state: StateFlow<PointingState> = mutableState.asStateFlow()

    private var next: Next? = null
    private var looking: Job? = null

    /** The place looked at now was clicked. */
    private var clicked = false

    /** Where the pointer went while a click waited for its answer. */
    private var after: ScreenPlace? = null
    private var over = false

    fun move(place: ScreenPlace) = seek(Next(place, null))

    fun click(place: ScreenPlace, more: Boolean) = seek(Next(place, more))

    fun changeBot(step: Int) {
        if (!over) mutableState.update { it.copy(bot = bots[(bots.indexOf(it.bot) + step).mod(bots.size)]) }
    }

    /** Goes on to the question with what was picked so far, such as when the person starts to type. */
    fun finish() {
        if (over) return
        end()
        ask(PointQuestion(state.value.bot, state.value.picks))
    }

    /** Nothing is asked any more, and an answer that is on its way changes nothing. */
    fun end() {
        over = true
        looking?.cancel()
        mutableState.update { it.copy(hover = null) }
    }

    private fun seek(at: Next) {
        if (over) return
        // A click waits for its answer, and what the pointer does meanwhile does not change it.
        if (next?.more != null || clicked) {
            after = at.place
            return
        }
        next = at
        if (looking?.isActive != true) looking = scope.launch { lookOn() }
    }

    private suspend fun lookOn() {
        while (true) {
            val at = next ?: return
            next = null
            clicked = at.more != null
            val answer = withTimeoutOrNull(LOOK_MILLIS.milliseconds) { look(at.place) } ?: PointAnswer.Refused(PointRefusal.UNREADABLE)
            clicked = false
            val hover = when (answer) {
                is PointAnswer.Seen -> pickAt(answer.at, at.place).let { if (it.source.text == null) PointHover.Refused(PointRefusal.NOTHING_TO_READ) else PointHover.Thing(it) }
                is PointAnswer.Refused -> PointHover.Refused(answer.why)
                PointAnswer.Nothing -> null
            }
            // The pointer went on meanwhile, so this is of use only where it is still over the same thing.
            val now = next?.place ?: at.place
            if (now == at.place || hover is PointHover.Thing && now in hover.pick.box) mutableState.update { it.copy(hover = hover) }
            if (at.more != null && hover is PointHover.Thing) pick(hover.pick, at.more)
            after?.let { if (next == null) next = Next(it, null) }
            after = null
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
    }
}
