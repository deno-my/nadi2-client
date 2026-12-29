package com.nadi2.client.computer.live

import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

/** The rows of Live Assist, read back the way the server does (`control-rows.ts`). */
class LiveRowsTest {
    /** What a control is, the row for it, and the name the server has to find in it. The server's own reader was run on the same file. */
    @Serializable
    private class Example(val role: String, val name: String, val row: String, val label: String?, val value: String = "", val focused: Boolean = false)

    private data class Read(val element: Int, val role: String, val label: String?)

    private fun control(role: String, name: String, value: String = "", focused: Boolean = false) =
        UiControl("11/1", role, name, value, ControlBounds(0, 0, 1, 1), editable = false, focused = focused)

    private fun rows(controls: List<UiControl>, truncated: Boolean = false) = LiveRows.of(UiTree.Full(1, controls, truncated))

    /** The server's reader, line by line. */
    private fun read(tree: String): List<Read> = tree.split("\n").mapNotNull { line ->
        val (number, role, rest) = Regex("""^\s*- \[(\d+)] (\S+)(.*)$""").find(line)?.destructured ?: return@mapNotNull null
        val field = Regex("AXComboBox|AXTextField|AXSearchField|AXCheckBox").matches(role)
        val raw = rest.trimStart()
        val quoted = if (field) raw.replace(Regex("""^=\s*"(?:[^"\\]|\\.)*"\s+"""), "") else raw
        val label = when {
            (role == "AXButton" || field) && quoted.startsWith("(") -> Regex("""^\(([^()\[\]]+)\)(?=\s*\[|$)""").find(quoted)?.groupValues?.get(1)
            quoted.startsWith("\"") -> {
                val literal = Regex(""""(?:[^"\\]|\\.)*"(?=\s|$)""").matchAt(quoted, 0)?.value ?: return@mapNotNull null
                Json.parseToJsonElement(literal).jsonPrimitive.content
            }
            else -> null
        }
        Read(number.toInt(), role.removePrefix("AX"), label)
    }

    @Test
    fun theServerFindsEachNumberRoleAndName() {
        val examples = Json.decodeFromString<List<Example>>(javaClass.getResource("/live-rows.json")!!.readText())
        val rows = rows(examples.map { control(it.role, it.name, it.value, it.focused) })
        assertTrue(rows.complete)
        assertEquals(examples.map { it.row }, rows.text.split("\n"))
        val expected = examples.mapIndexed { number, it -> Read(number, it.role.ifEmpty { "AXUnknown" }.removePrefix("AX"), it.label) }
        assertEquals(expected, read(rows.text))
    }

    /** The examples in the server's own tests, so that the reader above is a fair one. */
    @Test
    fun theReaderHereReadsTheServersOwnExamples() {
        val examples = mapOf(
            """- [1] AXButton "Green"""" to Read(1, "Button", "Green"),
            """- [5] AXTextField = "Enter your recommendation" (Recommendation) [actions=[confirm]]""" to Read(5, "TextField", "Recommendation"),
            """- [1] AXTextField (Supplier)""" to Read(1, "TextField", "Supplier"),
            """- [1] AXComboBox = "Archive" (Search mail) [actions=[press]]""" to Read(1, "ComboBox", "Search mail"),
            """    - [1] AXButton (7) [id=Seven actions=[press]]""" to Read(1, "Button", "7"),
            """- [2] AXButton "Do [1]"""" to Read(2, "Button", "Do [1]"),
            """- [1] AXTextArea = "old"""" to Read(1, "TextArea", null),
            """- [1] AXButton""" to Read(1, "Button", null),
        )
        for ((row, expected) in examples) assertEquals(listOf(expected), read(row))
    }

    @Test
    fun aWindowThatIsNotAllThereSaysSoAndNoRowIsCutInTheMiddle() {
        val many = rows(List(401) { control("AXButton", "A") })
        assertFalse(many.complete)
        assertEquals(400, many.text.lines().size)
        val long = rows(List(100) { control("AXStaticText", "x".repeat(1_000)) })
        assertFalse(long.complete)
        assertTrue(long.text.length <= 40_000)
        assertEquals(long.text.lines().size, read(long.text).count { it.label?.length == 1_000 })
        assertFalse(rows(listOf(control("AXButton", "A")), truncated = true).complete)
        assertEquals(LiveRows("", true), rows(emptyList()))
    }
}
