package com.nadi2.client.ui.quotes

import com.nadi2.client.ui.components.webAddressEnd

/*
 * Which characters of a line of Markdown the server takes for marks and so leaves out of its text:
 * CommonMark with GitHub's additions. The app draws only some of these marks as formatting.
 */

private const val ESCAPABLE = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

/** `\` before a mark, which makes it a plain character. */
internal fun isEscape(text: String, at: Int): Boolean = text[at] == '\\' && at + 1 < text.length && text[at + 1] in ESCAPABLE

/** Inline code: its words are from [from] to [to], and it runs to [end]. */
internal data class CodeSpan(val from: Int, val to: Int, val end: Int)

/** The inline code that starts at [start], which ends at a run of as many backticks. */
internal fun codeSpanAt(text: String, start: Int): CodeSpan? {
    if (text[start] != '`') return null
    fun runEnd(at: Int): Int = (at until text.length).firstOrNull { text[it] != '`' } ?: text.length
    val from = runEnd(start)
    var at = text.indexOf('`', from)
    while (at >= 0) {
        val end = runEnd(at)
        if (end - at == from - start) {
            // One space inside each end is there to part the code from its backticks.
            val padded = at - from > 2 && text[from] == ' ' && text[at - 1] == ' '
            return if (padded) CodeSpan(from + 1, at - 1, end) else CodeSpan(from, at, end)
        }
        at = text.indexOf('`', end)
    }
    return null
}

/** `[label](address)`: the label ends at [labelEnd] and the whole at [end]. Not [valid] when the server shows it as it is written. */
internal data class LinkSpan(val labelEnd: Int, val end: Int, val address: String, val valid: Boolean)

/** An address, with or without angle brackets, and the title that may follow it. */
private val DESTINATION = Regex("""\s*(?:<([^<>\n]*)>|(\S*))(?:\s+(?:"[^"]*"|'[^']*'|\([^()]*\)))?\s*""")

internal fun linkAt(text: String, start: Int): LinkSpan? {
    if (text[start] != '[') return null
    val label = closing(text, start, '[', ']') ?: return null
    if (text.getOrNull(label + 1) != '(') return null
    val end = closing(text, label + 1, '(', ')') ?: return null
    val written = text.substring(label + 2, end)
    val destination = DESTINATION.matchEntire(written)
    return LinkSpan(label, end + 1, destination?.let { it.groupValues[1] + it.groupValues[2] } ?: written, valid = destination != null)
}

/** How many brackets deep a link is looked for. Without an end to it a file of nothing but `[` would take minutes. */
private const val MAX_BRACKETS = 32

/** Where the bracket opened at [start] is closed; null also when more than [MAX_BRACKETS] are open inside it. */
private fun closing(text: String, start: Int, open: Char, close: Char): Int? {
    var depth = 0
    var i = start
    while (i < text.length) {
        val code = if (open == '[') codeSpanAt(text, i) else null
        when {
            code != null -> i = code.end - 1
            isEscape(text, i) -> i++
            text[i] == open -> if (++depth > MAX_BRACKETS) return null
            text[i] == close -> if (--depth == 0) return i
        }
        i++
    }
    return null
}

/** The attributes give nothing back (`*+`): Java calls itself for each turn of a group that may, and a long tag would be too much for its stack. */
private val HTML = Regex("""<(?:[A-Za-z][A-Za-z0-9-]*(?:\s+[A-Za-z_:][\w.:-]*(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'=<>`]+))?)*+\s*/?|/[A-Za-z][A-Za-z0-9-]*\s*)>""")

/** Where the HTML tag or comment at [start] ends. The server leaves it out. */
internal fun htmlEnd(text: String, start: Int): Int? = when {
    text[start] != '<' -> null
    text.startsWith("<!--", start) -> text.indexOf("-->", start + 4).takeIf { it >= 0 }?.let { it + 3 }
    else -> HTML.matchAt(text, start)?.let { it.range.last + 1 }
}

