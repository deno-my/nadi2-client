package com.nadi2.client.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.TableText
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.ceil

/** A longer cell takes more lines, up to this many. */
private const val MAX_LINES = 12

/** How many of a column's cells are measured: the ones that look the longest. */
private const val CANDIDATES = 3

/** More letters than the widest column has room for. */
private const val MEASURED_LETTERS = 100

internal const val FILE_TABLE_TAG = "file-table"

/** How wide a table's columns are, in pixels, with the room around their words, and which of them hold numbers. */
@Stable
internal class TableWidths(val numbers: Int, private val natural: IntArray, private val capped: BooleanArray, val numeric: BooleanArray) {
    /** What the whole table takes. */
    val total: Int = numbers + natural.sum()

    /** The columns in [room], as wide as they need or wider where room is left. */
    fun columnsIn(room: Int): IntArray {
        val spare = (room - natural.sum()).coerceAtLeast(0)
        return IntArray(natural.size) { natural[it] + spare / natural.size + if (it < spare % natural.size) 1 else 0 }
    }

    /** [cell] may take more than one line. */
    fun wraps(column: Int, cell: String): Boolean = capped[column] && weight(cell) > SHORT || '\n' in cell || '\r' in cell

    private companion object {
        /** No column is so narrow that this many letters do not fit where it is as wide as columns get. */
        const val SHORT = 20f
    }
}

/** About how wide [text] shows in one line, against its other cells. */
private fun weight(text: String): Float {
    var widest = 0f
    var line = 0f
    for (c in text) {
        if (c == '\n' || c == '\r') {
            widest = maxOf(widest, line)
            line = 0f
            continue
        }
        line += when {
            c.code >= 0x1100 -> 1.8f
            c in "iljtfrI.,:;'|!()[] " -> 0.5f
            c in "mwMW@%" -> 1.5f
            c.isUpperCase() -> 1.2f
            else -> 1f
        }
    }
    return maxOf(widest, line)
}

private val NUMBER = Regex("""[+-]?(?:\d+(?:[.,]\d+)*|\.\d+)%?""")

/** The pattern is for short cells: a very long one would be too much for Java's stack. */
internal fun isNumber(cell: String): Boolean = cell.length <= LONGEST_NUMBER && NUMBER.matches(cell)

private const val LONGEST_NUMBER = 40

@Composable
private fun cellStyle(): TextStyle = Nadi2Theme.type.secondary

@Composable
private fun titleStyle(): TextStyle = cellStyle().copy(fontWeight = FontWeight.SemiBold)

/** Measures [table] by the longest cells of each column. */
@Composable
internal fun rememberTableWidths(table: TableText): TableWidths {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val style = cellStyle()
    val titles = titleStyle()
    val most = if (Nadi2Theme.isDesktop) 420.dp else 280.dp
    return remember(table, measurer, density, style, titles, most) {
        with(density) {
            val sides = Nadi2Spacing.md.roundToPx() * 2
            val cap = most.roundToPx()
            fun widthOf(text: String, style: TextStyle) = measurer.measure(text.take(MEASURED_LETTERS), style, softWrap = false).size.width + sides
            val wanted = IntArray(table.header.size) { column ->
                val longest = table.rows.mapNotNull { row -> row.getOrNull(column)?.let { it to weight(it) } }.sortedByDescending { it.second }.take(CANDIDATES)
                longest.fold(widthOf(table.header[column], titles)) { most, (cell) -> maxOf(most, widthOf(cell, style)) }
            }
            TableWidths(
                numbers = widthOf(table.rows.size.coerceAtLeast(10).toString(), style),
                natural = IntArray(wanted.size) { minOf(wanted[it], cap) },
                capped = BooleanArray(wanted.size) { wanted[it] > cap },
                numeric = BooleanArray(wanted.size) { column ->
                    val cells = table.rows.mapNotNull { row -> row.getOrNull(column)?.trim()?.ifEmpty { null } }
                    cells.isNotEmpty() && cells.all(::isNumber)
                },
            )
        }
    }
}

/** How far a table is scrolled sideways, in pixels. */
@Stable
private class SideScroll {
    var offset by mutableFloatStateOf(0f)
        private set
    var max by mutableIntStateOf(0)

    val state = ScrollableState { by ->
        val before = offset
        offset = (before + by).coerceIn(0f, max.toFloat())
        offset - before
    }

    /** In less room than before the end does not stay behind. */
    fun fit(max: Int) {
        this.max = max
        if (offset > max) offset = max.toFloat()
    }
}

/**
 * A CSV or TSV file's rows, numbered. Its titles stay at the top and the numbers at the side while it scrolls
 * both ways. Only what is in sight is laid out. The cells are plain text, whatever signs are in them. It fills
 * the width it gets.
 */
