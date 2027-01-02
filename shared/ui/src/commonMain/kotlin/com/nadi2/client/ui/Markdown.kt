package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.BubbleList
import com.nadi2.client.ui.components.BubbleText
import com.nadi2.client.ui.components.CodeBlock
import com.nadi2.client.ui.components.NestedList
import com.nadi2.client.ui.components.inlineMarkdown
import com.nadi2.client.ui.components.pageLinks
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.components.quotable
import com.nadi2.client.ui.components.rememberQuotable
import com.nadi2.client.ui.components.serverText
import com.nadi2.client.ui.drawings.DiagramBlock
import com.nadi2.client.ui.drawings.FormulaBlock
import com.nadi2.client.ui.drawings.formulaContent
import com.nadi2.client.ui.drawings.isDiagram
import com.nadi2.client.ui.drawings.mathAt
import com.nadi2.client.ui.quotes.LocalQuotePart
import com.nadi2.client.ui.quotes.SHOWN_AS
import com.nadi2.client.ui.quotes.TextPlace
import com.nadi2.client.ui.quotes.isHtmlBlock
import com.nadi2.client.ui.quotes.itemMarks
import com.nadi2.client.ui.quotes.lineMarks
import com.nadi2.client.ui.quotes.placed
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** One block of a Markdown message. Inline formatting inside stays as Markdown for [inlineMarkdown]. */
sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>, val start: Int = 1) : MdBlock

    /** A list with lists inside it, in the order it is read. */
    data class Nested(val items: List<MdItem>) : MdBlock

    /** Not [closed] while its closing fence is still to be written. */
    data class Code(val language: String, val code: String, val closed: Boolean = true) : MdBlock

    /** A formula on lines of its own; null [tex] while what closes it is still to be written. */
    data class Math(val tex: String?, val source: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock

    /** Every row has as many cells as the [header]. */
    data class Table(val header: List<String>, val alignments: List<MdAlign>, val rows: List<List<String>>) : MdBlock
}

/** An item of a list [level] lists deep, with its [number] in a numbered one. */
data class MdItem(val text: String, val level: Int, val number: Int? = null)

/** The side a table column's text keeps to. */
enum class MdAlign { START, CENTER, END }

private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val BULLET = Regex("^\\s{0,3}[-*+]\\s+(.*)$")
private val NUMBERED = Regex("^\\s{0,3}\\d{1,9}[.)]\\s+(.*)$")

/** An item of a list at any depth. */
private val ITEM = Regex("^(\\s*)([-*+]|(\\d{1,9})[.)])(\\s+)(.*)$")

/** Within a paragraph a list starts only at 1: any other number is one of its words. */
private val FIRST_ITEM = Regex("^\\s*1[.)]")

/** Under a paragraph, it makes that a heading. */
private val UNDERLINE = Regex("^\\s{0,3}=+\\s*$")

/** Where `[words][name]` leads, which is on a line of its own that is not shown. */
private val REFERENCE = Regex("^ {0,3}\\[(?!\\^)([^\\[\\]]+)]:\\s*<?([^\\s<>]+)>?(?:\\s+(?:\"[^\"]*\"|'[^']*'|\\([^()]*\\)))?\\s*$")

/** Its groups give nothing back (`*+`): Java calls itself for each turn of one that may, and a long line would be too much for its stack. */
private val REFERS = Regex("(?<!\\\\)(!?)\\[(?!])([^\\[\\]\\\\]*+(?:\\\\.[^\\[\\]\\\\]*+)*+)](?:\\[([^\\[\\]]*)])?(?![(:])")
private val FENCE = Regex("^\\s{0,3}(```+|~~~+)\\s*([\\w+#.-]*).*$")
private val MATH_FENCE = Regex("^\\s{0,3}\\$\\$\\s*$")
private val RULE = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}+\\s*$")
private val QUOTE = Regex("^\\s{0,3}>\\s?(.*)$")
private val TABLE_RULE_CELL = Regex("^:?-+:?$")
private val LINE_BREAK_TAG = Regex("\\s*<br\\s*/?>\\s*", RegexOption.IGNORE_CASE)

