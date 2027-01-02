package com.nadi2.client.ui.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AffiliatePage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What is read of a list so far. [items] is null before the first part came. */
data class ListState<T>(val items: List<T>? = null, val next: String? = null, val loading: Boolean = false, val error: Nadi2Error? = null) {
    /** How many there are, known only once the whole list is read. The server gives no totals. */
    val count: Int? get() = items?.size?.takeIf { next == null }
}

/** A list the server gives in parts, newest first. */
class PagedList<T>(private val scope: CoroutineScope, private val idOf: (T) -> String, private val read: suspend (cursor: String?) -> Nadi2Result<AffiliatePage<T>>) {
    private val mutableState = MutableStateFlow(ListState<T>())
    val state: StateFlow<ListState<T>> = mutableState.asStateFlow()
    private var job: Job? = null
    private var asked: String? = null

    /** Reads the list from its start again. What is shown stays until then. */
    fun load() = ask(null)

    /** Reads the next part. */
    fun more() {
        val now = state.value
        if (!now.loading && now.next != null) ask(now.next)
    }

    /** Asks again for the part that failed. */
    fun retry() = ask(asked)

    private fun ask(cursor: String?) {
        asked = cursor
        job?.cancel()
        mutableState.update { it.copy(loading = true, error = null) }
        job = scope.launch {
            val answer = read(cursor)
            mutableState.update { now ->
                when (answer) {
                    is Nadi2Result.Failure -> now.copy(loading = false, error = answer.error)
                    // One that moved into the next part since is not shown twice.
                    is Nadi2Result.Success -> ListState((if (cursor == null) emptyList() else now.items.orEmpty()).plus(answer.value.items).distinctBy(idOf), answer.value.nextCursor)
                }
            }
        }
    }
}
