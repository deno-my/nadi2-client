package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SharedPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The pages others shared with the person, and the one of them that is open. */
@Stable
internal class SharedPagesModel(private val desk: PageDesk) {
    /** Null until read. */
    var pages: List<SharedPage>? by mutableStateOf(null)
        private set
    var failed: Boolean by mutableStateOf(false)
        private set
    var hasMore: Boolean by mutableStateOf(false)
        private set
    private var cursor: String? = null
    private var reading: Job? = null

    /** Artifacts shows this list, and not the person's own files. */
    var chosen: Boolean by mutableStateOf(false)
    val query = TextFieldState()

    /** Shows the open one, which is no part of any chat. */
    val host = PageHost { desk.readShared(it) }.also { it.meet(desk) }

    val shown: List<SharedPage>
        get() {
            val words = query.text.trim().toString()
            return pages.orEmpty().filter { words.isEmpty() || it.title.contains(words, ignoreCase = true) || it.owner?.contains(words, ignoreCase = true) == true }
        }

    /** [openFirst] where one shows beside the list, as a computer has it. */
    fun load(openFirst: Boolean) {
        reading?.cancel()
        reading = desk.scope.launch {
            when (val result = desk.reviewsIn(null).shared()) {
                is Nadi2Result.Success -> {
                    failed = false
                    pages = result.value.items
                    cursor = result.value.nextCursor
                    hasMore = cursor != null
                    if (openFirst && host.request == null) result.value.items.firstOrNull()?.let(::open)
                }
                is Nadi2Result.Failure -> failed = pages == null
            }
        }
    }

    fun loadMore() {
        val from = cursor ?: return
        if (reading?.isActive == true) return
        reading = desk.scope.launch {
            val result = desk.reviewsIn(null).shared(from)
            if (result is Nadi2Result.Success) {
                pages = (pages.orEmpty() + result.value.items).distinctBy { it.id }
                cursor = result.value.nextCursor
                hasMore = cursor != null
            }
        }
    }

    fun open(page: SharedPage) = host.open(PageRequest(page.id, page.title, null, shared = true, owner = page.owner))
}
