package com.nadi2.client.data.boards

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class BoardPin(val collectionId: String? = null)

/** What to change of an item: only the columns in [values], where null empties one. */
data class ItemChange(
    val values: JsonObject = JsonObject(emptyMap()),
    /** Its place on the Space's calendar; null leaves it. */
    val dates: CalendarDates? = null,
    /** All the items it links to, for each column named here. */
    val links: Map<String, List<ItemLink>> = emptyMap(),
) {
    /** This change and then [next]. */
    fun then(next: ItemChange) = ItemChange(JsonObject(values + next.values), next.dates ?: dates, links + next.links)

    /** [item] as it is after the change. */
    fun on(item: BoardItem): BoardItem {
        val others = item.links.orEmpty().filterNot { it.outgoing && it.columnId in links }
        return item.copy(
            values = JsonObject((item.values + values).filterValues { it != JsonNull }),
            startsAt = if (dates != null) dates.startsAt else item.startsAt,
            endsAt = if (dates != null) dates.endsAt else item.endsAt,
            allDay = dates?.allDay ?: item.allDay,
            links = if (links.isEmpty()) item.links else others + links.values.flatten(),
        )
    }

    internal fun body(itemId: String?, key: ItemKey? = null): JsonObject = buildJsonObject {
        itemId?.let { put("recordId", it) }
        put("values", values)
        dates?.let {
            put("startsAt", it.startsAt?.let(::JsonPrimitive) ?: JsonNull)
            put("endsAt", it.endsAt?.let(::JsonPrimitive) ?: JsonNull)
            put("allDay", it.allDay)
        }
        if (links.isNotEmpty()) put("relations", JsonObject(links.mapValues { (_, items) -> JsonArray(items.map { JsonPrimitive(it.itemId) }) }))
        key?.let { put("keys", Nadi2Json.encodeToJsonElement(ListSerializer(ItemKey.serializer()), listOf(it))) }
    }
}

/** The boards of a Space on the App API, which calls them collections and their items records. */
class BoardsApi(private val transport: AppApiTransport) {
    suspend fun list(): Nadi2Result<List<Board>> = transport.get("/collections", emptyList(), ListSerializer(Board.serializer()))

    suspend fun get(boardId: String): Nadi2Result<Board> = transport.get(path(boardId), emptyList(), Board.serializer())

    suspend fun create(board: NewBoard): Nadi2Result<Board> = post("/collections", Board.serializer()) {
        put("name", board.name)
        put("icon", board.icon)
        put("fields", board.columns.json())
        put("views", board.views())
    }

    suspend fun rename(boardId: String, name: String): Nadi2Result<Board> = post(path(boardId), Board.serializer()) { put("name", name) }

    suspend fun saveColumns(boardId: String, columns: List<BoardColumn>): Nadi2Result<Board> = post(path(boardId), Board.serializer()) { put("fields", columns.json()) }

    /** Puts the board away with its items. The server keeps them, and takes its pin off. */
    suspend fun archive(boardId: String): Nadi2Result<Unit> = post("${path(boardId)}/archive", JsonElement.serializer()) { put("archived", true) }.map { }

    /** The newest [limit] items, the last changed first. */
    suspend fun items(boardId: String, limit: Int = MAX_ITEMS): Nadi2Result<List<BoardItem>> =
        transport.get("${path(boardId)}/records", listOf("limit" to limit.toString()), ListSerializer(BoardItem.serializer()))

    /** Changes the item [itemId], or makes one where that is null: with a [key] only one, however often it is sent. */
    suspend fun save(boardId: String, itemId: String?, change: ItemChange, key: ItemKey? = null): Nadi2Result<BoardItem> =
        transport.send("POST", "${path(boardId)}/records", emptyList(), change.body(itemId, key), JsonObject.serializer(), BoardItem.serializer())

    suspend fun archiveItem(boardId: String, itemId: String): Nadi2Result<Unit> =
        post("${path(boardId)}/records/${itemId.encodeURLPathPart()}/archive", JsonElement.serializer()) { put("archived", true) }.map { }

    /** What the item links to, and what links to it. */
    suspend fun links(boardId: String, itemId: String): Nadi2Result<List<ItemLink>> =
        transport.get("${path(boardId)}/records/${itemId.encodeURLPathPart()}/relations", emptyList(), ListSerializer(ItemLink.serializer()))

    /** The ids of the pinned boards, in the order the person put them. */
    suspend fun pinned(): Nadi2Result<List<String>> =
        transport.get("/sidebar-pins", listOf("includeCollections" to "true"), ListSerializer(BoardPin.serializer())).map { pins -> pins.mapNotNull { it.collectionId } }

    suspend fun setPinned(boardId: String, pinned: Boolean): Nadi2Result<Unit> =
        post(if (pinned) "/sidebar-pins" else "/sidebar-pins/remove", JsonElement.serializer()) { put("collectionId", boardId) }.map { }

    private fun path(boardId: String) = "/collections/${boardId.encodeURLPathPart()}"

    private fun List<BoardColumn>.json(): JsonElement = Nadi2Json.encodeToJsonElement(ListSerializer(BoardColumn.serializer()), this)

    private suspend fun <T> post(path: String, answer: DeserializationStrategy<T>, body: JsonObjectBuilder.() -> Unit): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), buildJsonObject(body), JsonObject.serializer(), answer)

    companion object {
        /** The most items the server gives of a board. */
        const val MAX_ITEMS = 500
    }
}