private val ENTITY = Regex("""&(?:#(\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|(amp|lt|gt|quot|apos|nbsp|copy|reg|trade|hellip|mdash|ndash|middot|bull|times|deg|euro|rarr|larr));""")
private val NAMED = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "copy" to "©", "reg" to "®", "trade" to "™", "hellip" to "…",
    "mdash" to "—", "ndash" to "–", "middot" to "·", "bull" to "•", "times" to "×", "deg" to "°", "euro" to "€", "rarr" to "→", "larr" to "←",
)

/** The character written as `&amp;` or `&#38;` at [start], and where that ends. */
internal fun entityAt(text: String, start: Int): Pair<String, Int>? {
    if (text[start] != '&') return null
    val found = ENTITY.matchAt(text, start) ?: return null
    val (decimal, hex, name) = found.destructured
    val shown = if (name.isNotEmpty()) NAMED.getValue(name) else codePoint(if (decimal.isNotEmpty()) decimal.toInt() else hex.toInt(16))
    return shown to found.range.last + 1
}

private fun codePoint(code: Int): String = when {
    code == 0 || code > 0x10FFFF || code in 0xD800..0xDFFF -> "\uFFFD"
    code < 0x10000 -> code.toChar().toString()
    else -> charArrayOf((0xD800 + ((code - 0x10000) shr 10)).toChar(), (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar()).concatToString()
}

private class Run(val mark: Char, var start: Int, var count: Int, val opens: Boolean, val closes: Boolean) {
    val length = count
}

/** For each character of [text], whether it is one of the `*`, `_` and `~` that make words bold, italic or struck. */
internal fun emphasisMarks(text: String): BooleanArray {
    val marks = BooleanArray(text.length)
    if (text.none { it == '*' || it == '_' || it == '~' }) return marks
    val runs = ArrayList<Run>()
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val skipTo = when (c) {
            '\\' -> if (isEscape(text, i)) i + 2 else null
            '`' -> codeSpanAt(text, i)?.end ?: (i until text.length).firstOrNull { text[it] != '`' } ?: text.length
            '<' -> htmlEnd(text, i)
            // What is in a link's label pairs only with the rest of the label.
            '[' -> linkAt(text, i)?.let { link ->
                emphasisMarks(text.substring(i + 1, link.labelEnd)).copyInto(marks, i + 1)
                link.end
            }
            'h', 'H' -> webAddressEnd(text, i)
            else -> null
        }
        if (skipTo != null) {
            i = skipTo
            continue
        }
        if (c == '*' || c == '_' || c == '~') {
            val end = (i until text.length).firstOrNull { text[it] != c } ?: text.length
            runOf(text, c, i, end)?.let(runs::add)
            i = end
        } else {
            i++
        }
    }
    pair(runs.filter { it.mark == '~' }, marks, tildes = true)
    pair(runs.filter { it.mark != '~' }, marks, tildes = false)
    return marks
}

private fun runOf(text: String, mark: Char, start: Int, end: Int): Run? {
    val before = text.getOrNull(start - 1)
    val after = text.getOrNull(end)
    val leftFlanking = !after.isGap() && (!after.isMark() || before.isGap() || before.isMark())
    val rightFlanking = !before.isGap() && (!before.isMark() || after.isGap() || after.isMark())
    if (mark == '~' && end - start > 2) return null
    return if (mark == '_') {
        Run(mark, start, end - start, leftFlanking && (!rightFlanking || before.isMark()), rightFlanking && (!leftFlanking || after.isMark()))
    } else {
        Run(mark, start, end - start, leftFlanking, rightFlanking)
    }
}

