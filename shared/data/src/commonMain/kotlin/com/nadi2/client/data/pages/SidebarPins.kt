package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.offline.KeptValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The page a pin keeps, with the chat it was made in. */
@Serializable
data class PinnedPage(val id: String, val title: String = "", val botId: String? = null, val groupId: String? = null)

/** One thing kept over the chats. [page] is null for a kind this app does not show, or a page that is gone. */
@Serializable
data class SidebarPin(val id: String, val pageId: String? = null, val page: PinnedPage? = null)

/** The pages a person keeps over the chats of a Space. */
class SidebarPinsApi(private val transport: AppApiTransport) {
    suspend fun list(): Nadi2Result<List<SidebarPin>> = transport.get("/sidebar-pins", emptyList(), ListSerializer(SidebarPin.serializer()))

    suspend fun pin(pageId: String): Nadi2Result<Unit> = send("/sidebar-pins", pageId)

    suspend fun unpin(pageId: String): Nadi2Result<Unit> = send("/sidebar-pins/remove", pageId)

    private suspend fun send(path: String, pageId: String): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), JsonObject(mapOf("pageId" to JsonPrimitive(pageId))), JsonObject.serializer(), JsonElement.serializer()).map { }
}

data class SidebarPinsState(
    /** In the order the person put them. */
    val pages: List<PinnedPage> = emptyList(),
    val loaded: Boolean = false,
    /** The last change that did not go through, until the next one. */
    val failed: Failed? = null,
) {
    data class Failed(val pinning: Boolean, val error: Nadi2Error)

    fun isPinned(pageId: String): Boolean = pages.any { it.id == pageId }
}

/** The pinned pages of one Space. A change shows at once and is put back when the server refuses it. */
class SidebarPinsStore(private val api: SidebarPinsApi, private val kept: KeptValue? = null) {
    private val mutableState = MutableStateFlow(SidebarPinsState())
    val state: StateFlow<SidebarPinsState> = mutableState.asStateFlow()

    /** Changes and reads go one after the other, so an old answer never undoes a change. */
    private val lock = Mutex()

    /** Reads the pins again. A list that cannot be read keeps what it showed. */
    suspend fun load() = lock.withLock { read() }

    /** Shows the pins the device keeps until the server has given them. */
    suspend fun showKept() {
        val pages = kept?.read(ListSerializer(PinnedPage.serializer())) ?: return
        mutableState.update { if (it.loaded) it else it.copy(pages = pages) }
    }

    private suspend fun read() {
        val read = api.list()
        if (read !is Nadi2Result.Success) return
        mutableState.update { s -> s.copy(pages = read.value.mapNotNull { it.page }, loaded = true) }
        kept?.keep(ListSerializer(PinnedPage.serializer()), state.value.pages)
    }

    /** Pins [page] or takes it off. Returns whether the server did. */
    suspend fun setPinned(page: PinnedPage, pinned: Boolean): Boolean = lock.withLock {
        val before = state.value.pages
        mutableState.update { s ->
            val others = s.pages.filter { it.id != page.id }
            s.copy(pages = if (pinned) others + page else others, failed = null)
        }
        when (val sent = if (pinned) api.pin(page.id) else api.unpin(page.id)) {
            is Nadi2Result.Success -> {
                read()
                true
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(pages = before, failed = SidebarPinsState.Failed(pinned, sent.error)) }
                false
            }
        }
    }

    fun dismissFailed() = mutableState.update { it.copy(failed = null) }
}
