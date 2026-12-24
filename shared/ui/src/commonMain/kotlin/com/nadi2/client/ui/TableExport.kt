package com.nadi2.client.ui

import androidx.compose.ui.text.font.FontFamily
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.theme.LightColors

/** A table's words without their Markdown: the header first, then each row, a line break in a cell as a space. */
internal fun MdBlock.Table.plainRows(): List<List<String>> =
    (listOf(header) + rows).map { row -> row.map { parseInlineMarkdown(it, LightColors, FontFamily.Monospace).text.replace('\n', ' ').trim() } }

// A spreadsheet would run a cell that starts so as a formula. Plain numbers and a lone "-" are not formulas.
private val FORMULA = Regex("""^\s*[=+\-@]""")
private val PLAIN_NUMBER = Regex("""^[+-]?(?:(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?|\.\d+)%?$""")

private fun inert(value: String): String =
    if (FORMULA.containsMatchIn(value) && value.trim() != "-" && !PLAIN_NUMBER.matches(value.trim())) "'$value" else value

/** [rows] as a CSV file's text, with no cell a spreadsheet would run. */
internal fun tableCsv(rows: List<List<String>>): String = rows.joinToString("\n") { row ->
    row.joinToString(",") { value ->
        val cell = inert(value)
        if (cell.any { it in "\",\r\n" }) "\"${cell.replace("\"", "\"\"")}\"" else cell
    }
}

/** [rows] as a spreadsheet takes them from the clipboard. */
internal fun tableTsv(rows: List<List<String>>): String = rows.joinToString("\n") { row ->
    row.joinToString("\t") { value ->
        val cell = inert(value).replace(Regex("[\t\r\n]"), " ")
        if ('"' in cell) "\"${cell.replace("\"", "\"\"")}\"" else cell
    }
}
