package com.nadi2.client.data.openwork

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OpenWorkState(
    /** Open items, newest first, then the parked ones. */
    val items: List<OpenWorkItem> = emptyList(),
    /** False when this person may add items but not tick, change or remove them. */
    val canEdit: Boolean = true,
    /** True once the server has answered. */
    val loaded: Boolean = false,
    /** Why the list could not be read, while it shows nothing. */
    val error: String? = null,
    /** Why the last change did not work, until it is dismissed. */
    val notice: String? = null,
    /** The last tick or remove, which Undo takes back. */
    val undo: UndoOffer? = null,
)

/** An item just marked done or removed, as it was before. [serial] tells one offer from the next. */
data class UndoOffer(val kind: Kind, val item: OpenWorkItem, val serial: Long) {
    enum class Kind { DONE, REMOVED }
}

/** What adding or saving an item came to. */
sealed interface OpenWorkResult {
    data class Saved(val item: OpenWorkItem) : OpenWorkResult

    /** The server said no, in a sentence to show. */
    data class Refused(val message: String) : OpenWorkResult
}

/**
 * One bot's open work. The list is read on open, on return to the app and when a run ends. A tick,
 * a status change or a remove shows at once and goes back, with the server's reason, when the
 * server refuses it. Done and removed items can be brought back with Undo.
 */
class OpenWorkStore(val api: OpenWorkApi, val botId: String) {
    private val mutableState = MutableStateFlow(OpenWorkState())
    val state: StateFlow<OpenWorkState> = mutableState.asStateFlow()

    /** Items marked done or removed whose request is still on its way: a refresh keeps them out. */
    private val leaving = HashSet<String>()

    /** Status changes still on their way: a refresh shows them as pressed. */
    private val wanted = HashMap<String, ItemStatus>()

    private var serial = 0L

    fun item(id: String): OpenWorkItem? = state.value.items.firstOrNull { it.id == id }