@Composable
internal fun FileTable(table: TableText, widths: TableWidths, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    val scroll = remember(table) { SideScroll() }
    BoxWithConstraints(modifier.clip(shape).hairline(colors.border, shape)) {
        val room = (constraints.maxWidth - widths.numbers).coerceAtLeast(0)
        val columns = remember(widths, room) { widths.columnsIn(room) }
        val starts = remember(columns) { IntArray(columns.size + 1).also { for (i in columns.indices) it[i + 1] = it[i] + columns[i] } }
        val max = (starts.last() - room).coerceAtLeast(0)
        SideEffect { scroll.fit(max) }
        // One more at each side, so that a slow scroll draws nothing late.
        val shown by remember(starts, room) {
            derivedStateOf {
                val from = scroll.offset
                val first = (0 until columns.size).firstOrNull { starts[it + 1] > from } ?: 0
                val last = (first until columns.size).lastOrNull { starts[it] < from + room } ?: first
                (first - 1).coerceAtLeast(0)..(last + 1).coerceAtMost(columns.lastIndex)
            }
        }
        val place = TablePlace(widths, columns, starts, scroll)
        Column(
            Modifier.testTag(FILE_TABLE_TAG).semantics {
                horizontalScrollAxisRange = ScrollAxisRange({ scroll.offset }, { scroll.max.toFloat() })
            }.scrollable(scroll.state, Orientation.Horizontal, enabled = max > 0, reverseDirection = true),
        ) {
            TableRow(table.header, null, shown, place, titleStyle(), Modifier.background(colors.secondary))
            SelectionContainer {
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(table.rows.size) { row -> TableRow(table.rows[row], row + 1, shown, place, cellStyle(), Modifier.lineAbove()) }
                }
            }
        }
    }
}

/** Where the columns are, and how far they are scrolled. */
@Stable
private class TablePlace(val widths: TableWidths, val columns: IntArray, val starts: IntArray, val scroll: SideScroll)

@Composable
private fun Modifier.lineAbove(): Modifier {
    val color = Nadi2Theme.colors.border
    return drawWithContent {
        drawContent()
        drawRect(color, size = Size(size.width, Nadi2Layout.hairline.toPx()))
    }
}

@Composable
private fun TableRow(cells: List<String>, number: Int?, shown: IntRange, place: TablePlace, style: TextStyle, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val widths = place.widths
    // A cell of several lines counts for the row's height also while it is out of sight, so no row changes on the way there.
    val tall = remember(cells, widths) { cells.indices.filter { widths.wraps(it, cells[it]) } }
    val drawn = remember(cells, shown, tall) { shown.filter { it < cells.size && cells[it].isNotEmpty() && it !in tall } + tall }
    Row(modifier.fillMaxWidth()) {
        DisableSelection {
            Box(
                Modifier.width(with(LocalDensity.current) { widths.numbers.toDp() }).drawWithContent {
                    drawContent()
                    // The cells go under the numbers here.
                    if (place.scroll.offset > 0f) Nadi2Layout.hairline.toPx().let { line -> drawRect(colors.border, Offset(size.width - line, 0f), Size(line, size.height)) }
                }.padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm).padding(top = if (number == null) 0.dp else Nadi2Layout.hairline),
                contentAlignment = Alignment.TopEnd,
            ) { Text(number?.toString().orEmpty(), color = colors.mutedForeground, style = cellStyle(), maxLines = 1, softWrap = false) }
        }
        Layout(
            content = {
                for (column in drawn) key(column) {
                    Text(
                        cells[column], color = colors.foreground, style = style,
                        textAlign = if (widths.numeric[column]) TextAlign.End else TextAlign.Start,
                        maxLines = if (number == null) 2 else MAX_LINES, overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            modifier = Modifier.weight(1f).clipToBounds(),
        ) { measurables, constraints ->
            val side = Nadi2Spacing.md.roundToPx()
            // The line between two rows takes its own room.
            val line = if (number == null) 0 else Nadi2Layout.hairline.roundToPx()
            val above = Nadi2Spacing.sm.roundToPx() + line
            val texts = measurables.mapIndexed { i, text -> text.measure(Constraints(maxWidth = (place.columns[drawn[i]] - side * 2).coerceAtLeast(0))) }
            layout(constraints.maxWidth, (texts.maxOfOrNull { it.height } ?: 0) + above * 2 - line) {
                val from = place.scroll.offset.toInt()
                texts.forEachIndexed { i, text ->
                    val column = drawn[i]
                    val x = if (widths.numeric[column]) place.starts[column + 1] - side - text.width else place.starts[column] + side
                    text.place(x - from, above)
                }
            }
        }
    }
}

/** What [TableWidths.total] is on screen, with the lines around the table. */
@Composable
internal fun TableWidths.width(): Dp = with(LocalDensity.current) { ceil(total.toDp().value).dp } + 1.dp
