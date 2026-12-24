package com.nadi2.client.ui.cards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_chart_as_table
import com.nadi2.client.ui.resources.card_chart_described
import com.nadi2.client.ui.resources.card_chart_more_rows
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * The charts a bot draws are Observable Plot specs. The app draws the common ones itself: one bar
 * chart (barY or barX), one line (lineY or line, dots allowed on it) or one set of dots, each from
 * two columns of the rows. Reference lines, frames and grids are left out. Anything else (a
 * transform, a series per colour, facets, maps) shows its rows as a table instead.
 */

/** How a drawn chart shows its values. */
enum class ChartForm { BARS, BARS_ACROSS, LINE, DOTS }

/** One value of a drawn chart: its [label] on the category axis, and its [value]. */
data class ChartPoint(val label: String, val value: Double)

/** What a chart block becomes in the app. */
sealed interface ChartModel {
    val title: String
    val subtitle: String?

    /** A chart the app draws: its points in the rows' order. */
    data class Drawn(override val title: String, override val subtitle: String?, val form: ChartForm, val points: List<ChartPoint>) : ChartModel

    /** A chart beyond what the app draws: its rows as a table, with at most [MAX_TABLE_ROWS] of them, and how many were left out. */
    data class Table(override val title: String, override val subtitle: String?, val columns: List<String>, val rows: List<List<String>>, val more: Int) : ChartModel
}

internal const val MAX_TABLE_ROWS = 20
private const val MAX_TABLE_COLUMNS = 6

/** Marks that only decorate a chart, which the app leaves out. */
private val DECORATION = setOf("ruleX", "ruleY", "frame", "gridX", "gridY", "axisX", "axisY")

/** Channels that split a chart into series or panels when they name a column. */
private val SPLITTING = listOf("fill", "stroke", "z", "fx", "fy", "r", "symbol")

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.booleanOrNull == null }?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }

/** The chart as the app shows it: drawn when the spec is one it can draw, else as a table of its rows. */
fun chartModel(chart: MessagePart.Chart): ChartModel {
    val spec = chart.spec
    val title = spec["title"].text()?.takeIf { it.isNotBlank() } ?: chart.name
    val subtitle = (spec["subtitle"] ?: spec["caption"]).text()?.takeIf { it.isNotBlank() }
    return drawn(chart, title, subtitle) ?: table(chart, title, subtitle)
}

private fun drawn(chart: MessagePart.Chart, title: String, subtitle: String?): ChartModel.Drawn? {
    val marks = (chart.spec["marks"] as? JsonArray)?.map { it as? JsonObject ?: return null } ?: return null
    val drawnMarks = marks.filter { it["type"].text() !in DECORATION }
    if (drawnMarks.isEmpty()) return null
    val types = drawnMarks.map { it["type"].text() ?: return null }
    val form = when {
        types.size == 1 && types[0] == "barY" -> ChartForm.BARS
        types.size == 1 && types[0] == "barX" -> ChartForm.BARS_ACROSS
        types.size == 1 && types[0] == "dot" -> ChartForm.DOTS
        types.all { it == "lineY" || it == "line" || it == "dot" } && types.any { it != "dot" } && types.count { it != "dot" } == 1 -> ChartForm.LINE
        else -> return null
    }
    val fields = drawnMarks.map { mark ->
        if (mark["transform"] != null) return null
        val options = mark["options"] as? JsonObject ?: return null
        val x = options["x"].text() ?: return null
        val y = options["y"].text() ?: return null
        Triple(mark, options, x to y)
    }
    // A line with dots on it draws them from the same two columns.
    if (fields.map { it.third }.distinct().size != 1) return null
    val (mark, _, xy) = fields.first()
    val rows = ((mark["data"] as? JsonArray) ?: chart.data).map { it as? JsonObject ?: return null }
    if (rows.isEmpty()) return null
    val columns = rows.flatMap { it.keys }.toSet()
    // A colour or panel per column value is more than one series.
    if (fields.any { (_, options, _) -> SPLITTING.any { key -> options[key].text()?.let { it in columns } == true } }) return null
    val (labelField, valueField) = if (form == ChartForm.BARS_ACROSS) xy.second to xy.first else xy
    val points = rows.map { row ->
        val value = row[valueField].number() ?: return null
        ChartPoint(row[labelField].text()?.let(::shortLabel) ?: return null, value)
    }
    return ChartModel.Drawn(title, subtitle, form, points)
}

