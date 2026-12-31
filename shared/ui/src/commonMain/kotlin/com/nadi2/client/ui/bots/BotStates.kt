package com.nadi2.client.ui.bots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.ModelWait
import com.nadi2.client.data.thread.StepKind
import com.nadi2.client.data.thread.ThreadStore
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The [state] of a bot. With [news] it only just came to it, while the app looked on: then it hops, cheers or slumps. */
@Immutable
internal data class BotMood(val state: BotState, val news: Boolean)

/**
 * What each bot is doing, for every place that shows it. An open chat knows its steps; of the
 * others the chat list says only that they work or wait. Used from the main thread.
 */
@Stable
internal class BotStates(private val scope: CoroutineScope, private val time: TimeSource = TimeSource.Monotonic) {
    private val moods = HashMap<String, MutableState<BotMood>>()
    private var listed = emptyMap<String, BotState>()
    private val chats = LinkedHashMap<Any, Map<String, BotState>>()
    private val calls = HashMap<String, BotState>()
    private val ends = HashMap<String, BotState>()
    private val endedAt = HashMap<String, TimeMark>()

    /** What the bot [id] is doing. Read while composing. */
    fun of(id: String): BotMood = mood(id).value

    // Made in a snapshot of its own: one made outside of any cannot be read by a composition that began before it.
    private fun mood(id: String) = moods.getOrPut(id) { Snapshot.withMutableSnapshot { mutableStateOf(BotMood(known(id), news = false)) } }

    // In a call the end of an answer is no news: the bot still speaks it, and then listens.
    private fun known(id: String): BotState = when (val call = calls[id]) {
        null -> ends[id] ?: work(id)
        BotState.REST -> work(id)
        BotState.THINKING -> work(id).takeIf { it != BotState.REST } ?: call
        else -> call
    }

    private fun work(id: String): BotState = chats.values.firstNotNullOfOrNull { it[id] } ?: listed[id] ?: BotState.REST

    /** The chat list has these [rows]. [news] is false for what was so before the app looked. */
    fun list(rows: List<ChatRow>, news: Boolean) {
        val next = HashMap<String, BotState>()
        for (row in rows) if (row.kind == ChatRow.Kind.BOT) if (row.waiting) next[row.id] = BotState.WAITING else if (row.working) next[row.id] = BotState.THINKING
        change(listed.keys + next.keys, news) { listed = next }
    }

    /** The bots at work in the open chat [chat]. */
    fun heard(chat: Any, bots: Map<String, BotState>, news: Boolean) = change(chats[chat].orEmpty().keys + bots.keys, news) { chats[chat] = bots }

    /** The chat [chat] is closed, so what goes on there is no longer heard. */
    fun left(chat: Any) = change(chats[chat].orEmpty().keys, news = false) { chats.remove(chat) }

    /** The bot [id] is in a call and [state] there; null once it is in none. What it does to answer shows while it is only [BotState.THINKING]. */
    fun inCall(id: String, state: BotState?) = change(setOf(id), news = true) { if (state == null) calls -= id else calls[id] = state }

    /**
     * A reply of the bot [id] just came to its end. It shows for a moment. The server's alert tells
     * the same as the open chat, so one [byAlert] soon after another end is not a second one.
     */
    fun ended(id: String, failed: Boolean, byAlert: Boolean = false) {
        if (id in ends || byAlert && endedAt[id]?.let { it.elapsedNow() < SAME_END } == true) return
        endedAt[id] = time.markNow()
        change(setOf(id), news = true) { ends[id] = if (failed) BotState.ERROR else BotState.SUCCESS }
        scope.launch {
            delay(END_SHOWS)
            change(setOf(id), news = false) { ends -= id }
        }
    }

    private fun change(ids: Set<String>, news: Boolean, change: () -> Unit) {
        val before = ids.associateWith(::work)
        change()
        for (id in ids) {
            val now = work(id)
            // Gone on to something else already.
            if (now != before[id] && now != BotState.REST) ends -= id
            val mood = mood(id)
            if (mood.value.state != known(id)) mood.value = BotMood(known(id), news)
        }
    }

    private companion object {
        val END_SHOWS = 2_600.milliseconds
        val SAME_END = 10.seconds
    }
}

/** What the bots are doing. Null where nothing says, as in a picture of a bot. */
internal val LocalBotStates = staticCompositionLocalOf<BotStates?> { null }

/** What a bot is doing in a chat, from its [runs] there; null when it has none. */
internal fun stateOf(runs: List<LiveRun>): BotState? {
    if (runs.isEmpty()) return null
    val going = runs.filter { !it.waiting }.ifEmpty { return BotState.WAITING }
    val heard = going.filter { it.heardSeq >= 0 }.sortedByDescending { it.heardSeq }
    when (heard.firstNotNullOfOrNull { it.wait }) {
        ModelWait.Retry -> return BotState.CONFUSED
        is ModelWait.Quota -> return BotState.SLEEPING
        null -> Unit
    }
    if (going.any { it.composing || it.justSaved }) return BotState.WRITING
    return when (heard.firstOrNull()?.steps?.lastOrNull()?.let { StepKind.of(it.label) }) {
        null -> BotState.THINKING
        StepKind.WEB_SEARCH -> BotState.SEARCHING
        StepKind.WEB_PAGE, StepKind.FILE_READ -> BotState.READING
        StepKind.FILE_WRITE -> BotState.WRITING
        StepKind.BROWSER, StepKind.COMMAND, StepKind.OTHER -> BotState.WORKING
    }
}

/** Follows the bots of an open chat for as long as it is on screen. [botId] is whose chat it is; null for a group. */
@Composable
internal fun FollowBots(store: ThreadStore, botId: String?) {
    val states = LocalBotStates.current ?: return
    LaunchedEffect(states, store) {
        launch { store.endings.collect { end -> (end.botId ?: botId)?.let { states.ended(it, end.failed) } } }
        var live = false
        try {
            store.state.map { chat -> chat.live to chat.runs.groupBy { it.botId ?: botId }.mapNotNull { (id, runs) -> id?.let { it to stateOf(runs)!! } }.toMap() }.distinctUntilChanged().collect { (now, bots) ->
                states.heard(store, bots, news = live && now)
                live = now
            }
        } finally {
            states.left(store)
        }
    }
}

/** Follows the bots of the chat list, and the server's alerts for those whose chat is not open. */
@Composable
internal fun FollowBots(store: ChatListStore) {
    val states = LocalBotStates.current ?: return
    LaunchedEffect(states, store) {
        launch {
            store.alerts.collect { alert ->
                if (alert.kind == ChatAlert.Kind.REPLY || alert.kind == ChatAlert.Kind.FAILURE) states.ended(alert.botId, alert.kind == ChatAlert.Kind.FAILURE, byAlert = true)
            }
        }
        var known = false
        store.state.collect { list ->
            states.list(list.list.spaces.flatMap { it.rows }, news = known && list.live)
            known = list.live && !list.loading
        }
    }
}
