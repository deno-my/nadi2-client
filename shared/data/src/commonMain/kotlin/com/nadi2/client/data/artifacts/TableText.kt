package com.nadi2.client.data.artifacts

/**
 * The rows of a CSV or TSV file. The [header] has a cell for every column; a row can have fewer. [cut] says
 * what was left out, as only the start of a large file is read.
 */
data class TableText(val header: List<String>, val rows: List<List<String>>, val cut: Cut = Cut()) {
    /** Later [rows] or [columns] are left out. */
    data class Cut(val rows: Boolean = false, val columns: Boolean = false) {
        val any: Boolean get() = rows || columns
    }

    companion object {
        const val MAX_ROWS: Int = 2_000
        const val MAX_COLUMNS: Int = 200
        const val MAX_CELLS: Int = 40_000
        const val MAX_CHARS: Int = 100_000

        /** As much of a file as [MAX_CHARS] can take: a character is at most three bytes of UTF-8. The rest is for the byte order mark. */
        const val MAX_BYTES: Int = 3 * MAX_CHARS + 4

        /**
         * Reads the [start] of a file, its first [MAX_BYTES] bytes or all of it when it is shorter. With [tabs]
         * its cells are parted by tabs, else by commas or semicolons. Null for a file with no words in it, or
         * one that is no text.
         */
        fun read(start: ByteArray, tabs: Boolean): TableText? {
            val whole = start.decodeToString().removePrefix("\uFEFF")
            var text = whole.take(MAX_CHARS)
            if (whole.length > text.length && text.last().isHighSurrogate()) text = text.dropLast(1)
            // No text has this one. A spreadsheet's own file, or text in another encoding, is full of them.
            if ('\u0000' in text) return null
            return read(text, tabs, more = whole.length > text.length || start.size >= MAX_BYTES)
        }

        /** Reads [text]; [more] says that it is only the start of the file. */
        internal fun read(text: String, tabs: Boolean, more: Boolean): TableText? {
            val rows = ArrayList<List<String>>()
            var cells = 0
            var wide = false
            var full = false
            val ended = TableReader(text, if (tabs) '\t' else separatorOf(text)).each { read ->
                val row = if (read.size > MAX_COLUMNS) read.take(MAX_COLUMNS) else read
                if (rows.size > MAX_ROWS || rows.size > 1 && cells + row.size > MAX_CELLS) {
                    full = true
                    return@each false
                }
                wide = wide || row.size < read.size
                rows += row
                cells += row.size
                true
            }
            // The last row of a cut text is most likely only half there.
            if (more && ended && rows.size > 1) rows.removeAt(rows.lastIndex)
            while (rows.isNotEmpty() && rows.last().all { it.isBlank() }) rows.removeAt(rows.lastIndex)
            if (rows.isEmpty()) return null
            val width = rows.maxOf { it.size }
            return TableText(List(width) { rows[0].getOrElse(it) { "" } }, rows.drop(1), Cut(rows = more || full, columns = wide))
        }

        /** Spreadsheets part the cells with semicolons where the comma is the decimal mark. The titles tell. */
        private fun separatorOf(text: String): Char {
            var comma = false
            var semicolon = false
            var quoted = false
            var starts = true
            var closed = false
            for (at in text.indices) {
                val c = text[at]
                if (quoted) {
                    if (c == '"') {
                        quoted = false
                        closed = true
                    }
                    continue
                }
                when (c) {
                    // A doubled quote inside a quoted cell closes it and opens it again.
                    '"' -> if (starts || closed) quoted = true
                    ',' -> comma = true
                    ';' -> semicolon = true
                    '\r', '\n' -> break
                }
                starts = c == ',' || c == ';'
                closed = false
            }
            return if (semicolon && !comma) ';' else ','
        }
    }
}

/** Takes [text] apart: cells parted by [separator], in quotes where they hold one, a line break or a quote. */
private class TableReader(private val text: String, private val separator: Char) {
    private var at = 0

    /** Gives each row to [take] until it says no. True when the text was read to its end. */
    fun each(take: (List<String>) -> Boolean): Boolean {
        while (at < text.length) if (!take(row())) return false
        return true
    }

    private fun row(): List<String> {
        val cells = ArrayList<String>()
        while (true) {
            cells += cell()
            if (at >= text.length) return cells
            val c = text[at++]
            if (c == separator) continue
            if (c == '\r' && at < text.length && text[at] == '\n') at++
            return cells
        }
    }

    private fun cell(): String {
        val out = StringBuilder()
        if (at < text.length && text[at] == '"') {
            at++
            while (at < text.length) {
                val c = text[at++]
                if (c != '"') out.append(c)
                else if (at < text.length && text[at] == '"') {
                    out.append('"')
                    at++
                } else break
            }
        }
        // What comes after a closing quote still belongs to the cell.
        while (at < text.length && text[at].let { it != separator && it != '\r' && it != '\n' }) out.append(text[at++])
        return out.toString()
    }
}
