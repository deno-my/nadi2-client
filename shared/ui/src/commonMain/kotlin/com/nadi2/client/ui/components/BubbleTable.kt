package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** A column is as wide as its longest cell up to this; longer text wraps. */
private val MAX_COLUMN_WIDTH = 240.dp

/**
 * A table inside a message: a header on the secondary fill, then rows parted by hairlines. It is
 * as wide as its columns need and scrolls sideways when that is more than the bubble has.
 */
@Composable
fun BubbleTable(header: List<AnnotatedString>, rows: List<List<AnnotatedString>>, alignments: List<TextAlign>, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.secondary
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    val columns = header.size
    Box(modifier.clip(shape).hairline(colors.border, shape).horizontalScroll(rememberScrollState())) {
        Layout(
            content = {
                Box(Modifier.background(colors.secondary))
                rows.forEach { _ -> Box(Modifier.background(colors.border)) }
                (listOf(header) + rows).forEachIndexed { row, cells ->
                    cells.forEachIndexed { column, cell ->
                        Text(
                            cell,
                            Modifier.padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm),
                            color = colors.foreground,
                            style = if (row == 0) style.copy(fontWeight = FontWeight.SemiBold) else style,
                            textAlign = alignments[column],
                        )
                    }
                }
            },
        ) { measurables, _ ->
            val line = Nadi2Layout.hairline.roundToPx().coerceAtLeast(1)
            val cells = measurables.drop(1 + rows.size).map { it.measure(Constraints(maxWidth = MAX_COLUMN_WIDTH.roundToPx())) }.chunked(columns)
            val widths = List(columns) { column -> cells.maxOf { it[column].width } }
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
