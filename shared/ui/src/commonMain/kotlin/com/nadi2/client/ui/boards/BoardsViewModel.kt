package com.nadi2.client.ui.boards

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.BoardView
import com.nadi2.client.data.boards.BoardsState
import com.nadi2.client.data.boards.BoardsStore
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.ColumnsDraft
import com.nadi2.client.data.boards.ColumnsSaved
import com.nadi2.client.data.boards.ItemChange
import com.nadi2.client.data.boards.ItemLink
import com.nadi2.client.data.boards.NewBoard
import com.nadi2.client.data.boards.calendarDates
import com.nadi2.client.data.boards.firstView
import com.nadi2.client.data.boards.viewsFor
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An item that is open. The id may be the app's own for one that is not saved yet. */
@Immutable
data class ItemPlace(val boardId: String, val itemId: String)

/** What a dialog or a sheet asks over the boards. */
@Immutable
sealed interface BoardsQuestion {
    data object BlankBoard : BoardsQuestion

    data class Rename(val boardId: String) : BoardsQuestion

    data class EditColumns(val boardId: String) : BoardsQuestion

    data class DeleteBoard(val boardId: String) : BoardsQuestion

    /** A new item, with this status and on this day when they are given. */
    data class NewItem(val boardId: String, val statusId: String? = null, val day: LocalDate? = null) : BoardsQuestion

    data class DeleteItem(val place: ItemPlace) : BoardsQuestion
}

/** What did not work, said for a moment. */
enum class BoardsNotice { PIN, DELETE_BOARD, DELETE_ITEM, CREATE }

/**
 * The Boards of one Space: which board and item are open, how each board is looked at, and the
 * changes to them. Work outlives the page that asked for it, so a save still finishes.
 */
