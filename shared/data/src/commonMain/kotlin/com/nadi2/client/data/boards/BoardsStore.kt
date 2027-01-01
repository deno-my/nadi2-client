package com.nadi2.client.data.boards

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.offline.KeptValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

/** The items of a board as the server last gave them. */
data class BoardItems(
    val items: List<BoardItem> = emptyList(),
    /** The server has answered; until then they are the ones the device keeps. */
    val loaded: Boolean = false,
    /** Why they could not be read the last time. */
    val error: Nadi2Error? = null,
)

/** What the person changed in an item that the server does not have yet. It stays until it is saved or let go. */
data class UnsavedItem(
    val boardId: String,
    /** For a new item an id of the app's own, until the server has given it one. */
    val itemId: String,
    val change: ItemChange,
    /** The item as it was, also when the server has none any more; null for a new one. */
    val before: BoardItem?,
    /** Why the last try failed; null while it is being saved. */
    val error: Nadi2Error? = null,
) {
    val isNew: Boolean get() = before == null

    /** Tells the server that a new item sent again, after an answer was lost, is the same one. */
    internal val key: ItemKey? get() = if (isNew) ItemKey(ItemKey.SOURCE, itemId) else null
}

data class BoardsState(
    /** The pinned ones first, in the order of the pins, then the last changed. */
    val boards: List<Board> = emptyList(),
    /** The server has answered; until then these are the ones the device keeps. */
    val loaded: Boolean = false,
    /** The server has no boards yet. */
    val unavailable: Boolean = false,
    /** Why the boards could not be read the last time. */
    val error: Nadi2Error? = null,
    val items: Map<String, BoardItems> = emptyMap(),
    /** What each item is linked with, by the item's id, once it was read. */
    val links: Map<String, List<ItemLink>> = emptyMap(),
    /** The items whose links could not be read the last time. */
    val linksFailed: Set<String> = emptySet(),
    val unsaved: List<UnsavedItem> = emptyList(),
    /** The boards the server refused this person's changes to. */
    val readOnly: Set<String> = emptySet(),
    /** The ids the server gave new items, by the ones they had here. */
    private val given: Map<String, String> = emptyMap(),
    /** When the server dated what was last saved here, by the item's id. */
    private val saves: Map<String, String> = emptyMap(),
) {
    fun board(id: String?): Board? = boards.firstOrNull { it.id == id }

    /** The items of a board with the person's own changes, the last changed first. */
    fun itemsOf(boardId: String): List<BoardItem> {
        val saved = items[boardId]?.items.orEmpty()
        val mine = unsaved.filter { it.boardId == boardId }
        if (mine.isEmpty()) return saved
        val byId = saved.associateBy { it.id }
        val changed = mine.asReversed().map {
            val item = byId[it.itemId] ?: it.before ?: BoardItem(it.itemId, boardId, links = emptyList())
            it.change.on(if (it.change.links.isEmpty()) item else item.copy(links = linksOf(item)))
        }
        val ids = changed.map { it.id }.toSet()
        // The server may have a new one already, when only its answer was lost.
        val keys = mine.mapNotNull { it.key }.toSet()
        return changed + saved.filterNot { it.id in ids || it.keys.any(keys::contains) }
    }

    fun item(boardId: String, itemId: String): BoardItem? = idOf(itemId).let { id -> itemsOf(boardId).firstOrNull { it.id == id } }

    /** What [item] is linked with; null while that is not known, which is not the same as nothing. */
    fun linksOf(item: BoardItem): List<ItemLink>? = item.links ?: links[item.id]

    /** The id an item has now: the server's, once a new one was saved. */
    fun idOf(itemId: String): String = given[itemId] ?: itemId

    fun unsaved(itemId: String): UnsavedItem? = idOf(itemId).let { id -> unsaved.firstOrNull { it.itemId == id } }

    /** The board has more items than the server gives: only the latest are here. */
    fun isCut(boardId: String): Boolean = items[boardId]?.items.orEmpty().size >= BoardsApi.MAX_ITEMS

    internal fun gave(own: String, id: String) = copy(given = given + (own to id))

    internal fun saves(item: BoardItem) = if (item.updatedAt == null) this else copy(saves = saves + (item.id to item.updatedAt))

    /** The last change of [item] was made in this app. */
    internal fun savedHere(item: BoardItem): Boolean = item.updatedAt != null && saves[item.id] == item.updatedAt
}

/** What came of saving the columns of a board. */
sealed interface ColumnsSaved {
    data object Done : ColumnsSaved