/** A date and time such as `2026-06-01T00:00:00.000Z` reads as its date. */
private fun shortLabel(text: String): String = if (Regex("""^\d{4}-\d{2}-\d{2}T00:00(:00(\.0+)?)?Z?$""").matches(text)) text.take(10) else text

private fun table(chart: MessagePart.Chart, title: String, subtitle: String?): ChartModel.Table {
    // Rows drawn by a mark of their own count too, when the block has none.
    val source = chart.data.takeIf { it.isNotEmpty() }
        ?: (chart.spec["marks"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.get("data") as? JsonArray }
        ?: JsonArray(emptyList())
    val rows = source.mapNotNull { it as? JsonObject }
    val columns = rows.flatMap { it.keys }.distinct().take(MAX_TABLE_COLUMNS)
    return ChartModel.Table(
        title, subtitle, columns,
        rows.take(MAX_TABLE_ROWS).map { row -> columns.map { row[it].text().orEmpty() } },
        (rows.size - MAX_TABLE_ROWS).coerceAtLeast(0),
    )
}

/** The value axis: a round top and bottom, and the three lines between them, from [low] to [high]. */
fun chartTicks(low: Double, high: Double): List<Double> {
    val bottom = minOf(0.0, low)
    val top = maxOf(0.0, high)
    if (top == bottom) return listOf(0.0, 1.0)
    val rough = (top - bottom) / 2
    val magnitude = 10.0.pow(floor(log10(rough)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.first { it >= rough }
    val first = floor(bottom / step) * step
    val last = ceil(top / step) * step
    return generateSequence(first) { it + step }.takeWhile { it <= last + step / 2 }.toList()
}

/** A tick's label: whole numbers without decimals, thousands with a k. */
fun tickLabel(value: Double): String {
    val v = if (abs(value) < 1e-9) 0.0 else value
    return when {
        abs(v) >= 1_000_000 -> trim(v / 1_000_000) + "M"
        abs(v) >= 10_000 -> trim(v / 1_000) + "k"
        else -> trim(v)
    }
}

private fun trim(v: Double): String = if (v == floor(v)) v.roundToLong().toString() else ((v * 100).roundToLong() / 100.0).toString()

/** A chart card: its title and subtitle, then the chart drawn, or its rows as a table. */
@Composable
fun ChartCard(chart: MessagePart.Chart, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val model = remember(chart) { chartModel(chart) }
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(
        modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .hairline(colors.border, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (model.title.isNotBlank()) Text(model.title, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
        model.subtitle?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        when (model) {
            is ChartModel.Drawn -> DrawnChart(model, Modifier.padding(top = Nadi2Spacing.sm))
            is ChartModel.Table -> ChartTable(model, Modifier.padding(top = Nadi2Spacing.sm))
        }
    }
}

@Composable
private fun DrawnChart(model: ChartModel.Drawn, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = Nadi2Theme.type.caption.copy(color = colors.mutedForeground)
    val ink = colors.foreground.copy(alpha = if (colors.isDark) 0.62f else 0.68f)
    val grid = colors.border
    val said = stringResource(Res.string.card_chart_described, model.title, model.points.joinToString(", ") { "${it.label} ${tickLabel(it.value)}" })
    val tall = if (model.form == ChartForm.BARS_ACROSS) (model.points.size * 28 + 24).coerceIn(120, 360) else 190
    Canvas(modifier.fillMaxWidth().height(tall.dp).clearAndSetSemantics { contentDescription = said }) {
        when (model.form) {
            ChartForm.BARS_ACROSS -> drawBarsAcross(model.points, measurer, labelStyle, ink, grid)
            else -> drawUpright(model.form, model.points, measurer, labelStyle, ink, grid)
        }
    }
}

private fun DrawScope.drawUpright(form: ChartForm, points: List<ChartPoint>, measurer: TextMeasurer, style: TextStyle, ink: Color, grid: Color) {
    val ticks = chartTicks(points.minOf { it.value }, points.maxOf { it.value })
    val low = ticks.first()
    val high = ticks.last()
    val tickTexts = ticks.map { measurer.measure(tickLabel(it), style) }
    val left = (tickTexts.maxOf { it.size.width } + 8.dp.toPx())
    val labelHeight = measurer.measure("Ag", style).size.height.toFloat()
    val top = labelHeight / 2
    val bottom = size.height - labelHeight - 6.dp.toPx()
    fun yOf(v: Double) = (bottom - (v - low) / (high - low) * (bottom - top)).toFloat()
    ticks.forEachIndexed { i, tick ->
        val y = yOf(tick)
        drawLine(grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
        val t = tickTexts[i]
        drawText(t, topLeft = Offset(0f, y - t.size.height / 2f))
    }
    val band = (size.width - left) / points.size
    val every = labelStep(points.map { it.label }, band, measurer, style)
    points.forEachIndexed { i, p ->
        val cx = left + band * (i + 0.5f)
        if (i % every == 0) {
            val t = measurer.measure(p.label, style, overflow = TextOverflow.Ellipsis, maxLines = 1)
            drawText(t, topLeft = Offset(cx - t.size.width / 2f, bottom + 6.dp.toPx()))
        }
    }
    val zero = yOf(0.0)
    when (form) {
        ChartForm.BARS -> points.forEachIndexed { i, p ->
            val w = band * 0.82f
            val x = left + band * i + (band - w) / 2
            val y = yOf(p.value)
            drawRoundRect(ink, Offset(x, minOf(y, zero)), Size(w, abs(zero - y)), CornerRadius(3.dp.toPx()))
        }
        ChartForm.LINE -> {
            val path = Path()
            points.forEachIndexed { i, p ->
                val o = Offset(left + band * (i + 0.5f), yOf(p.value))
                if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            }
            drawPath(path, ink, style = Stroke(2.dp.toPx()))
            points.forEachIndexed { i, p -> drawCircle(ink, 3.dp.toPx(), Offset(left + band * (i + 0.5f), yOf(p.value))) }
        }
        else -> points.forEachIndexed { i, p -> drawCircle(ink, 4.dp.toPx(), Offset(left + band * (i + 0.5f), yOf(p.value))) }
    }
}

/** Labels every so many points, so they do not run into each other. */
private fun labelStep(labels: List<String>, band: Float, measurer: TextMeasurer, style: TextStyle): Int {
    val widest = labels.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    return ceil((widest + 8f) / band).toInt().coerceAtLeast(1)
}

private fun DrawScope.drawBarsAcross(points: List<ChartPoint>, measurer: TextMeasurer, style: TextStyle, ink: Color, grid: Color) {
    val ticks = chartTicks(points.minOf { it.value }, points.maxOf { it.value })
    val low = ticks.first()
    val high = ticks.last()
    val labels = points.map { measurer.measure(it.label, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (size.width * 0.35f).toInt())) }
    val left = labels.maxOf { it.size.width } + 8.dp.toPx()
    val tickHeight = measurer.measure("0", style).size.height.toFloat()
    val bottom = size.height - tickHeight - 4.dp.toPx()
    val right = size.width - 12.dp.toPx()
    fun xOf(v: Double) = (left + (v - low) / (high - low) * (right - left)).toFloat()
    ticks.forEach { tick ->
        val x = xOf(tick)
        drawLine(grid, Offset(x, 0f), Offset(x, bottom), 1.dp.toPx())
        val t = measurer.measure(tickLabel(tick), style)
        drawText(t, topLeft = Offset(x - t.size.width / 2f, bottom + 4.dp.toPx()))
    }
    val band = bottom / points.size
    val zero = xOf(0.0)
    points.forEachIndexed { i, p ->
        val h = band * 0.7f
        val y = band * i + (band - h) / 2
        val x = xOf(p.value)
        drawRoundRect(ink, Offset(minOf(x, zero), y), Size(abs(x - zero), h), CornerRadius(3.dp.toPx()))
        val t = labels[i]
        drawText(t, topLeft = Offset(0f, y + h / 2 - t.size.height / 2f))
    }
}

@Composable
private fun ChartTable(model: ChartModel.Table, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.card_chart_as_table), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
            model.columns.forEachIndexed { c, column ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(column, color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    for (row in model.rows) Text(row[c], color = colors.foreground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                }
            }
        }
        if (model.more > 0) Text(pluralStringResource(Res.plurals.card_chart_more_rows, model.more, model.more), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}
