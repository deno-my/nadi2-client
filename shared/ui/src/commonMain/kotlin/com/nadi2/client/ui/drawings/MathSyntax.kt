package com.nadi2.client.ui.drawings

/** Maths in a message's text: it runs to [end], says [tex], and is a [display] formula when it has a line of its own. */
internal data class MathSpan(val end: Int, val tex: String, val display: Boolean)

private fun Char.isWord(): Boolean = this in '0'..'9' || this in 'a'..'z' || this in 'A'..'Z' || this == '_'

private fun Char.isGap(): Boolean = this == ' ' || this == '\t' || this == '\n'

/**
 * The maths that starts at [start] of [text], read as the web reads it: `$...$` and `$$...$$` with no
 * space inside their ends, so prices stay prices; `$$` on lines of their own; `\(...\)`, which may
 * run over lines; and `\[...\]`, which starts a line and ends one. Null when what is there is text.
 */
internal fun mathAt(text: String, start: Int): MathSpan? = when (text[start]) {
    '$' -> fencedMath(text, start) ?: dollarMath(text, start)
    '\\' -> bracketMath(text, start)
    else -> null
}

private fun startsLine(text: String, at: Int): Boolean {
    var before = at - 1
    while (before >= 0 && text[before] != '\n') if (!text[before--].isWhitespace()) return false
    return true
}

private fun fencedMath(text: String, start: Int): MathSpan? {
    if (!text.startsWith("$$\n", start) || !startsLine(text, start)) return null
    var line = start + 3
    while (line <= text.length) {
        val end = text.indexOf('\n', line).let { if (it < 0) text.length else it }
        if (text.substring(line, end).trim() == "$$") {
            return MathSpan(end, text.substring(start + 3, maxOf(start + 3, line - 1)).trim(), display = true).takeIf { it.tex.isNotEmpty() }
        }
        line = end + 1
    }
    return null
}

private fun dollarMath(text: String, start: Int): MathSpan? {
    val before = text.getOrNull(start - 1)
    if (before == '$' || before == '\\' || (before != null && before in '0'..'9')) return null
    val display = text.startsWith("$$", start)
    val from = start + if (display) 2 else 1
    val first = text.getOrNull(from) ?: return null
    if (first.isGap() || first == '$' || (display && first in ")]}")) return null
    var i = from
    while (i < text.length) {
        when (text[i]) {
            '\n' -> return null
            '\\' -> i += if (text.getOrNull(i + 1) == '$' || text.getOrNull(i + 1) == '\\') 2 else 1
            '$' -> {
                if (text[i - 1].isGap()) return null
                val end = i + if (display) 2 else 1
                if (display && text.getOrNull(i + 1) != '$') return null
                val after = text.getOrNull(end)
                return if (after != null && (after == '$' || after.isWord())) null else MathSpan(end, text.substring(from, i), display)
            }
            else -> i++
        }
    }
    return null
}

private fun bracketMath(text: String, start: Int): MathSpan? {
    val open = text.getOrNull(start + 1)
    val display = open == '['
    if (open != '(' && !(display && startsLine(text, start))) return null
    val close = if (display) ']' else ')'
    var i = start + 2
    while (i < text.length - 1) {
        if (text[i] != '\\') {
            i++
            continue
        }
        when (text[i + 1]) {
            close -> {
                val tex = text.substring(start + 2, i).trim()
                if (!display) return MathSpan(i + 2, tex, display = false).takeIf { tex.isNotEmpty() }
                val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                return MathSpan(end, tex, display = true).takeIf { tex.isNotEmpty() && text.substring(i + 2, end).isBlank() }
            }
            open -> return null
            else -> i += 2
        }
    }
    return null
}
