package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.drawings.formulaContent
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** A column is as wide as its longest cell up to this; longer text wraps. */
private val MAX_COLUMN_WIDTH = 240.dp

/**
 * A table inside a message: a header on the secondary fill, then rows parted by hairlines. It is
 * as wide as its columns need and scrolls sideways when that is more than the bubble has. With a [title] it has a bar
 * over it, as a code block has, with [tools] at its right.
 */
@Composable
fun BubbleTable(
    header: List<AnnotatedString>,
    rows: List<List<AnnotatedString>>,
    alignments: List<TextAlign>,
    modifier: Modifier = Modifier,
    title: String? = null,
    tools: @Composable RowScope.() -> Unit = {},
    maxColumnWidth: Dp = MAX_COLUMN_WIDTH,
) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.secondary
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    val columns = header.size
    UnderBar(
        bar = if (title == null) null else ({
            Row(
                Modifier.padding(start = Nadi2Spacing.md, end = Nadi2Spacing.xs, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DisableSelection { Text(title, Modifier.padding(end = Nadi2Spacing.sm).weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.footnote) }
                tools()
            }
        }),
        modifier.clip(shape).hairline(colors.border, shape),
    ) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Layout(
                content = {
                    Box(Modifier.background(colors.secondary))
                    rows.forEach { _ -> Box(Modifier.background(colors.border)) }
                    (listOf(header) + rows).forEachIndexed { row, cells ->
                        cells.forEachIndexed { column, cell ->
                            val shown = if (row == 0) style.copy(fontWeight = FontWeight.SemiBold) else style
                            val spot = rememberQuotable(cell)
                            val pages = pageLinks(cell, shown, colors.foreground)
                            Text(
                                cell,
                                Modifier.padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm).quotable(spot).then(pages.modifier),
                                color = colors.foreground,
                                style = shown,
                                inlineContent = formulaContent(cell, shown, colors.foreground) + pages.content,
                                textAlign = alignments[column],
                                onTextLayout = {
                                    spot?.layout = it
                                    pages.layout(it)
                                },
                            )
                        }
                    }
                },
            ) { measurables, constraints ->
                val line = Nadi2Layout.hairline.roundToPx().coerceAtLeast(1)
                val cells = measurables.drop(1 + rows.size).map { it.measure(Constraints(maxWidth = maxColumnWidth.roundToPx())) }.chunked(columns)
                val needed = List(columns) { column -> cells.maxOf { it[column].width } }
                // Room the columns do not need is shared out among them.
                val spare = (constraints.minWidth - needed.sum()).coerceAtLeast(0)
                val widths = needed.mapIndexed { column, w -> w + spare / columns + if (column < spare % columns) 1 else 0 }
                val heights = cells.map { row -> row.maxOf { it.height } }
                val width = widths.sum()
                val headerFill = measurables[0].measure(Constraints.fixed(width, heights[0]))
                val lines = List(rows.size) { measurables[1 + it].measure(Constraints.fixed(width, line)) }
                layout(width, heights.sum() + line * rows.size) {
                    headerFill.place(0, 0)
                    var y = 0
                    cells.forEachIndexed { row, placeables ->
                        if (row > 0) {
                            lines[row - 1].place(0, y)
                            y += line
                        }
                        var x = 0
                        placeables.forEachIndexed { column, cell ->
                            val free = widths[column] - cell.width
                            cell.place(
                                x + when (alignments[column]) {
                                    TextAlign.End -> free
                                    TextAlign.Center -> free / 2
                                    else -> 0
                                },
                                y,
                            )
                            x += widths[column]
                        }
                        y += heights[row]
                    }
                }
            }
        }
    }
}

/** [content] with [bar] over it, as wide as the content; the content is no narrower than the bar needs. */
@Composable
private fun UnderBar(bar: (@Composable () -> Unit)?, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = { content(); bar?.invoke() }, modifier) { measurables, constraints ->
        val top = measurables.getOrNull(1)
        val least = (top?.maxIntrinsicWidth(Constraints.Infinity) ?: 0).coerceAtMost(constraints.maxWidth)
        val body = measurables[0].measure(constraints.copy(minWidth = maxOf(least, constraints.minWidth), minHeight = 0))
        val over = top?.measure(Constraints.fixedWidth(body.width))
        val barHeight = over?.height ?: 0
        layout(body.width, barHeight + body.height) {
            over?.place(0, 0)
            body.place(0, barHeight)
        }
    }
}
