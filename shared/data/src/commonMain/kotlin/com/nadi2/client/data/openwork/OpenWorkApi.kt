package com.nadi2.client.data.openwork

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ScratchpadCreateRequest
import com.nadi2.client.api.app.ScratchpadCreateResponse
import com.nadi2.client.api.app.ScratchpadListResponse
import com.nadi2.client.api.app.ScratchpadUpdateRequest
import com.nadi2.client.api.app.ScratchpadUpdateResponse
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map

enum class ItemStatus(val wire: String) {
    OPEN("open"),
    PARKED("parked"),
    DONE("done"),
    ;

    companion object {
        fun of(wire: String): ItemStatus = entries.firstOrNull { it.wire == wire } ?: OPEN
    }
}

/** One item of a bot's open work: something it (or a person) took on that needs more than one step. */
data class OpenWorkItem(
    val id: String,
    val botId: String,
    val title: String,
    val notes: String,
    val status: ItemStatus,
    val createdAt: String,
    val updatedAt: String,
)

/** A bot's open work as the server answers it, and whether this person may tick, change or remove items. */
data class OpenWorkList(val items: List<OpenWorkItem>, val canEdit: Boolean)

/** A bot's open work (the scratchpad) on the App API. */
class OpenWorkApi(private val api: Nadi2AppApi) {
    constructor(transport: AppApiTransport) : this(Nadi2AppApi(transport))

    /** Open and parked items, newest first. */
    suspend fun list(botId: String): Nadi2Result<OpenWorkList> =
        api.scratchpadList(botId).map { answer -> OpenWorkList(answer.items.map { it.item() }, answer.canEdit) }

    suspend fun create(botId: String, title: String, notes: String = "", status: ItemStatus = ItemStatus.OPEN): Nadi2Result<OpenWorkItem> =
        api.scratchpadCreate(
            ScratchpadCreateRequest(title = title, notes = notes.ifEmpty { null }, status = status.wire.takeIf { status != ItemStatus.OPEN }),
            botId,
        ).map { it.item() }

    /** Changes only the fields given. */
    suspend fun update(itemId: String, title: String? = null, notes: String? = null, status: ItemStatus? = null): Nadi2Result<OpenWorkItem> =
        api.scratchpadUpdate(ScratchpadUpdateRequest(title = title, notes = notes, status = status?.wire), itemId).map { it.item() }

    suspend fun remove(itemId: String): Nadi2Result<Unit> = api.scratchpadRemove(itemId).map { }

    companion object {
        const val TITLE_MAX = 200
        const val NOTES_MAX = 4000
    }
}

private fun ScratchpadListResponse.ItemsItem.item() = OpenWorkItem(id, botId, title, notes, ItemStatus.of(status), createdAt, updatedAt)

private fun ScratchpadCreateResponse.item() = OpenWorkItem(id, botId, title, notes, ItemStatus.of(status), createdAt, updatedAt)

private fun ScratchpadUpdateResponse.item() = OpenWorkItem(id, botId, title, notes, ItemStatus.of(status), createdAt, updatedAt)