/** The cells of a table line. `\|` is a pipe inside a cell, also in code, as on GitHub. */
private fun tableCells(line: String): List<String> {
    val cells = mutableListOf<String>()
    val cell = StringBuilder()
    val text = line.trim().removePrefix("|")
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("\\|", i) -> {
                cell.append('|')
                i++
            }
            text[i] == '|' -> {
                cells += cell.toString()
                cell.clear()
            }
            else -> cell.append(text[i])
        }
        i++
    }
    // What follows the last pipe is a cell only when something is there.
    if (cell.isNotBlank() || cells.isEmpty()) cells += cell.toString()
    return cells.map { it.trim().replace(LINE_BREAK_TAG, "\n") }
}

/** The column alignments when [rule] is the `|---|:-:|` line that makes [header] a table's header, else null. */
private fun tableAlignments(header: String, rule: String?): List<MdAlign>? {
    if (rule == null || '|' !in header || '-' !in rule || ('|' !in rule && ':' !in rule)) return null
    val marks = tableCells(rule)
    if (marks.size != tableCells(header).size || marks.any { !TABLE_RULE_CELL.matches(it) }) return null
    return marks.map {
        when {
            !it.endsWith(':') -> MdAlign.START
            it.startsWith(':') -> MdAlign.CENTER
            else -> MdAlign.END
        }
    }
}

/** Whether [line] ends with `\]`, and not with the `]` after an escaped backslash. */
private fun endsMath(line: String): Boolean {
    val words = line.trimEnd()
    return words.endsWith(']') && words.dropLast(1).let { it.length - it.trimEnd('\\').length } % 2 == 1
}

/** Where the lines of the `\\[...\\]` formula that starts at [from] end; null when none does. No blank line is inside one. */
private fun mathLines(lines: List<String>, from: Int): Int? {
    if (!lines[from].trimStart().startsWith("\\[")) return null
    var end = from
    while (end < lines.size && lines[end].isNotBlank()) {
        end++
        if (!endsMath(lines[end - 1])) continue
        // The first line that ends one decides: a later one gives the same answer.
        val source = lines.subList(from, end).joinToString("\n").trim()
        return end.takeIf { mathAt(source, 0)?.end == source.length }
    }
    return null
}

/** [text] with each formula that has a line of its own taken out of it. */
private fun paragraphBlocks(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    var from = 0
    var i = 0
    fun keep(to: Int) {
        val words = text.substring(from, to).trim('\n', ' ')
        if (words.isNotEmpty()) blocks += MdBlock.Paragraph(words)
    }
    while (i < text.length) {
        // Nothing in code is maths.
        val code = if (text[i] == '`') text.indexOf('`', i + 1) else -1
        val math = mathAt(text, i)
        when {
            code > 0 -> i = code + 1
            math == null -> i++
            !math.display -> i = math.end
            else -> {
                keep(i)
                blocks += MdBlock.Math(math.tex, text.substring(i, math.end))
                i = math.end
                from = i
            }
        }
    }
    if (from == 0) return listOf(MdBlock.Paragraph(text))
    keep(text.length)
    return blocks
}

/** A list, and the line after its last one. */
private class ListRead(val block: MdBlock, val end: Int)

