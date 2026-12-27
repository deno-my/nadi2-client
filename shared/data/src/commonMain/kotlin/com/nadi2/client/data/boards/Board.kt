package com.nadi2.client.data.boards

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** What a column can hold. [wire] is the server's name for it. */
enum class ColumnType(val wire: String) {
    TEXT("text"),
    NUMBER("number"),
    CHOICE("select"),
    CHOICES("multi_select"),
    YES_NO("boolean"),
    DATE("date"),
    LINK("url"),
    EMAIL("email"),
    PHONE("phone"),

    /** Items of another board. */
    LINKED("relation"),
    ;

    val hasChoices: Boolean get() = this == CHOICE || this == CHOICES
}

/** One of the values a choice column can have. */
@Serializable
data class BoardChoice(val id: String, val label: String, val color: String? = null)

/** A column of a board. Items keep their values by its [id], so a new name keeps them. */
@Serializable
data class BoardColumn(
    val id: String,
    val name: String,
    @SerialName("type") val typeName: String,
    val required: Boolean? = null,
    val primary: Boolean? = null,
    @SerialName("options") val choices: List<BoardChoice>? = null,
    @SerialName("targetCollectionId") val linkedBoardId: String? = null,
) {
    constructor(id: String, name: String, type: ColumnType, choices: List<BoardChoice>? = null, required: Boolean? = null, primary: Boolean? = null, linkedBoardId: String? = null) :
        this(id, name, type.wire, required, primary, choices, linkedBoardId)

    /** Null for a kind this app does not know, whose values are only read. */
    val type: ColumnType? get() = ColumnType.entries.firstOrNull { it.wire == typeName }

    /** The choice an item's [value] names: by its id, or by its label as a bot may have written it. */
    fun choice(value: String): BoardChoice? =
        choices.orEmpty().firstOrNull { it.id == value } ?: choices.orEmpty().firstOrNull { it.label.equals(value.trim(), ignoreCase = true) }
}

/** A view as the server keeps it for everyone, such as which column a Kanban goes by. */
@Serializable
data class SavedView(val id: String, val name: String = "", val type: String = "", @SerialName("groupByFieldId") val groupBy: String? = null)

/** A board of a Space, with its columns. */
@Serializable
data class Board(
    val id: String,
    val name: String,
    val spaceId: String? = null,
    val icon: String? = null,
    val iconColor: String? = null,
    val createdByBotId: String? = null,
    val createdByUserId: String? = null,
    /** The one person who sees it; null where the whole Space does. */
    val memberUserId: String? = null,
    val kind: String? = null,
    @SerialName("fields") val columns: List<BoardColumn> = emptyList(),
    val views: List<SavedView> = emptyList(),
    val archivedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    @SerialName("recordCount") val count: Int? = null,
    val pinned: Boolean? = null,
) {
    /** The column that names an item. */
    val nameColumn: BoardColumn?
        get() = columns.firstOrNull { it.primary == true }
            ?: columns.firstOrNull { it.id == "title" || it.id == "name" }
            ?: columns.firstOrNull { it.type == ColumnType.TEXT }

    /** The column a Kanban goes by: the one saved for it, or else the first with choices. */
    val statusColumn: BoardColumn?
        get() {
            val saved = views.firstOrNull { it.type == "board" }?.groupBy
            return columns.firstOrNull { it.id == saved && it.type == ColumnType.CHOICE } ?: columns.firstOrNull { it.type == ColumnType.CHOICE }
        }

    /** The column the calendar goes by. */
    val dateColumn: BoardColumn? get() = columns.firstOrNull { it.type == ColumnType.DATE }

    /** The Space's own calendar, which the server does not let go. */
    val isCalendar: Boolean get() = kind == "calendar"

    fun column(id: String): BoardColumn? = columns.firstOrNull { it.id == id }
}

/** An item another one is linked with, in [columnId] of the one that links. */
@Serializable
data class ItemLink(
    @SerialName("fieldId") val columnId: String,
    val direction: String = OUTGOING,
    @SerialName("recordId") val itemId: String,
    @SerialName("collectionId") val boardId: String,
    @SerialName("collectionName") val boardName: String = "",
    val title: String = "",
) {
    /** The item itself links to this one, rather than the other way round. */
    val outgoing: Boolean get() = direction == OUTGOING

    companion object {
        const val OUTGOING = "outgoing"
        const val INCOMING = "incoming"
    }
}

/** What an item can be found by besides its id, such as an email address. The server lets only one item of a board have it. */
@Serializable
data class ItemKey(val kind: String, val value: String) {
    companion object {
        /** Where the item came from: here the id the app gave it before the server did. */
        const val SOURCE = "source"
    }
}

/** An item of a board. [values] go by column id. */
@Serializable
data class BoardItem(
    val id: String,
    @SerialName("collectionId") val boardId: String,
    val values: JsonObject = JsonObject(emptyMap()),
    /** The day or time it has on the Space's calendar. */
    val startsAt: String? = null,
    val endsAt: String? = null,
    val allDay: Boolean = false,
    @SerialName("relations") val links: List<ItemLink>? = null,
    val keys: List<ItemKey> = emptyList(),
    val createdByBotId: String? = null,
    val createdByUserId: String? = null,
    val archivedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)
