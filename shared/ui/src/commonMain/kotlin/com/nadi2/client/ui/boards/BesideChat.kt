package com.nadi2.client.ui.boards

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.BoardsState
import com.nadi2.client.data.boards.StatusGroup
import com.nadi2.client.data.boards.addedIn
import com.nadi2.client.data.boards.changedBy
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/** The space at the sides of a board beside a chat. */
internal val PanelInset = 16.dp

/** How long the person has left the board alone before it scrolls by itself again. */
internal const val QUIET_MS = 5_000L

/** A change this old is not gone to any more. */
private const val STALE_MS = 30_000L

/** An item to bring in sight, once for each change. */
internal class ShowItem(val itemId: String)

/** What a board beside a chat knows of the chat's bots at work, and whether the person is using it. */
@Stable
internal class BesideChat {
    /** The items a bot of the chat added in a run that still goes on. */
    var adding: Set<String> by mutableStateOf(emptySet())

    /** To be scrolled to now. */
    var show: ShowItem? by mutableStateOf(null)

    /** Waits until the person leaves the board alone. */
    var next: ShowItem? by mutableStateOf(null)

    var held: Boolean by mutableStateOf(false)
        private set

    /** Goes up with everything the person does here. */
    var uses: Int by mutableIntStateOf(0)
        private set

    /** The person did something here, and the pause after it is not over. */
    var recent = false

    fun used(held: Boolean = false) {
        uses++
        recent = true
        show = null
        this.held = held
    }
}

/** Hears what the person does on the board. A pointer that only passes over it does nothing. */
internal fun Modifier.notesUse(beside: BesideChat): Modifier = onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown) beside.used()
    false
}.pointerInput(beside) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val held = event.changes.any { it.pressed }
            if (held || event.type == PointerEventType.Press || event.type == PointerEventType.Release || event.type == PointerEventType.Scroll) beside.used(held)
        }
    }
}

private val BoardItem.change: String get() = "$id $updatedAt"

/**
 * Follows the chat's bots on its board: notes what they add, and has an item they changed brought in sight. Not while
 * the person is [busy] with the board or has just used it: it waits a while for them, and is then let go.
 */
@Composable
internal fun rememberBesideChat(dock: ChatDock, state: BoardsState, thread: ThreadState, search: TextFieldState, busy: Boolean): BesideChat {
    val beside = remember(dock) { BesideChat() }
    val boardId = dock.boardId ?: return beside
    val menu = LocalMenuHost.current.request != null
    val occupied = busy || menu || dock.model.question != null || dock.model.openItems.isNotEmpty() || beside.held || search.text.isNotEmpty()
    val items = state.items[boardId]
    val runs = thread.runs.map { it.runId }.toSet()
    LaunchedEffect(items, thread.boardCalls, runs) {
        beside.adding = state.addedIn(runs, thread.boardCalls, boardId)
        val fresh = state.changedBy(thread.boardCalls, boardId).filter { it.change !in dock.followed }
        if (fresh.isEmpty()) return@LaunchedEffect
        fresh.mapTo(dock.followed) { it.change }
        beside.next = ShowItem(fresh.first().id)
    }
    val next = beside.next
    LaunchedEffect(next) {
        if (next == null) return@LaunchedEffect
        delay(STALE_MS)
        beside.next = null
    }
    LaunchedEffect(next, occupied, beside.uses) {
        if (next == null || occupied) return@LaunchedEffect
        if (beside.recent) delay(QUIET_MS)
        beside.recent = false
        beside.show = next
        beside.next = null
    }
    // A phone's keyboard types without keys.
    LaunchedEffect(search.text.toString()) { if (search.text.isNotEmpty()) beside.used() }
    return beside
}

/** Brings an item the chat's bot changed in sight with [show], which is told where to scroll without moving there. */
@Composable
internal fun ShowsChanged(beside: BesideChat?, show: suspend (itemId: String, still: Boolean) -> Unit) {
    val asked = beside?.show ?: return
    val still = LocalReduceMotion.current
    val latest by rememberUpdatedState(show)
    LaunchedEffect(asked) {
        // An item that moved is laid out in its new place first.
        withFrameNanos {}
        latest(asked.itemId, still)
        if (beside.show === asked) beside.show = null
    }
}

/** The group and the place in it that an item has. */
internal fun List<StatusGroup>.placeOf(itemId: String): Pair<Int, Int>? {
    forEachIndexed { group, of -> of.items.indexOfFirst { it.id == itemId }.takeIf { it >= 0 }?.let { return group to it } }
    return null
}

/** Scrolls as little as it takes for all of the item at [index] to show. */
internal suspend fun LazyListState.showWhole(index: Int, still: Boolean) {
    val shown = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (shown == null) return if (still) scrollToItem(index) else animateScrollToItem(index)
    val over = shown.offset + shown.size - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
    val by = if (shown.offset < 0) shown.offset else if (over > 0) minOf(over, shown.offset) else return
    if (still) scrollBy(by.toFloat()) else animateScrollBy(by.toFloat())
}
