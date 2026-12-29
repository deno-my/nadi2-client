package com.nadi2.client.computer.live

import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import kotlinx.serialization.json.Json

/** A window's controls as the server reads them. [complete] is false when something of the window is not in it. */
data class LiveRows(val text: String, val complete: Boolean) {
    companion object {
        /** What the server takes at most. */
        private const val MAX_ROWS = 400
        private const val MAX_CHARS = 40_000

        /** The roles whose value the server expects before the name. */
        private val FIELDS = setOf("AXComboBox", "AXTextField", "AXSearchField", "AXCheckBox")
        private val BRACKETS = Regex("[()\\[\\]]")

        /** Also what ends a line for the server's reader, and what is not to be seen at all. */
        private val SPACES = Regex("[\\s\\p{Z}\\p{Cc}\\p{Cf}]+")

        /**
         * One row for each control, numbered by its place in [tree]: `- [3] AXTextField = "value" (Name) [focused]`.
         * Only for Live Assist: bots that use this computer get other rows. The server finds the name again to check
         * a click, so what is not a name is never where it looks for one.
         */
        fun of(tree: UiTree.Full): LiveRows {
            val text = StringBuilder()
            var complete = !tree.truncated && tree.controls.size <= MAX_ROWS
            for ((number, control) in tree.controls.take(MAX_ROWS).withIndex()) {
                val row = "- [$number] ${row(control)}"
                if (text.length + row.length + 1 > MAX_CHARS) {
                    complete = false
                    break
                }
                if (text.isNotEmpty()) text.append('\n')
                text.append(row)
            }
            return LiveRows(text.toString(), complete)
        }

        private fun row(control: UiControl): String {
            val role = control.role.filterNot { it.isWhitespace() }.ifEmpty { "AXUnknown" }
            val isField = role in FIELDS
            val name = control.name.plain()
            val value = control.text.plain()
            val shownName = when {
                name.isEmpty() -> null
                isField && BRACKETS !in name -> "($name)"
                else -> quoted(name)
            }
            val shownValue = if (value.isEmpty() && !isField) null else "= ${quoted(value)}"
            val focused = "[focused]".takeIf { control.focused }
            return (listOf(role) + (if (isField) listOf(shownValue, shownName) else listOf(shownName, shownValue)) + focused).filterNotNull().joinToString(" ")
        }

        private fun quoted(text: String) = Json.encodeToString(text)

        private fun String.plain() = replace(SPACES, " ").trim()
    }
}