    /** They were changed elsewhere since the person began: nothing was saved. [board] is how it is now. */
    data class ChangedElsewhere(val board: Board) : ColumnsSaved

    data class Failed(val error: Nadi2Error) : ColumnsSaved
}

/**
 * The boards of one Space. What the person changes in an item shows at once. When it cannot be
 * saved it stays as they typed it, with the reason, until they try again or let it go.
 *
 * @param kept Where the device keeps an answer of this Space by its name, to show without a connection.
 */
class BoardsStore(private val api: BoardsApi, private val kept: ((name: String) -> KeptValue)? = null) {
    private val mutableState = MutableStateFlow(BoardsState())
    val state: StateFlow<BoardsState> = mutableState.asStateFlow()

    /** Reads and changes go one after the other, so an old answer never undoes a change. */
    private val lock = Mutex()

    /** Shows the boards the device keeps until the server has given them. */
    suspend fun showKept() {
        val boards = kept?.invoke(BOARDS)?.read(ListSerializer(Board.serializer())) ?: return
        mutableState.update { if (it.loaded || it.unavailable) it else it.copy(boards = boards) }
    }

    /** Reads the boards again. A list that cannot be read keeps what it showed. */
    suspend fun load() = lock.withLock { readBoards() }

    private suspend fun readBoards() = coroutineScope {
        val pins = async { api.pinned() }
        when (val read = api.list()) {
            is Nadi2Result.Success -> {
                val order = (pins.await() as? Nadi2Result.Success)?.value
                mutableState.update { s ->
                    val boards = read.value.filter { it.archivedAt == null }.map { if (order == null) it else it.copy(pinned = it.id in order) }
                    s.copy(boards = boards.pinnedFirst(order), loaded = true, unavailable = false, error = null)
                }
                keepBoards()
            }
            is Nadi2Result.Failure -> {
                pins.cancel()
                val missing = (read.error as? Nadi2Error.Http)?.status == 404
                mutableState.update { it.copy(unavailable = missing, error = read.error, boards = if (missing) emptyList() else it.boards) }
            }
        }
    }

    private fun List<Board>.pinnedFirst(order: List<String>?): List<Board> {
        val (pinned, others) = partition { it.pinned == true }
        return (if (order == null) pinned else pinned.sortedBy { order.indexOf(it.id) }) + others
    }

    private fun keepBoards() = kept?.invoke(BOARDS)?.keep(ListSerializer(Board.serializer()), state.value.boards)

    /** Shows the items the device keeps of a board, and then the server's. */
    suspend fun loadItems(boardId: String) {
        if (state.value.items[boardId] == null) {
            val items = kept?.invoke(boardId)?.read(ListSerializer(BoardItem.serializer()))
            if (items != null) mutableState.update { if (it.items[boardId] == null) it.copy(items = it.items + (boardId to BoardItems(items))) else it }
        }
        lock.withLock { readItems(boardId) }
    }

    private suspend fun readItems(boardId: String) {
        val read = api.items(boardId)
        mutableState.update { s ->
            val before = s.items[boardId] ?: BoardItems()
            s.copy(
                items = s.items + (boardId to when (read) {
                    is Nadi2Result.Success -> BoardItems(read.value.filter { it.archivedAt == null }, loaded = true)
                    is Nadi2Result.Failure -> before.copy(error = read.error)
                }),
            )
        }
        if (read is Nadi2Result.Success) keepItems(boardId)
    }

    /**
     * What each of [calls] changed, for those that can be told: the newest items of every board are looked at, and a
     * call changes one board only, so one that fits several is left out. Null when a board could not be read.
     */
    suspend fun changesOf(calls: List<BoardCall>): List<BoardChange>? {
        // The bot may have just made the board.
        load()
        val now = state.value
        if (now.unavailable) return emptyList()
        if (!now.loaded || now.error != null) return null
        val newest = coroutineScope {
            now.boards.chunked(READS_AT_ONCE).flatMap { some -> some.map { board -> async { board.id to api.items(board.id, BoardCall.MOST_ITEMS) } }.awaitAll() }
        }.map { (id, read) -> id to ((read as? Nadi2Result.Success)?.value ?: return null) }
        return calls.mapNotNull { call ->
            val (boardId, items) = newest.map { (id, items) -> id to items.changedBy(listOf(call), state.value) }.singleOrNull { it.second.isNotEmpty() } ?: return@mapNotNull null
            BoardChange(call.runId, boardId, items.map { it.id }.toSet())
        }
    }

