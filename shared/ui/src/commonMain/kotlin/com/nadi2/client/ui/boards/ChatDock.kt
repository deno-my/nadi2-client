package com.nadi2.client.ui.boards

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.data.boards.BoardCall
import com.nadi2.client.data.boards.BoardChange
import com.nadi2.client.data.boards.ChangedBoard
import com.nadi2.client.data.boards.KeptDock
import com.nadi2.client.data.boards.with
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.artifacts.ArtifactBots
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What shows in the panel beside a chat, where it has both. */
internal enum class DockTab { BOARD, PAGE }

/** The board that is open beside one chat, or over it on a phone. The device remembers which until the person closes it. */
@Stable
internal class ChatDock(val model: BoardsViewModel, private val preferences: LocalPreferences, private val key: String) {
    private val kept = KeptDock.of(preferences, key)

    val boardId: String? get() = model.boardId

    var tab: DockTab by mutableStateOf(DockTab.BOARD)

    /** On a phone the board lies over the chat, so a chat opens without the one it had open before. */
    var over: Boolean by mutableStateOf(false)

    /** What the bots changed while the chat was open. */
    private var changes: List<BoardChange> by mutableStateOf(emptyList())

    /** The boards the chat's bots changed, the last one last. */
    val changed: List<ChangedBoard>
        get() {
            val now = changes.map { ChangedBoard(it.runId, it.boardId, it.itemIds.size) }
            return (kept.changed.filterNot { old -> now.any { it.runId == old.runId && it.boardId == old.boardId } } + now).takeLast(MOST_CHANGED)
        }

    /** The changes of items that were shown already, each by the item and its date. */
    val followed = HashSet<String>()

    private val lookedAt = HashSet<String>()

    init {
        kept.board?.let { model.show(it, item = null) }
    }

    fun open(id: String) {
        tab = DockTab.BOARD
        over = true
        if (id == boardId) return
        model.show(id, item = null)
        keep()
    }

    fun close() {
        model.leave()
        over = false
        keep()
    }

    /** Finds the boards that [calls] changed, each call once. */
    suspend fun follow(calls: Flow<List<BoardCall>>) {
        calls.map { all -> all.filter { it.until != null } }.distinctUntilChanged().collect { ended ->
            // The bot often changes several items one after the other.
            delay(SETTLE_MS)
            val fresh = ended.filter { it.id !in lookedAt }
            if (fresh.isEmpty()) return@collect
            repeat(TRIES) { tried ->
                if (tried > 0) delay(RETRY_MS)
                val found = model.store.changesOf(fresh) ?: return@repeat
                fresh.mapTo(lookedAt) { it.id }
                if (found.isNotEmpty()) {
                    changes = changes.with(found)
                    keep()
                }
                return@collect
            }
        }
    }

    private fun keep() = KeptDock(boardId, changed).keep(preferences, key)

    private companion object {
        const val SETTLE_MS = 600L
        const val RETRY_MS = 3_000L
        const val TRIES = 3

        /** A long chat keeps only its last ones. */
        const val MOST_CHANGED = 5
    }
}

/** The boards beside the chats of the Space that [screen], the Boards screen, shows. */
class ChatDocks(private val screen: BoardsViewModel, private val preferences: LocalPreferences) : ViewModel() {
    private val docks = HashMap<String, ChatDock>()

    internal fun of(chat: ChatRow): ChatDock {
        val key = "$KEY.${chat.kind.name.lowercase()}.${chat.id}"
        return docks.getOrPut(key) { ChatDock(screen.besideChat(viewModelScope), preferences, key) }
    }

    internal companion object {
        /** What a build without these boards never reads, as all that is kept of them. */
        const val KEY = "dock.chat"
    }
}

/** How wide the chat is beside a board or a page. */
class ChatWidthModel(private val preferences: LocalPreferences) : ViewModel() {
    var width: Dp by mutableStateOf(preferences.string(KEY)?.toFloatOrNull()?.takeIf { it.isFinite() }?.dp?.coerceAtLeast(Min) ?: Default)
        private set

    fun drag(to: Dp) {
        width = to.coerceAtLeast(Min)
    }

    fun commit() = preferences.setString(KEY, width.value.toString())

    /** Saves no number, so it follows a default that changes. */
    fun reset() {
        width = Default
        preferences.setString(KEY, "")
    }

    companion object {
        const val KEY = "dock.chatWidth"
        val Default = 380.dp
        val Min = 320.dp
    }
}

/**
 * The boards an open chat can have beside it, and what the home does for them. One for as long as the Space shows:
 * a new one would draw the whole open chat again.
 */
@Stable
internal class DockPlace(
    private val docks: ChatDocks?,
    /** The Space whose boards these are. */
    private val spaceId: String?,
    val width: ChatWidthModel,
    /** Changes with every message in the Space, so only what draws a bot may read it. */
    shownBots: State<ArtifactBots>,
    val personId: String?,
    /** Opens the Boards screen with this board, and with this item open when there is one. */
    val onFullSize: (boardId: String, item: ItemPlace?) -> Unit,
) {
    val bots: ArtifactBots by shownBots

    /** The board of [chat]; null where it is in another Space than these boards, as for a moment when the Space changes. */
    fun of(chat: ChatRow): ChatDock? = docks?.takeIf { spaceId != null && (chat.spaceId == null || chat.spaceId == spaceId) }?.of(chat)
}

internal val LocalDockPlace = staticCompositionLocalOf<DockPlace?> { null }