/** Reads the list that starts at [from]. An item is inside the one above it when its mark is under that one's words. */
private fun readList(lines: List<String>, from: Int): ListRead {
    val ordered = NUMBERED.matches(lines[from])
    val items = mutableListOf<MdItem>()
    // For each list open at this line: where the words of its items start, and its last number.
    val columns = ArrayDeque<Int>()
    val numbers = ArrayDeque<Int?>()
    var i = from
    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) {
            // Only a list inside this one can go on after an empty line.
            val next = (i until lines.size).firstOrNull { lines[it].isNotBlank() } ?: break
            val item = ITEM.matchEntire(lines[next]) ?: break
            if (item.groupValues[1].length < columns.first()) break
            i = next
            continue
        }
        val item = ITEM.matchEntire(line)?.takeUnless { RULE.matches(line) }
        if (item == null) {
            // An indented line continues the item above it. Code has a block of its own.
            if (!line.startsWith("  ") || FENCE.matches(line.trimStart())) break
            items[items.lastIndex] = items.last().let { it.copy(text = it.text + "\n" + line.trim()) }
            i++
            continue
        }
        val (indent, mark, number, gap, text) = item.destructured
        var level = columns.size
        while (level > 0 && indent.length < columns[level - 1]) level--
        if (level == 0 && items.isNotEmpty() && (number.isNotEmpty() != ordered || indent.length > 3)) break
        val continues = level < columns.size && (numbers[level] != null) == number.isNotEmpty()
        val shown = if (number.isEmpty()) null else if (continues) numbers[level]!! + 1 else number.toInt()
        while (columns.size > level) {
            columns.removeLast()
            numbers.removeLast()
        }
        columns.addLast(indent.length + mark.length + (if (gap.length > 4) 1 else gap.length))
        numbers.addLast(shown)
        items += MdItem(text, level, shown)
        i++
    }
    val block = when {
        items.any { it.level > 0 } -> MdBlock.Nested(items)
        ordered -> MdBlock.Numbered(items.map { it.text }, items.first().number!!)
        else -> MdBlock.Bullets(items.map { it.text })
    }
    return ListRead(block, i)
}

/** [lines] with each `[words][name]` written as `[words](address)`, and without the lines that say where the names lead. */
private fun withReferences(lines: List<String>): List<String> {
    if (lines.none { REFERENCE.matches(it) }) return lines
    fun name(text: String) = text.trim().lowercase()
    var fence: String? = null
    val inCode = lines.map { line ->
        val mark = FENCE.matchEntire(line)?.groupValues?.get(1)
        val open = fence
        if (open == null) fence = mark else if (line.trimStart().startsWith(open)) fence = null
        open != null || mark != null
    }
    val leads = HashMap<String, String>()
    val shown = lines.indices.filter { i ->
        val line = lines[i]
        val found = if (inCode[i]) null else REFERENCE.matchEntire(line)
        // Only a line that starts a paragraph, or follows another such line, says where a name leads.
        val starts = i == 0 || lines[i - 1].isBlank() || REFERENCE.matches(lines[i - 1]) || startsOtherBlock(lines[i - 1])
        if (found != null && starts) leads.getOrPut(name(found.groupValues[1])) { found.groupValues[2] }
        found == null || !starts
    }
    return shown.map { i ->
        if (inCode[i]) return@map lines[i]
        REFERS.replace(lines[i]) { found ->
            val (image, words, by) = found.destructured
            leads[name(by.ifBlank { words })]?.let { "$image[$words]($it)" } ?: found.value
        }
    }
}

private fun startsOtherBlock(line: String): Boolean =
    line.isBlank() || listOf(FENCE, RULE, HEADING, BULLET, NUMBERED, QUOTE).any { it.matches(line) }

/**
 * Splits message Markdown into blocks: paragraphs, headings, bulleted and numbered lists, fenced
 * code, quotes, rules and tables. Lines of one paragraph keep their line breaks. A fence left open runs to
 * the end, which is how a reply still being written looks.
 */
