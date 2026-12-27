package com.nadi2.client.data.boards

/** Why the columns cannot be saved as they are. */
enum class ColumnProblem { NO_NAME, NO_CHOICES, NO_CHOICE_NAME, NO_LINKED_BOARD }

/**
 * The columns of a board while the person changes them. [before] is how they were when it began,
 * against which the board is read again before saving. The column that names the items stays first
 * and stays text. A column keeps its id through every change, so the items keep their values.
 */
data class ColumnsDraft(val before: List<BoardColumn>, val nameId: String?, val columns: List<BoardColumn>) {
    val changed: Boolean get() = columns != before

    val canAdd: Boolean get() = columns.size < MAX_COLUMNS

    fun isName(id: String): Boolean = id == nameId

    fun add(name: String, type: ColumnType = ColumnType.TEXT): ColumnsDraft {
        if (!canAdd) return this
        val taken = columns.map { it.id } + before.map { it.id }
        return copy(columns = columns + BoardColumn(freshId(name.ifBlank { "column" }, taken), name.take(MAX_NAME), type, choices = emptyList<BoardChoice>().takeIf { type.hasChoices }))
    }

    fun rename(id: String, name: String) = change(id) { it.copy(name = name.take(MAX_NAME)) }

    fun retype(id: String, type: ColumnType) = if (isName(id)) this else change(id) {
        it.copy(
            typeName = type.wire,
            choices = if (type.hasChoices) it.choices.orEmpty() else null,
            linkedBoardId = it.linkedBoardId.takeIf { type == ColumnType.LINKED },
        )
    }

    fun linkTo(id: String, boardId: String) = change(id) { it.copy(linkedBoardId = boardId) }

    fun remove(id: String) = if (isName(id)) this else copy(columns = columns.filterNot { it.id == id })

    /** Puts the column [id] at [to]. Nothing goes before the one that names the items. */
    fun move(id: String, to: Int): ColumnsDraft {
        val column = columns.firstOrNull { it.id == id }?.takeUnless { isName(id) } ?: return this
        val others = columns - column
        val first = if (others.firstOrNull()?.let { isName(it.id) } == true) 1 else 0
        val at = to.coerceIn(first, others.size)
        return copy(columns = others.take(at) + column + others.drop(at))
    }

    fun addChoice(id: String, label: String) = change(id) { column ->
        val choices = column.choices.orEmpty()
        if (choices.size >= MAX_CHOICES) return@change column
        // The id of a choice that was taken away is not used again: items may still have it.
        val taken = choices.map { it.id } + before.firstOrNull { it.id == id }?.choices.orEmpty().map { it.id }
        column.copy(choices = choices + BoardChoice(freshId(label.ifBlank { "choice" }, taken), label.take(MAX_NAME)))
    }

    fun renameChoice(id: String, choiceId: String, label: String) = change(id) { column ->
        column.copy(choices = column.choices.orEmpty().map { if (it.id == choiceId) it.copy(label = label.take(MAX_NAME)) else it })
    }

    fun removeChoice(id: String, choiceId: String) = change(id) { column -> column.copy(choices = column.choices.orEmpty().filterNot { it.id == choiceId }) }

    fun moveChoice(id: String, choiceId: String, to: Int) = change(id) { column ->
        val choice = column.choices.orEmpty().firstOrNull { it.id == choiceId } ?: return@change column
        val others = column.choices.orEmpty() - choice
        val at = to.coerceIn(0, others.size)
        column.copy(choices = others.take(at) + choice + others.drop(at))
    }

    /** What is missing in the column [id] before it can be saved. */
    fun problem(id: String): ColumnProblem? {
        val column = columns.firstOrNull { it.id == id } ?: return null
        return when {
            column.name.isBlank() -> ColumnProblem.NO_NAME
            column.choices.orEmpty().any { it.label.isBlank() } -> ColumnProblem.NO_CHOICE_NAME
            column.type == ColumnType.CHOICE && column.choices.isNullOrEmpty() -> ColumnProblem.NO_CHOICES
            column.type == ColumnType.LINKED && column.linkedBoardId == null && before.none { it == column } -> ColumnProblem.NO_LINKED_BOARD
            else -> null
        }
    }

    val ready: Boolean get() = columns.isNotEmpty() && columns.none { problem(it.id) != null }

    /** The columns as they are sent: names without the spaces around them. */
    fun toSave(): List<BoardColumn> = columns.map { column ->
        column.copy(name = column.name.trim(), choices = column.choices?.map { it.copy(label = it.label.trim()) })
    }

    private fun change(id: String, with: (BoardColumn) -> BoardColumn) = copy(columns = columns.map { if (it.id == id) with(it) else it })

    companion object {
        /** The most the server takes. */
        const val MAX_COLUMNS = 60
        const val MAX_CHOICES = 50
        const val MAX_NAME = 80

        fun of(board: Board): ColumnsDraft {
            val name = board.nameColumn
            return ColumnsDraft(board.columns, name?.id, listOfNotNull(name) + board.columns.filter { it != name })
        }

        /** An id like `next_step` for [name] that is not among [taken]. */
        internal fun freshId(name: String, taken: Collection<String>): String {
            val words = name.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }.joinToString("").split('_').filter { it.isNotEmpty() }.joinToString("_")
            val base = words.take(60).trim('_').ifEmpty { "column" }
            // Names of the item's own calendar dates, which the server does not take as a column's.
            val held = taken + setOf("startsAt", "endsAt", "allDay")
            return if (base !in held) base else generateSequence(2) { it + 1 }.map { "${base}_$it" }.first { it !in held }
        }
    }
}