/** CommonMark's "process emphasis": each run that can close takes the nearest one before it that can open. */
private fun pair(all: List<Run>, marks: BooleanArray, tildes: Boolean) {
    val runs = all.toMutableList()
    var at = 0
    while (at < runs.size) {
        val closer = runs[at]
        val open = if (!closer.closes) -1 else (at - 1 downTo 0).firstOrNull { closer.closesRun(runs[it], tildes) } ?: -1
        if (open < 0) {
            at++
            continue
        }
        val opener = runs[open]
        val used = if (tildes) closer.count else if (opener.count >= 2 && closer.count >= 2) 2 else 1
        for (k in 0 until used) {
            marks[opener.start + opener.count - 1 - k] = true
            marks[closer.start + k] = true
        }
        opener.count -= used
        closer.count -= used
        closer.start += used
        // Those between the two pair with nothing.
        runs.subList(open + 1, at).clear()
        at = open + 1
        if (opener.count == 0) {
            runs.removeAt(open)
            at--
        }
        if (closer.count == 0) runs.removeAt(at)
    }
}

private fun Run.closesRun(opener: Run, tildes: Boolean): Boolean {
    if (opener.mark != mark || !opener.opens) return false
    if (tildes) return opener.length == length
    val either = opener.closes || opens
    return !(either && (opener.length + length) % 3 == 0 && !(opener.length % 3 == 0 && length % 3 == 0))
}

private fun Char?.isGap(): Boolean = this == null || isWhitespace()

private fun Char?.isMark(): Boolean = this != null && when (category) {
    CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION, CharCategory.START_PUNCTUATION, CharCategory.END_PUNCTUATION,
    CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION, CharCategory.OTHER_PUNCTUATION,
    CharCategory.MATH_SYMBOL, CharCategory.CURRENCY_SYMBOL, CharCategory.MODIFIER_SYMBOL, CharCategory.OTHER_SYMBOL,
    -> true
    else -> false
}

private val TASK = Regex("""^\[[ xX]](?=\s)""")
private val LINE_MARK = Regex("""^[ \t]*(?:>[ \t]?|#{1,6}[ \t]+|[-*+][ \t]+|\d{1,9}[.)][ \t]+)+""", RegexOption.MULTILINE)

private val FIRST_MARK = Regex("""^(?:(?:[-*+]|\d{1,9}[.)])[ \t]+)+""")
private val QUOTE_MARK = Regex("""^>[ \t]?""", RegexOption.MULTILINE)

/** What the list item [text] has before its words, which the app draws as it is written: a task's box, or the mark of a list or quote inside it. */
internal fun itemMarks(text: String): List<IntRange> = listOfNotNull(TASK.find(text)?.range, FIRST_MARK.find(text)?.range) + QUOTE_MARK.findAll(text).map { it.range }

private val HTML_BLOCK = Regex(
    """^ {0,3}(?:</?(?:address|article|aside|blockquote|body|center|dd|details|dialog|div|dl|dt|fieldset|figcaption|figure|footer|form|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|nav|ol|p|section|summary|table|tbody|td|tfoot|th|thead|title|tr|ul)(?:\s|/?>|$)|<(?:script|pre|style|textarea)(?:\s|>|$)|<!--)""",
    RegexOption.IGNORE_CASE,
)

/** Whether the server takes the paragraph [text] for HTML, which it leaves out whole. */
internal fun isHtmlBlock(text: String): Boolean =
    HTML_BLOCK.containsMatchIn(text) || text.lineSequence().first().trim().let { it.isNotEmpty() && htmlEnd(it, 0) == it.length && !it.startsWith("<!--") }

private val EMAIL = Regex("""<[\w.!#$%&'*+/=?^`{|}~-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*>""")

/** Whether the bracket at [at] is one of `<https://example.com>` or `<me@example.com>`, which the server shows without them. */
internal fun isAddressBracket(text: String, at: Int): Boolean {
    val open = if (text[at] == '<') at else if (text[at] == '>') text.lastIndexOf('<', at) else return false
    if (open < 0 || open + 1 >= text.length) return false
    val end = webAddressEnd(text, open + 1) ?: EMAIL.matchAt(text, open)?.range?.last
    return end != null && text.getOrNull(end) == '>' && (at == open || at == end)
}

/** The list, heading and quote marks inside a quoted block, which the app draws as they are written. */
internal fun lineMarks(text: String): List<IntRange> = LINE_MARK.findAll(text).map { it.range }.toList()