fun parseMarkdown(source: String): List<MdBlock> {
    val lines = withReferences(source.replace("\r\n", "\n").split('\n'))
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()
    var i = 0

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) blocks += paragraphBlocks(paragraph.joinToString("\n"))
        paragraph.clear()
    }

    while (i < lines.size) {
        val line = lines[i]
        val fence = FENCE.matchEntire(line)
        when {
            fence != null -> {
                flushParagraph()
                val marker = fence.groupValues[1]
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith(marker)) code += lines[i++]
                blocks += MdBlock.Code(fence.groupValues[2], code.joinToString("\n"), closed = i < lines.size)
            }
            MATH_FENCE.matches(line) -> {
                flushParagraph()
                val from = i++
                while (i < lines.size && !MATH_FENCE.matches(lines[i])) i++
                val tex = lines.subList(from + 1, i).joinToString("\n").trim()
                blocks += MdBlock.Math(tex.takeIf { i < lines.size && it.isNotEmpty() }, lines.subList(from, minOf(i + 1, lines.size)).joinToString("\n"))
            }
            mathLines(lines, i) != null -> {
                flushParagraph()
                val end = mathLines(lines, i)!!
                val source = lines.subList(i, end).joinToString("\n").trim()
                blocks += MdBlock.Math(mathAt(source, 0)!!.tex, source)
                i = end
                continue
            }
            line.isBlank() -> flushParagraph()
            paragraph.isNotEmpty() && UNDERLINE.matches(line) -> {
                blocks += MdBlock.Heading(1, paragraph.joinToString("\n"))
                paragraph.clear()
            }
            RULE.matches(line) -> {
                flushParagraph()
                blocks += MdBlock.Rule
            }
            HEADING.matches(line) -> {
                flushParagraph()
                val m = HEADING.matchEntire(line)!!
                blocks += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2])
            }
            BULLET.matches(line) || (NUMBERED.matches(line) && (paragraph.isEmpty() || FIRST_ITEM.containsMatchIn(line))) -> {
                flushParagraph()
                val list = readList(lines, i)
                blocks += list.block
                i = list.end
                continue
            }
            QUOTE.matches(line) -> {
                flushParagraph()
                val quoted = mutableListOf<String>()
                while (i < lines.size) {
                    val q = QUOTE.matchEntire(lines[i]) ?: break
                    quoted += q.groupValues[1]
                    i++
                }
                blocks += MdBlock.Quote(quoted.joinToString("\n"))
                continue
            }
            tableAlignments(line, lines.getOrNull(i + 1)) != null -> {
                flushParagraph()
                val header = tableCells(line)
                val alignments = tableAlignments(line, lines[i + 1])!!
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && !startsOtherBlock(lines[i])) {
                    val cells = tableCells(lines[i++])
                    rows += List(header.size) { cells.getOrElse(it) { "" } }
                }
                blocks += MdBlock.Table(header, alignments, rows)
                continue
            }
            else -> paragraph += line.trimEnd()
        }
        i++
    }
    flushParagraph()
    return blocks
}

/** The inline Markdown of each block that find searches, in the order [MarkdownContent] draws them. Code is left out. */
private fun findSources(block: MdBlock): List<String> = when (block) {
    is MdBlock.Paragraph -> listOf(block.text)
    is MdBlock.Heading -> listOf(block.text)
    is MdBlock.Bullets -> block.items
    is MdBlock.Numbered -> block.items
    is MdBlock.Nested -> block.items.map { it.text }
    is MdBlock.Quote -> listOf(block.text)
    is MdBlock.Table -> block.header + block.rows.flatten()
    is MdBlock.Code, is MdBlock.Math, MdBlock.Rule -> emptyList()
}

/** The words of [source] as the bubble shows them, one string for each piece of text that find searches. */
fun markdownFindSegments(source: String): List<String> = parseMarkdown(source).flatMap(::blockFindSegments)

private fun blockFindSegments(block: MdBlock): List<String> = findSources(block).map { parseInlineMarkdown(it, LightColors, FontFamily.Monospace).text }

/** The words of [source] without its Markdown, for a place that has no room to lay it out. */
internal fun markdownPlainText(source: String): String =
    parseMarkdown(source).flatMap { if (it is MdBlock.Code) listOf(it.code) else blockFindSegments(it) }.joinToString("\n")

/** How many texts [MarkdownContent] draws for [block]. */
private fun textCount(block: MdBlock): Int = if (block is MdBlock.Code || block is MdBlock.Math) 1 else findSources(block).size

/** The marks of the line itself in text [source] of [block], which are drawn as they are written. */
private fun blockLineMarks(block: MdBlock, source: String): List<IntRange> = when (block) {
    is MdBlock.Bullets, is MdBlock.Numbered, is MdBlock.Nested -> itemMarks(source)
    is MdBlock.Quote -> lineMarks(source)
    else -> emptyList()
}

/** Each text [MarkdownContent] draws for [source], in its order, as the server shows it. */
internal fun markdownServerTexts(source: String): List<String> = parseMarkdown(source).flatMap { block ->
    when (block) {
        is MdBlock.Code -> listOf(block.code)
        is MdBlock.Math -> listOf(serverText(block.source))
        is MdBlock.Paragraph -> listOf(if (isHtmlBlock(block.text)) "" else serverText(block.text))
        else -> findSources(block).map { serverText(it, blockLineMarks(block, it)) }
    }
}

