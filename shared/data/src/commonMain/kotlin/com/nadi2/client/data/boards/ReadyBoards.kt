package com.nadi2.client.data.boards

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The boards that come with their columns made. */
enum class ReadyBoard { TASKS, CUSTOMERS, EXPENSES, CONTENT_PLAN }

/** The words of the columns and choices of a new board, in the app's language when it is made. */
interface ReadyWords {
    fun board(board: ReadyBoard): String

    fun column(id: String): String

    fun choice(id: String): String
}

/** A board to make: what `POST /collections` takes. */
data class NewBoard(val name: String, val icon: String, val columns: List<BoardColumn>, val opensOnKanban: Boolean) {
    /** The views the server would make itself, with the Kanban first where the board is about a status. */
    internal fun views(): JsonArray {
        fun view(id: String, name: String, type: String, groupBy: String? = null) =
            JsonObject(listOfNotNull("id" to id, "name" to name, "type" to type, groupBy?.let { "groupByFieldId" to it }).associate { (key, value) -> key to JsonPrimitive(value) })
        val status = columns.firstOrNull { it.type == ColumnType.CHOICE }
        val kanban = status?.let { view("board", "Board", "board", it.id) }
        val others = listOfNotNull(view("table", "Table", "table"), view("list", "List", "list"), columns.firstOrNull { it.type == ColumnType.DATE }?.let { view("calendar", "Calendar", "calendar") })
        return JsonArray(if (opensOnKanban) listOfNotNull(kanban) + others else others + listOfNotNull(kanban))
    }
}

/** The ready-made [board] in [words]. */
fun newBoard(board: ReadyBoard, words: ReadyWords): NewBoard {
    fun name(id: String) = BoardColumn(id, words.column(id), ColumnType.TEXT, required = true, primary = true)
    fun column(id: String, type: ColumnType) = BoardColumn(id, words.column(id), type)
    fun choices(id: String, vararg choices: Pair<String, String?>) = BoardColumn(id, words.column(id), ColumnType.CHOICE, choices = choices.map { (choice, color) -> BoardChoice(choice, words.choice(choice), color) })
    val (icon, columns) = when (board) {
        ReadyBoard.TASKS -> "list-checks" to listOf(
            name("task"), choices("status", "to_do" to "gray", "doing" to "blue", "done" to "green"),
            column("due", ColumnType.DATE), choices("priority", "low" to "gray", "medium" to "blue", "high" to "orange"), column("notes", ColumnType.TEXT),
        )
        ReadyBoard.CUSTOMERS -> "users" to listOf(
            name("customer"), choices("status", "lead" to "blue", "talking" to "orange", "won" to "green", "lost" to "gray"),
            column("phone", ColumnType.PHONE), column("email", ColumnType.EMAIL), column("follow_up", ColumnType.DATE), column("value", ColumnType.NUMBER), column("notes", ColumnType.TEXT),
        )
        ReadyBoard.EXPENSES -> "receipt" to listOf(
            name("expense"), choices("category", "travel" to null, "meals" to null, "supplies" to null, "software" to null, "other" to null),
            column("amount", ColumnType.NUMBER), column("date", ColumnType.DATE), column("receipt", ColumnType.YES_NO), column("notes", ColumnType.TEXT),
        )
        ReadyBoard.CONTENT_PLAN -> "megaphone" to listOf(
            name("title"), choices("status", "idea" to "gray", "writing" to "blue", "scheduled" to "orange", "published" to "green"),
            column("publish", ColumnType.DATE), choices("channel", "website" to null, "email" to null, "social" to null), column("link", ColumnType.LINK), column("notes", ColumnType.TEXT),
        )
    }
    return NewBoard(words.board(board), icon, columns, opensOnKanban = board != ReadyBoard.EXPENSES)
}

/** A board called [name] with a name and a status, to add to. */
fun blankBoard(name: String, words: ReadyWords) = NewBoard(
    name.trim(), "square-kanban",
    listOf(
        BoardColumn("title", words.column("name"), ColumnType.TEXT, required = true, primary = true),
        BoardColumn("status", words.column("status"), ColumnType.CHOICE, choices = listOf("to_do" to "gray", "doing" to "blue", "done" to "green").map { (id, color) -> BoardChoice(id, words.choice(id), color) }),
        BoardColumn("notes", words.column("notes"), ColumnType.TEXT),
    ),
    opensOnKanban = true,
)
