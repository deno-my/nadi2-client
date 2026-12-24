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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.BubbleList
import com.nadi2.client.ui.components.BubbleText
import com.nadi2.client.ui.components.CodeBlock
import com.nadi2.client.ui.components.inlineMarkdown
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.drawings.DiagramBlock
import com.nadi2.client.ui.drawings.FormulaBlock
import com.nadi2.client.ui.drawings.formulaContent
import com.nadi2.client.ui.drawings.isDiagram
import com.nadi2.client.ui.drawings.mathAt
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** One block of a Markdown message. Inline formatting inside stays as Markdown for [inlineMarkdown]. */
sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>) : MdBlock
    /** Not [closed] while its closing fence is still to be written. */
    data class Code(val language: String, val code: String, val closed: Boolean = true) : MdBlock

    /** A formula on lines of its own; null [tex] while what closes it is still to be written. */
    data class Math(val tex: String?, val source: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock

    /** Every row has as many cells as the [header]. */
    data class Table(val header: List<String>, val alignments: List<MdAlign>, val rows: List<List<String>>) : MdBlock
}

/** The side a table column's text keeps to. */
enum class MdAlign { START, CENTER, END }

private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val BULLET = Regex("^\\s{0,3}[-*+]\\s+(.*)$")
private val NUMBERED = Regex("^\\s{0,3}\\d{1,9}[.)]\\s+(.*)$")
private val FENCE = Regex("^\\s{0,3}(```+|~~~+)\\s*([\\w+#.-]*).*$")
private val MATH_FENCE = Regex("^\\s{0,3}\\$\\$\\s*$")
private val RULE = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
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

/** Where the lines of the `\\[...\\]` formula that starts at [from] end; null when none does. No blank line is inside one. */
private fun mathLines(lines: List<String>, from: Int): Int? {
    if (!lines[from].trimStart().startsWith("\\[")) return null
    var end = from
    while (end < lines.size && lines[end].isNotBlank()) {
        end++
        val source = lines.subList(from, end).joinToString("\n").trim()
        if (mathAt(source, 0)?.end == source.length) return end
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

private fun startsOtherBlock(line: String): Boolean =
    line.isBlank() || listOf(FENCE, RULE, HEADING, BULLET, NUMBERED, QUOTE).any { it.matches(line) }

/**
 * Splits message Markdown into blocks: paragraphs, headings, bulleted and numbered lists, fenced
 * code, quotes, rules and tables. Lines of one paragraph keep their line breaks. A fence left open runs to
 * the end, which is how a reply still being written looks.
 */
fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").split('\n')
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
            RULE.matches(line) -> {
                flushParagraph()
                blocks += MdBlock.Rule
            }
            HEADING.matches(line) -> {
                flushParagraph()
                val m = HEADING.matchEntire(line)!!
                blocks += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2])
            }
            BULLET.matches(line) || NUMBERED.matches(line) -> {
                flushParagraph()
                val ordered = NUMBERED.matches(line)
                val pattern = if (ordered) NUMBERED else BULLET
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val item = pattern.matchEntire(lines[i])
                    when {
                        item != null -> items += item.groupValues[1]
                        // An indented line continues the item above it.
                        lines[i].startsWith("  ") && lines[i].isNotBlank() && items.isNotEmpty() ->
                            items[items.lastIndex] = items.last() + "\n" + lines[i].trim()
                        else -> break
                    }
                    i++
                }
                blocks += if (ordered) MdBlock.Numbered(items) else MdBlock.Bullets(items)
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
    is MdBlock.Quote -> listOf(block.text)
    is MdBlock.Table -> block.header + block.rows.flatten()
    is MdBlock.Code, is MdBlock.Math, MdBlock.Rule -> emptyList()
}

/** The words of [source] as the bubble shows them, one string for each piece of text that find searches. */
fun markdownFindSegments(source: String): List<String> = parseMarkdown(source).flatMap(::blockFindSegments)

private fun blockFindSegments(block: MdBlock): List<String> = findSources(block).map { parseInlineMarkdown(it, LightColors, FontFamily.Monospace).text }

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
    // Where each block's matches start among the message's, so every text marks the right current match.
    val starts = remember(blocks, marks?.query, findFrom) {
        var seen = findFrom
        blocks.map { block -> seen.also { seen += if (marks == null) 0 else findCount(blockFindSegments(block), marks.query) } }
    }
    @Composable
    fun marked(texts: List<String>, from: Int): List<AnnotatedString> {
        var seen = from
        return texts.map { text ->
            val inline = inlineMarkdown(text)
            inline.findMarked(seen).also { if (marks != null) seen += findRanges(inline.text, marks.query).size }
        }
    }
    blocks.forEachIndexed { index, block ->
        val at = starts[index]
        when (block) {
            is MdBlock.Paragraph -> BubbleText(marked(listOf(block.text), at).single())
            is MdBlock.Heading -> {
                val style = (if (block.level <= 2) type.cardTitle else type.body).copy(fontWeight = FontWeight.SemiBold)
                val text = marked(listOf(block.text), at).single()
                Text(text, color = colors.foreground, style = style, inlineContent = formulaContent(text, style, colors.foreground))
            }
            is MdBlock.Bullets -> BubbleList(marked(block.items, at))
            is MdBlock.Numbered -> BubbleList(marked(block.items, at), ordered = true)
            is MdBlock.Math -> if (block.tex == null) BubbleText(AnnotatedString(block.source)) else FormulaBlock(block.tex, block.source)
            is MdBlock.Code -> if (block.closed && isDiagram(block.language)) DiagramBlock(block.code) else CodeBlock(block.code, block.language.ifBlank { "text" }, onCopy = { clipboard.setText(AnnotatedString(block.code)) })
            is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.border))
                Column(Modifier.fillMaxWidth()) {
                    val text = marked(listOf(block.text), at).single()
                    Text(text, color = colors.mutedForeground, style = type.body, inlineContent = formulaContent(text, type.body, colors.mutedForeground))
                }
            }
            is MdBlock.Table -> MessageTable(block, marked(block.header + block.rows.flatten(), at))
            MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = Nadi2Spacing.xs), thickness = Nadi2Layout.hairline, color = colors.border)
        }
    }
}