/**
 * A message's Markdown, laid out with the bubble components. Code blocks copy to the clipboard.
 * While the find bar is open its matches are marked; [findFrom] is how many of the message's
 * matches come before this text.
 */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
fun MarkdownContent(source: String, findFrom: Int = 0) {
    val blocks = remember(source) { parseMarkdown(source) }
    val clipboard = LocalClipboardManager.current
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val marks = LocalFindMarks.current
    val part = LocalQuotePart.current
    // Where each block's matches start among the message's, so every text marks the right current match.
    val starts = remember(blocks, marks?.query, findFrom) {
        var seen = findFrom
        blocks.map { block -> seen.also { seen += if (marks == null) 0 else findCount(blockFindSegments(block), marks.query) } }
    }
    // Where each block's texts start among the part's, for a quote.
    val places = remember(blocks) { blocks.runningFold(0) { before, block -> before + textCount(block) } }
    blocks.forEachIndexed { index, block ->
        val at = starts[index]
        val place = TextPlace(part, places[index])
        @Composable
        fun marked(texts: List<String>): List<AnnotatedString> {
            var seen = at
            return texts.mapIndexed { i, text ->
                val lineMarks = remember(block, text) { blockLineMarks(block, text) }
                val inline = inlineMarkdown(text, lineMarks)
                // HTML is not in what the server shows, so it has no place to quote.
                val here = place.copy(index = place.index + i).takeUnless { block is MdBlock.Paragraph && isHtmlBlock(text) }
                remember(inline, here) { inline.placed(here) }.findMarked(seen).also { if (marks != null) seen += findRanges(inline.text, marks.query).size }
            }
        }
        when (block) {
            is MdBlock.Paragraph -> BubbleText(marked(listOf(block.text)).single())
            is MdBlock.Heading -> {
                val style = (if (block.level <= 2) type.cardTitle else type.body).copy(fontWeight = FontWeight.SemiBold)
                val text = marked(listOf(block.text)).single()
                val spot = rememberQuotable(text)
                val pages = pageLinks(text, style, colors.foreground)
                Text(text, Modifier.quotable(spot).then(pages.modifier), color = colors.foreground, style = style, inlineContent = formulaContent(text, style, colors.foreground) + pages.content, onTextLayout = {
                    spot?.layout = it
                    pages.layout(it)
                })
            }
            is MdBlock.Bullets -> BubbleList(marked(block.items))
            is MdBlock.Numbered -> BubbleList(marked(block.items), ordered = true, start = block.start)
            is MdBlock.Nested -> NestedList(marked(block.items.map { it.text }), block.items.map { it.level }, block.items.map { it.number })
            is MdBlock.Math -> {
                val written = remember(block, place) { writtenFormula(block.source).placed(place) }
                if (block.tex == null) BubbleText(written) else FormulaBlock(block.tex, written)
            }
            is MdBlock.Code -> if (block.closed && isDiagram(block.language)) {
                DiagramBlock(block.code, place)
            } else {
                CodeBlock(block.code, block.language.ifBlank { "text" }, onCopy = { clipboard.setText(AnnotatedString(block.code)) }, place)
            }
            is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.border))
                Column(Modifier.fillMaxWidth()) {
                    val text = marked(listOf(block.text)).single()
                    val spot = rememberQuotable(text)
                    val pages = pageLinks(text, type.body, colors.mutedForeground)
                    Text(text, Modifier.quotable(spot).then(pages.modifier), color = colors.mutedForeground, style = type.body, inlineContent = formulaContent(text, type.body, colors.mutedForeground) + pages.content, onTextLayout = {
                        spot?.layout = it
                        pages.layout(it)
                    })
                }
            }
            is MdBlock.Table -> MessageTable(block, marked(block.header + block.rows.flatten()))
            MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = Nadi2Spacing.xs), thickness = Nadi2Layout.hairline, color = colors.border)
        }
    }
}

/** A formula as it is written, for where it is not drawn. */
private fun writtenFormula(source: String): AnnotatedString = buildAnnotatedString {
    append(source)
    addStringAnnotation(SHOWN_AS, serverText(source), 0, source.length)
}
