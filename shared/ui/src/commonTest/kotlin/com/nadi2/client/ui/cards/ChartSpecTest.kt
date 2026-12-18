package com.nadi2.client.ui.cards

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.MessagePart
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ChartSpecTest {
    private val rows = """[{"month":"Jan","visitors":42},{"month":"Feb","visitors":"55"}]"""

    private fun chart(spec: String, data: String = rows) =
        chartModel(MessagePart.Chart("Visitors", Nadi2Json.parseToJsonElement(spec) as JsonObject, Nadi2Json.parseToJsonElement(data) as JsonArray))

    @Test
    fun barsLinesAndDotsAreDrawn() {
        val bars = assertIs<ChartModel.Drawn>(chart("""{"title":"Visitors to George Town","subtitle":"Thousands a month","marks":[{"type":"barY","options":{"x":"month","y":"visitors","fill":"#4269d0","tip":true}},{"type":"ruleY","data":[0]}]}"""))
        assertEquals(ChartForm.BARS, bars.form)
        assertEquals("Visitors to George Town", bars.title)
        assertEquals("Thousands a month", bars.subtitle)
        assertEquals(listOf(ChartPoint("Jan", 42.0), ChartPoint("Feb", 55.0)), bars.points)

        val across = assertIs<ChartModel.Drawn>(chart("""{"marks":[{"type":"barX","options":{"y":"month","x":"visitors"}}]}"""))
        assertEquals(ChartForm.BARS_ACROSS, across.form)
        assertEquals("Visitors", across.title)
        assertEquals(listOf("Jan", "Feb"), across.points.map { it.label })

        assertEquals(ChartForm.LINE, assertIs<ChartModel.Drawn>(chart("""{"marks":[{"type":"lineY","options":{"x":"month","y":"visitors"}},{"type":"dot","options":{"x":"month","y":"visitors"}}]}""")).form)
        assertEquals(ChartForm.DOTS, assertIs<ChartModel.Drawn>(chart("""{"marks":[{"type":"dot","options":{"x":"month","y":"visitors"}}]}""")).form)
    }

    @Test
    fun aMarksOwnRowsAreUsed() {
        val drawn = assertIs<ChartModel.Drawn>(chart("""{"marks":[{"type":"barY","data":[{"k":"A","v":1}],"options":{"x":"k","y":"v"}}]}""", "[]"))
        assertEquals(listOf(ChartPoint("A", 1.0)), drawn.points)
    }

    @Test
    fun anythingElseIsATable() {
        val cases = listOf(
            """{"marks":[{"type":"rectY","transform":{"name":"binX"},"options":{"x":"visitors"}}]}""",
            """{"marks":[{"type":"lineY","options":{"x":"month","y":"visitors","stroke":"month"}}]}""",
            """{"marks":[{"type":"barY","options":{"x":"month","y":"visitors","fx":"month"}}]}""",
            """{"marks":[{"type":"areaY","options":{"x":"month","y":"visitors"}}]}""",
            """{"marks":[{"type":"barY","options":{"x":"month","y":"visitors"}},{"type":"dot","options":{"x":"month","y":"visitors"}}]}""",
            """{"marks":[]}""",
        )
        for (spec in cases) {
            val table = assertIs<ChartModel.Table>(chart(spec), spec)
            assertEquals(listOf("month", "visitors"), table.columns)
            assertEquals(listOf(listOf("Jan", "42"), listOf("Feb", "55")), table.rows)
        }
        // A value that is not a number cannot be drawn.
        assertIs<ChartModel.Table>(chart("""{"marks":[{"type":"barY","options":{"x":"month","y":"visitors"}}]}""", """[{"month":"Jan","visitors":"lots"}]"""))
    }

    @Test
    fun longTablesAreCut() {
        val data = (1..25).joinToString(",", "[", "]") { """{"n":$it}""" }
        val table = assertIs<ChartModel.Table>(chart("""{"marks":[{"type":"cell"}]}""", data))
        assertEquals(MAX_TABLE_ROWS, table.rows.size)
        assertEquals(5, table.more)
    }

    @Test
    fun ticksAreRound() {
        assertEquals(listOf(0.0, 50.0, 100.0), chartTicks(42.0, 88.0))
        assertEquals(listOf(-10.0, 0.0, 10.0), chartTicks(-7.0, 9.0))
        assertEquals("12k", tickLabel(12_000.0))
        assertEquals("2.5", tickLabel(2.5))
        assertEquals("0", tickLabel(-0.0))
    }
}