    private fun keepItems(boardId: String) = kept?.invoke(boardId)?.keep(ListSerializer(BoardItem.serializer()), state.value.items[boardId]?.items.orEmpty())

    /** Reads what the item is linked with. What was read before stays when it fails. */
    suspend fun loadLinks(boardId: String, itemId: String) {
        val id = state.value.idOf(itemId)
        if (state.value.unsaved(id)?.isNew == true) return
        val read = api.links(boardId, id)
        mutableState.update { if (read is Nadi2Result.Success) it.copy(links = it.links + (id to read.value), linksFailed = it.linksFailed - id) else it.copy(linksFailed = it.linksFailed + id) }
    }

    suspend fun create(board: NewBoard): Nadi2Result<Board> = lock.withLock {
        api.create(board).also { made ->
            if (made is Nadi2Result.Success) {
                mutableState.update { s ->
                    val (pinned, others) = s.boards.filterNot { it.id == made.value.id }.partition { it.pinned == true }
                    s.copy(boards = pinned + made.value.copy(count = made.value.count ?: 0) + others, items = s.items + (made.value.id to BoardItems(loaded = true)))
                }
                keepBoards()
            }
        }
    }

    suspend fun rename(boardId: String, name: String): Nadi2Result<Unit> = lock.withLock {
        changed(boardId, api.rename(boardId, name.trim())).map { }
    }

    /** Saves the columns of [draft], unless they are not the ones it began with any more. */
    suspend fun saveColumns(boardId: String, draft: ColumnsDraft): ColumnsSaved = lock.withLock {
        when (val now = api.get(boardId)) {
            is Nadi2Result.Failure -> ColumnsSaved.Failed(now.error)
            is Nadi2Result.Success -> {
                if (now.value.columns != draft.before) {
                    show(now.value)
                    return@withLock ColumnsSaved.ChangedElsewhere(now.value)
                }
                when (val saved = changed(boardId, api.saveColumns(boardId, draft.toSave()))) {
                    is Nadi2Result.Success -> ColumnsSaved.Done
                    is Nadi2Result.Failure -> ColumnsSaved.Failed(saved.error)
                }
            }
        }
    }

    private fun changed(boardId: String, answer: Nadi2Result<Board>): Nadi2Result<Board> {
        if (answer is Nadi2Result.Success) show(answer.value) else if (answer is Nadi2Result.Failure) refused(boardId, answer.error)
        return answer
    }

    /** The server leaves out of some answers how many items there are and whether it is pinned. */
    private fun show(board: Board) {
        mutableState.update { s -> s.copy(boards = s.boards.map { if (it.id == board.id) board.copy(count = board.count ?: it.count, pinned = board.pinned ?: it.pinned) else it }) }
        keepBoards()
    }

    /** Pins a board or takes its pin off; it shows at once and is put back when the server refuses. */
    suspend fun setPinned(boardId: String, pinned: Boolean): Nadi2Result<Unit> = lock.withLock {
        val before = state.value.boards
        mutableState.update { s ->
            val board = s.board(boardId)?.copy(pinned = pinned) ?: return@update s
            val (first, others) = (s.boards.filterNot { it.id == boardId }).partition { it.pinned == true }
            s.copy(boards = first + board + others)
        }
        val sent = api.setPinned(boardId, pinned)
        if (sent is Nadi2Result.Failure) mutableState.update { it.copy(boards = before) } else keepBoards()
        sent
    }

    suspend fun remove(boardId: String): Nadi2Result<Unit> = lock.withLock {
        api.archive(boardId).also { sent ->
            if (sent is Nadi2Result.Success) {
                mutableState.update { s -> s.copy(boards = s.boards.filterNot { it.id == boardId }, items = s.items - boardId, unsaved = s.unsaved.filterNot { it.boardId == boardId }) }
                keepBoards()
                keepItems(boardId)
            } else if (sent is Nadi2Result.Failure) {
                refused(boardId, sent.error)
            }
        }
    }

    /** Adds an item with what [change] says and answers the id it has here at once; [send] saves it. */
    fun addItem(boardId: String, change: ItemChange): String {
        val id = List(OWN_LENGTH) { OWN_LETTERS.random() }.joinToString("")
        mutableState.update { it.copy(unsaved = it.unsaved + UnsavedItem(boardId, id, change, before = null)) }
        return id
    }

