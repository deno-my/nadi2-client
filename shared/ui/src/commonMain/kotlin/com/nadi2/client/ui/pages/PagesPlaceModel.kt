package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PageSummary
import com.nadi2.client.data.pages.PagesState
import com.nadi2.client.data.pages.PagesStore
import com.nadi2.client.data.pages.PinnedPage
import com.nadi2.client.data.pages.SidebarPinsStore
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The pages of one Space, and the one of them that is open beside the list. */
@Stable
internal class PagesPlaceModel(private val desk: PageDesk, val spaceId: String, /** Shows the open page, apart from the one beside a chat. */ val host: PageHost, pins: PagePins?) : ViewModel() {
    private val store = PagesStore(desk.pages(spaceId))
    private val pinned: SidebarPinsStore? = pins?.of(spaceId)
    val state: StateFlow<PagesState> = store.state
    val query = TextFieldState()
    val canPin: Boolean = pinned != null
    val canShare: Boolean get() = desk.shares

    /** The page the person is asked about before it is deleted. */
    var deleting: PageSummary? by mutableStateOf(null)
        private set
    var deleteBusy: Boolean by mutableStateOf(false)
        private set
    var deleteFailed: Boolean by mutableStateOf(false)
        private set

    /** Who may open a page of the list that is not the open one. */
    var sharing: PageShareModel? by mutableStateOf(null)

    /** Whether the last pin that was not changed was one to put on. Null while there is none to tell of. */
    var pinFailed: Boolean? by mutableStateOf(null)

    /** When each page that was opened here had last changed, which tells a kept copy that is out of date. */
    private val opened = HashMap<String, String>()

    init {
        viewModelScope.launch {
            snapshotFlow { query.text.trim().toString() }.distinctUntilChanged().drop(1).collectLatest { words ->
                delay(TYPING)
                // On its own, so that typing on leaves it to the store to drop the answer.
                viewModelScope.launch { search(words) }
            }
        }
        pinned?.let { kept ->
            viewModelScope.launch {
                kept.state.filter { it.loaded }.map { it.pages }.distinctUntilChanged().collect { if (placePins()) refresh() }
            }
        }
    }

    private suspend fun search(words: String) {
        store.search(words)
        placePins()
    }

    /** Has the list say what the sidebar says now, which may be newer. Answers whether a pinned page is missing from it. */
    private fun placePins(): Boolean = pinned?.state?.value?.let { it.loaded && state.value.ready && store.pinned(it.pages.map(PinnedPage::id)) } == true

    fun refresh() {
        viewModelScope.launch {
            store.refresh()
            placePins()
        }
    }

    /** Reads the list and the pins as the place comes on screen. */
    fun start() {
        refresh()
        pinned?.let { viewModelScope.launch { it.load() } }
    }

    fun loadMore() {
        viewModelScope.launch {
            store.loadMore()
            placePins()
        }
    }

    private fun request(page: PageSummary) = PageRequest(page.id, page.title, spaceId)

    fun open(page: PageSummary) {
        val request = request(page)
        if (opened.put(page.id, page.updatedAt) != page.updatedAt) host.forget(request)
        host.open(request)
    }

    fun share(page: PageSummary) {
        if (host.request?.pageId == page.id && host.talk?.share != null) {
            host.panel = PagePanelPart.SHARE
        } else {
            sharing = desk.shareOf(page.id, page.title, spaceId, onChanged = { host.forget(request(page)) })
        }
    }

    fun setPinned(page: PageSummary, pin: Boolean) {
        val pinned = pinned ?: return
        viewModelScope.launch {
            pinFailed = null
            if (!pinned.setPinned(PinnedPage(page.id, page.title, page.botId, page.groupId), pin)) {
                pinned.dismissFailed()
                pinFailed = pin
            }
        }
    }

    fun askToDelete(page: PageSummary) {
        deleteFailed = false
        deleting = page
    }

    fun keep() {
        if (!deleteBusy) deleting = null
    }

    fun delete() {
        val page = deleting?.takeUnless { deleteBusy } ?: return
        deleteBusy = true
        deleteFailed = false
        viewModelScope.launch {
            val result = store.remove(page.id)
            deleteBusy = false
            if (result is Nadi2Result.Failure) {
                deleteFailed = true
                return@launch
            }
            deleting = null
            host.forget(request(page))
            if (host.request?.pageId == page.id) host.close()
            // The chats' own pages and the pins have lost it too.
            pinned?.load()
        }
    }

    /** The open page turned out not to be there any more. */
    fun openIsGone() {
        host.request?.let { store.gone(it.pageId) }
    }

    private companion object {
        val TYPING = 250.milliseconds
    }
}

/** The server has no such page for this person. */
internal val PageHost.gone: Boolean get() = ((page as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status.let { it == 404 || it == 403 }

/** The pages of the Space [spaceId]; null until the server has said that it has them. */
@Composable
internal fun pagesPlace(spaceId: String?): PagesPlaceModel? {
    val window = LocalPageHost.current ?: return null
    val desk = window.desk ?: return null
    if (spaceId == null) return null
    val pins = window.pins
    return viewModel(key = "pages-$spaceId-${pins != null}") {
        PagesPlaceModel(desk, spaceId, window.another().also { it.meet(desk); it.pins = pins }, pins)
    }
}