@Stable
class BoardsViewModel(
    val store: BoardsStore,
    private val preferences: LocalPreferences,
    private val spaceId: String?,
    /** Something was changed by a bot or on another device. */
    private val changes: Flow<Unit> = emptyFlow(),
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** The Boards screen's own, for the boards beside a chat. */
    private val screen: BoardsViewModel? = null,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val state: StateFlow<BoardsState> = store.state

    /** The open board. */
    var boardId: String? by mutableStateOf(null)
        private set

    /** The open items, the shown one last: a linked item opens over the one it was opened from. */
    var openItems: List<ItemPlace> by mutableStateOf(emptyList())
        private set

    /** The ways to begin a board show, over the boards there are. */
    var making: Boolean by mutableStateOf(false)

    /** A board is being made, so none of the ways to begin one can be pressed. */
    var busy: Boolean by mutableStateOf(false)
        private set

    var notice: BoardsNotice? by mutableStateOf(null)

    var question: BoardsQuestion? by mutableStateOf(null)

    /** The server takes changes to boards. */
    var takesChanges: Boolean
        get() = screen?.takesChanges ?: takes
        set(value) {
            takes = value
        }
    private var takes by mutableStateOf(true)

    private val views: MutableMap<String, BoardView> = screen?.views ?: mutableStateMapOf()
    private var kept = false

    /** The page is on screen; away from it nothing is read, as coming back reads everything. */
    private var shown = false

    init {
        work.launch {
            changes.collectLatest {
                // Several signals come with one change.
                delay(CHANGE_PAUSE_MS)
                if (shown) read()
            }
        }
    }

    /** The page came on screen. */
    fun start() {
        shown = true
        work.launch {
            if (!kept) store.showKept()
            kept = true
            read()
        }
    }

    fun stop() {
        shown = false
    }

    fun refresh() {
        work.launch { read() }
    }

    /**
     * The same boards to open beside a chat: with the same items and views, and a board and an item of its own.
     * The Boards screen does not hear which. A board that is gone stays open there, so that the chat can say so.
     */
    fun besideChat(scope: CoroutineScope): BoardsViewModel = BoardsViewModel(store, preferences, spaceId, changes, scope, zone, screen = this)

    /** Learns which boards there are, where that is not known. */
    fun know() {
        if (state.value.loaded) return
        work.launch {
            store.showKept()
            store.load()
        }
    }

    private suspend fun read() {
        store.load()
        val now = state.value
        if (now.loaded) {
            boardId?.let { if (now.board(it) == null && screen == null) leave() }
            openItems = openItems.filter { now.board(it.boardId) != null }
        }
        (listOfNotNull(boardId) + openItems.map { it.boardId }).distinct().filter { !now.loaded || now.board(it) != null }.forEach { store.loadItems(it) }
        openItems.lastOrNull()?.let { store.loadLinks(it.boardId, it.itemId) }
    }

    /** On a computer a board always stands beside the list: the last one looked at, or else the first. */
    fun openAny() {
        if (boardId != null) return
        val boards = state.value.boards
        (boards.firstOrNull { it.id == preferences.string(lastKey) } ?: boards.firstOrNull())?.let { open(it.id) }
    }

    /**
     * No board shows, so the list of them must, as the way on. Not while the first boards are read, nor
     * for the moment before one opens by itself ([openAny]).
     */
    fun needsList(state: BoardsState): Boolean = when {
        making -> true
        state.boards.isEmpty() -> state.loaded || state.unavailable || state.error != null
        else -> boardId != null && state.board(boardId) == null
    }

    fun open(id: String) {
        making = false
        if (boardId != id) openItems = emptyList()
        boardId = id
        // Beside a chat a board is read once it shows.
        if (screen != null && !shown) return
        if (screen == null) preferences.setString(lastKey, id)
        work.launch { store.loadItems(id) }
    }

    /** Opens the board [id] with [item], or with none. */
    fun show(id: String, item: ItemPlace?) {
        open(id)
        if (item == null) openItems = emptyList() else openItem(item)
    }

    /** One step back on a phone: from an item, a board or the ways to begin one. False at the boards themselves. */
    fun back(): Boolean {
        when {
            openItems.isNotEmpty() -> closeItem()
            boardId != null -> leave()
            making -> making = false
            else -> return false
        }
        return true
    }

    fun leave() {
        boardId = null
        openItems = emptyList()
    }

    private val lastKey = "boards.last.$spaceId"

    /** How [board] is looked at: as last chosen on this device, while it still can be. */
    fun view(board: Board, items: List<BoardItem>, phone: Boolean): BoardView {
        val possible = board.viewsFor(items)
        val chosen = views[board.id] ?: preferences.string(viewKey(board.id))?.let { name -> BoardView.entries.firstOrNull { it.name == name } }
        return chosen?.takeIf { it in possible } ?: board.firstView(phone).takeIf { it in possible } ?: possible.first()
    }

    fun setView(boardId: String, view: BoardView) {
        views[boardId] = view
        preferences.setString(viewKey(boardId), view.name)
    }

    private fun viewKey(boardId: String) = "boards.view.$boardId"

    /** Opens an item, [over] the one that is open or in its place. */
    fun openItem(place: ItemPlace, over: Boolean = false) {
        if (openItems.lastOrNull() == place) return
        openItems = if (over) openItems.filterNot { it == place } + place else listOf(place)
        work.launch {
            if (state.value.items[place.boardId]?.loaded != true) store.loadItems(place.boardId)
            store.loadLinks(place.boardId, place.itemId)
        }
    }

    fun closeItem() {
        openItems = openItems.dropLast(1)
    }

    fun canEdit(board: Board, state: BoardsState): Boolean = takesChanges && board.id !in state.readOnly

    /** The copy the device keeps has dots for its secrets, which a change would write over the real words. So its items are only read. */
    fun canEditItems(board: Board, state: BoardsState): Boolean = canEdit(board, state) && state.items[board.id]?.loaded == true

    fun canEdit(item: BoardItem, board: Board, state: BoardsState): Boolean = canEditItems(board, state) || canEdit(board, state) && state.unsaved(item.id)?.isNew == true

    fun create(board: NewBoard) {
        if (busy) return
        busy = true
        work.launch {
            when (val made = store.create(board)) {
                is Nadi2Result.Success -> open(made.value.id)
                is Nadi2Result.Failure -> notice = BoardsNotice.CREATE
            }
            busy = false
        }
    }

    /** Adds an item with what [draft] holds, and answers where it is. */
    fun add(boardId: String, draft: ItemChange): ItemPlace {
        val id = store.addItem(boardId, draft)
        work.launch { store.send(id) }
        return ItemPlace(boardId, id)
    }

    fun change(place: ItemPlace, change: ItemChange) {
        store.changeItem(place.boardId, place.itemId, change)
        work.launch {
            store.send(place.itemId)
            if (change.links.isNotEmpty()) store.loadLinks(place.boardId, place.itemId)
        }
    }

    /** What putting [value] in [column] changes: a board's date also places the item on the Space's calendar. */
    fun changeOf(board: Board, item: BoardItem?, column: BoardColumn, value: JsonElement): ItemChange {
        val dates = if (column.type == ColumnType.DATE && column.id == board.dateColumn?.id) item.calendarDates((value as? JsonPrimitive)?.takeIf { it != JsonNull }?.content, zone()) else null
        return ItemChange(JsonObject(mapOf(column.id to value)), dates)
    }

    fun linksOf(column: BoardColumn, items: List<ItemLink>): ItemChange = ItemChange(links = mapOf(column.id to items))

    /** Moves an item to the status [choiceId], or to none. */
    fun move(board: Board, item: BoardItem, choiceId: String?) {
        val column = board.statusColumn ?: return
        if (item.id !in state.value.itemsOf(board.id).map { it.id }) return
        change(ItemPlace(board.id, item.id), changeOf(board, item, column, choiceId?.let(::JsonPrimitive) ?: JsonNull))
    }

    fun retry(itemId: String) {
        work.launch { store.send(itemId) }
    }

    fun retryAll(boardId: String) = state.value.unsaved.filter { it.boardId == boardId && it.error != null }.forEach { retry(it.itemId) }

    fun discard(place: ItemPlace) {
        val isNew = state.value.unsaved(place.itemId)?.isNew == true
        store.discard(place.itemId)
        if (isNew) openItems = openItems - place
    }

    fun removeItem(place: ItemPlace) {
        openItems = openItems - place
        work.launch { if (store.removeItem(place.boardId, place.itemId) is Nadi2Result.Failure) notice = BoardsNotice.DELETE_ITEM }
    }

    fun setPinned(boardId: String, pinned: Boolean) {
        work.launch { if (store.setPinned(boardId, pinned) is Nadi2Result.Failure) notice = BoardsNotice.PIN }
    }

    fun removeBoard(id: String, onRemoved: () -> Unit = {}) {
        work.launch {
            if (store.remove(id) is Nadi2Result.Success) {
                if (boardId == id) leave()
                onRemoved()
            } else {
                notice = BoardsNotice.DELETE_BOARD
            }
        }
    }

    /** [onDone] is told whether the server did. */
    fun rename(boardId: String, name: String, onDone: (Boolean) -> Unit) {
        work.launch { onDone(store.rename(boardId, name) is Nadi2Result.Success) }
    }

    fun saveColumns(boardId: String, draft: ColumnsDraft, onDone: (ColumnsSaved) -> Unit) {
        work.launch { onDone(store.saveColumns(boardId, draft)) }
    }

    /** Reads again what an item is linked with. */
    fun loadLinks(place: ItemPlace) {
        work.launch { store.loadLinks(place.boardId, place.itemId) }
    }

    /** The items of a board to link to. */
    fun loadLinkable(boardId: String) {
        work.launch { store.loadItems(boardId) }
    }

    private companion object {
        const val CHANGE_PAUSE_MS = 400L
    }
}
