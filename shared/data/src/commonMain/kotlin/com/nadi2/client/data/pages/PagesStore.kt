package com.nadi2.client.data.pages

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.isNotFound
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

/** A page in the list of a Space's pages. */
@Serializable
data class PageSummary(
    val id: String,
    val title: String,
    /** The bot or the group that made it; neither once that is gone. */
    val botId: String? = null,
    val groupId: String? = null,
    val pinned: Boolean = false,
    /** The icon and the colour its maker gave it; null until it has. */
    val icon: String? = null,
    val iconColor: String? = null,
    val updatedAt: String,
)

@Serializable
data class PageList(val items: List<PageSummary>, val nextCursor: String? = null)

data class PagesState(
    /** What is loaded so far: the pinned ones in the sidebar's order, then the newest first. */
    val pages: List<PageSummary> = emptyList(),
    /** What the list is searched for. */
    val query: String = "",
    /** The words [pages] are the answer to, which is behind [query] until the server has answered. */
    val answered: String = "",
    /** The server has answered for [query], with a list or with [error]. */
    val ready: Boolean = false,
    /** The first pages are on their way, perhaps with others still showing. */
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** Why there is nothing to show. */
    val error: Nadi2Error? = null,
    /** The next ones could not be read. */
    val moreFailed: Boolean = false,
    internal val cursor: String? = null,
    /** Which reading of the list this is of. What an earlier one still answers is dropped. */
    internal val turn: Int = 0,
    /** How many were loaded before the list was searched, to have as many again once the search ends. */
    internal val before: Int = 0,
    /** Pages deleted here, which an answer on its way may still name. */
    internal val gone: Set<String> = emptySet(),
) {
    val more: Boolean get() = cursor != null
}

/** The pages of one Space, [PagesApi.PAGE] at a time. The server searches them. */
class PagesStore(private val api: PagesApi) {
    private val mutableState = MutableStateFlow(PagesState())
    val state: StateFlow<PagesState> = mutableState.asStateFlow()

    /** Reads the list again from its start; what shows stays until the answer. */
    suspend fun refresh() = read(state.value.query)

    /** Lists the pages with [query] in their title, or all of them for a blank one. */
    suspend fun search(query: String) {
        if (query.trim() != state.value.query) read(query.trim())
    }

    private suspend fun read(query: String) {
        var turn = 0
        mutableState.update {
            turn = it.turn + 1
            it.copy(before = if (it.answered.isEmpty()) it.pages.size else it.before, query = query, ready = it.ready && query == it.query, loading = true, loadingMore = false, moreFailed = false, turn = turn)
        }
        // As many as show, so that a list someone scrolled down does not end above them.
        val result = api.list(query, cursor = null, limit = (if (query.isEmpty()) state.value.before else state.value.pages.size).coerceIn(PagesApi.PAGE, PagesApi.MOST))
        mutableState.update {
            when {
                it.turn != turn -> it
                result is Nadi2Result.Success -> it.copy(pages = result.value.items.filter { page -> page.id !in it.gone }, cursor = result.value.nextCursor, answered = query, ready = true, loading = false, error = null)
                // What was found before is no answer to other words.
                result is Nadi2Result.Failure && (!it.ready || it.pages.isEmpty()) -> it.copy(pages = emptyList(), cursor = null, answered = query, ready = true, loading = false, error = result.error)
                else -> it.copy(loading = false)
            }
        }
    }

    /** Loads the next pages, at the end of the list. */
    suspend fun loadMore() {
        val from = state.value
        if (from.cursor == null || from.loading || from.loadingMore) return
        mutableState.update { if (it.turn == from.turn) it.copy(loadingMore = true, moreFailed = false) else it }
        val result = api.list(from.query, from.cursor)
        mutableState.update {
            when {
                it.turn != from.turn -> it
                result is Nadi2Result.Success -> it.copy(pages = (it.pages + result.value.items).filter { page -> page.id !in it.gone }.distinctBy(PageSummary::id), cursor = result.value.nextCursor, loadingMore = false)
                else -> it.copy(loadingMore = false, moreFailed = true)
            }
        }
    }

    /** Puts the pages [pinned] in the sidebar first, in that order. Answers whether the list may lack one of them. */
    fun pinned(pinned: List<String>): Boolean {
        mutableState.update { s ->
            val place = pinned.withIndex().associate { (at, id) -> id to at }
            val (first, others) = s.pages.map { it.copy(pinned = it.id in place) }.partition { it.pinned }
            val pages = first.sortedBy { place[it.id] } + others.sortedByDescending { it.updatedAt }
            if (pages == s.pages) s else s.copy(pages = pages)
        }
        return state.value.query.isEmpty() && state.value.pages.count { it.pinned } < pinned.size
    }

    /** Deletes the page for everyone. One that is gone already counts as deleted. */
    suspend fun remove(pageId: String): Nadi2Result<Unit> {
        val result = api.remove(pageId)
        if (result is Nadi2Result.Success) gone(pageId)
        return result
    }

    /** Takes a page that is no longer there off the list. */
    fun gone(pageId: String) = mutableState.update { s -> s.copy(pages = s.pages.filterNot { it.id == pageId }, gone = s.gone + pageId) }
}

/** The answer to a delete of something that may be gone already. */
internal fun Nadi2Result<Unit>.orGone(): Nadi2Result<Unit> = if (this is Nadi2Result.Failure && error.isNotFound) Nadi2Result.Success(Unit) else this