    /** Changes an item here at once; [send] saves it. Changes not saved yet go together. */
    fun changeItem(boardId: String, itemId: String, change: ItemChange) = mutableState.update { s ->
        val id = s.idOf(itemId)
        val waiting = s.unsaved(id)
        if (waiting != null) {
            s.copy(unsaved = s.unsaved.map { if (it === waiting) it.copy(change = it.change.then(change), error = null) else it })
        } else {
            // Never the copy the device keeps, which has dots for its secrets.
            val item = s.items[boardId]?.takeIf { it.loaded }?.items?.firstOrNull { it.id == id } ?: return@update s
            s.copy(unsaved = s.unsaved + UnsavedItem(boardId, id, change, before = item))
        }
    }

    /** Saves what was changed in an item, or tries again. Returns whether the server has it all. */
    suspend fun send(itemId: String): Boolean = lock.withLock { sendAll(itemId) }

    /** Until nothing is left: more may be changed while a change is on its way. */
    private suspend fun sendAll(itemId: String): Boolean {
        while (true) {
            val waiting = state.value.unsaved(itemId) ?: return true
            if (waiting.error != null) setError(waiting.itemId, null)
            when (val sent = api.save(waiting.boardId, waiting.itemId.takeUnless { waiting.isNew }, waiting.change, waiting.key)) {
                is Nadi2Result.Success -> saved(waiting, sent.value)
                is Nadi2Result.Failure -> {
                    setError(waiting.itemId, sent.error)
                    refused(waiting.boardId, sent.error)
                    return false
                }
            }
        }
    }

    private fun setError(itemId: String, error: Nadi2Error?) = mutableState.update { s -> s.copy(unsaved = s.unsaved.map { if (it.itemId == itemId) it.copy(error = error) else it }) }

    private fun saved(sent: UnsavedItem, item: BoardItem) {
        mutableState.update { s ->
            val before = s.items[sent.boardId] ?: BoardItems()
            val links = item.links ?: (sent.before?.links ?: s.links[item.id] ?: emptyList<ItemLink>().takeIf { sent.isNew })?.let { sent.change.on(BoardItem(item.id, item.boardId, links = it)).links }
            // What was changed while this was on its way is still to be saved, to the item the server now has.
            val rest = s.unsaved.mapNotNull { if (it.itemId != sent.itemId) it else it.copy(itemId = item.id, before = item).takeIf { left -> left.change != sent.change } }
            s.copy(
                items = s.items + (sent.boardId to before.copy(items = listOf(item) + before.items.filterNot { it.id == item.id })),
                boards = if (sent.isNew && before.items.none { it.id == item.id }) s.boards.map { if (it.id == sent.boardId) it.copy(count = (it.count ?: 0) + 1) else it } else s.boards,
                unsaved = rest,
                links = if (links == null) s.links else s.links + (item.id to links),
            ).saves(item).let { if (sent.isNew) it.gave(sent.itemId, item.id) else it }
        }
        keepItems(sent.boardId)
    }

    /** Lets go of what could not be saved: the item is as the server has it, and a new one is gone. */
    fun discard(itemId: String) = mutableState.update { s -> s.idOf(itemId).let { id -> s.copy(unsaved = s.unsaved.filterNot { it.itemId == id }) } }

    suspend fun removeItem(boardId: String, itemId: String): Nadi2Result<Unit> = lock.withLock {
        val id = state.value.idOf(itemId)
        if (state.value.unsaved(id)?.isNew == true) {
            discard(id)
            return@withLock Nadi2Result.Success(Unit)
        }
        api.archiveItem(boardId, id).also { sent ->
            if (sent is Nadi2Result.Success) {
                mutableState.update { s ->
                    val items = s.items[boardId] ?: BoardItems()
                    s.copy(
                        items = s.items + (boardId to items.copy(items = items.items.filterNot { it.id == id })),
                        boards = s.boards.map { if (it.id == boardId) it.copy(count = it.count?.let { n -> (n - 1).coerceAtLeast(0) }) else it },
                        unsaved = s.unsaved.filterNot { it.itemId == id },
                    )
                }
                keepItems(boardId)
            } else if (sent is Nadi2Result.Failure) {
                refused(boardId, sent.error)
            }
        }
    }

    /** Rights the person does not have are not offered again. */
    private fun refused(boardId: String, error: Nadi2Error) {
        if ((error as? Nadi2Error.Http)?.status == 403) mutableState.update { it.copy(readOnly = it.readOnly + boardId) }
    }

    private companion object {
        const val BOARDS = "all"

        const val READS_AT_ONCE = 4

        /** The app's own ids are also keys, which a search of the items reads: without vowels and digits they are never a word or a number. */
        const val OWN_LETTERS = "bcdfghjklmnpqrstvwxz"
        const val OWN_LENGTH = 24
    }
}