    suspend fun refresh() {
        when (val result = api.list(botId)) {
            is Nadi2Result.Success -> {
                val fresh = result.value.items.filterNot { it.id in leaving }.map { item -> wanted[item.id]?.let { item.copy(status = it) } ?: item }
                mutableState.update { it.copy(items = ordered(fresh), canEdit = result.value.canEdit, loaded = true, error = null) }
            }
            // A server without open work for the app never loads, so the profile shows no section.
            is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.items.isEmpty()) result.error.said else null) }
        }
    }

    /** Marks an item done, parked or open again. Returns whether the server took it. */
    suspend fun setStatus(id: String, status: ItemStatus): Boolean {
        val before = item(id) ?: return false
        if (before.status == status) return true
        val place = state.value.items.indexOf(before)
        if (status == ItemStatus.DONE) {
            leaving += id
            mutableState.update { s -> s.copy(items = s.items - before, undo = UndoOffer(UndoOffer.Kind.DONE, before, ++serial)) }
        } else {
            wanted[id] = status
            replace(id) { it.copy(status = status) }
        }
        val result = api.update(id, status = status)
        leaving -= id
        if (wanted[id] == status) wanted.remove(id)
        return when (result) {
            is Nadi2Result.Success -> {
                if (status != ItemStatus.DONE) replace(id) { result.value }
                true
            }
            is Nadi2Result.Failure -> {
                mutableState.update { s ->
                    s.copy(
                        items = ordered(s.items.filterNot { it.id == id }.insertAt(place, before)),
                        undo = s.undo?.takeUnless { it.item.id == id },
                        notice = result.error.said,
                    )
                }
                false
            }
        }
    }

    /** Removes an item; Undo adds it back as a new one. */
    suspend fun remove(id: String): Boolean {
        val before = item(id) ?: return false
        val place = state.value.items.indexOf(before)
        leaving += id
        mutableState.update { s -> s.copy(items = s.items - before, undo = UndoOffer(UndoOffer.Kind.REMOVED, before, ++serial)) }
        val result = api.remove(id)
        leaving -= id
        return when (result) {
            is Nadi2Result.Success -> true
            is Nadi2Result.Failure -> {
                mutableState.update { s ->
                    s.copy(
                        items = ordered(s.items.insertAt(place, before)),
                        undo = s.undo?.takeUnless { it.item.id == id },
                        notice = result.error.said,
                    )
                }
                false
            }
        }
    }

    /**
     * Takes back [offer]: a done item is open again, and a removed one is added back, with a new id
     * the server gives it.
     */
    suspend fun undo(offer: UndoOffer): Boolean {
        mutableState.update { s -> s.copy(undo = s.undo?.takeUnless { it.serial == offer.serial }) }
        val item = offer.item
        return when (offer.kind) {
            UndoOffer.Kind.DONE -> {
                wanted[item.id] = ItemStatus.OPEN
                mutableState.update { s -> s.copy(items = ordered(listOf(item.copy(status = ItemStatus.OPEN)) + s.items.filterNot { it.id == item.id })) }
                val result = api.update(item.id, status = ItemStatus.OPEN)
                if (wanted[item.id] == ItemStatus.OPEN) wanted.remove(item.id)
                when (result) {
                    is Nadi2Result.Success -> {
                        replace(item.id) { result.value }
                        true
                    }
                    is Nadi2Result.Failure -> {
                        mutableState.update { s -> s.copy(items = s.items.filterNot { it.id == item.id }, notice = result.error.said) }
                        false
                    }
                }
            }
            UndoOffer.Kind.REMOVED -> when (val result = api.create(botId, item.title, item.notes, item.status)) {
                is Nadi2Result.Success -> {
                    mutableState.update { s -> s.copy(items = ordered(listOf(result.value) + s.items)) }
                    true
                }
                is Nadi2Result.Failure -> {
                    mutableState.update { it.copy(notice = result.error.said) }
                    false
                }
            }
        }
    }

    /**
     * Adds an item, newest first. A 409 means the bot's chat changed between shared and private
     * meanwhile: the list is read again and the server's sentence comes back to show.
     */
    suspend fun add(title: String, notes: String = ""): OpenWorkResult {
        return when (val result = api.create(botId, title.trim(), notes.trim())) {
            is Nadi2Result.Success -> {
                mutableState.update { s -> s.copy(items = ordered(listOf(result.value) + s.items)) }
                OpenWorkResult.Saved(result.value)
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                if (error is Nadi2Error.Http && error.status == 409) refresh()
                OpenWorkResult.Refused(error.said)
            }
        }
    }

    /** Saves the changes to [original] (as it was opened); only the fields that differ are sent. */
    suspend fun save(original: OpenWorkItem, title: String, notes: String, status: ItemStatus): OpenWorkResult {
        val newTitle = title.trim().takeIf { it != original.title }
        val newNotes = notes.trim().takeIf { it != original.notes }
        val newStatus = status.takeIf { it != original.status }
        if (newTitle == null && newNotes == null && newStatus == null) return OpenWorkResult.Saved(original)
        return when (val result = api.update(original.id, newTitle, newNotes, newStatus)) {
            is Nadi2Result.Success -> {
                val saved = result.value
                mutableState.update { s ->
                    if (saved.status == ItemStatus.DONE) {
                        s.copy(items = s.items.filterNot { it.id == saved.id }, undo = UndoOffer(UndoOffer.Kind.DONE, original, ++serial))
                    } else {
                        s.copy(items = ordered(s.items.map { if (it.id == saved.id) saved else it }))
                    }
                }
                OpenWorkResult.Saved(saved)
            }
            is Nadi2Result.Failure -> OpenWorkResult.Refused(result.error.said)
        }
    }

    /** Lets go of the Undo offer [serial], once its toast has gone. */
    fun dismissUndo(serial: Long) = mutableState.update { s -> s.copy(undo = s.undo?.takeUnless { it.serial == serial }) }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    fun showNotice(text: String) = mutableState.update { it.copy(notice = text) }

    private fun replace(id: String, change: (OpenWorkItem) -> OpenWorkItem) =
        mutableState.update { s -> s.copy(items = ordered(s.items.map { if (it.id == id) change(it) else it })) }

    companion object {
        /** How many items the bot profile shows before "Show more". */
        const val PREVIEW = 3

        /** Open items first, in their order, then the parked ones; done items leave the list. */
        fun ordered(items: List<OpenWorkItem>): List<OpenWorkItem> =
            items.filter { it.status == ItemStatus.OPEN } + items.filter { it.status == ItemStatus.PARKED }

        /** The rows the profile shows: the first open ones, with parked ones only when there is room. */
        fun preview(items: List<OpenWorkItem>): List<OpenWorkItem> = ordered(items).take(PREVIEW)

        private fun <T> List<T>.insertAt(index: Int, element: T): List<T> =
            toMutableList().apply { add(index.coerceIn(0, size), element) }
    }
}
