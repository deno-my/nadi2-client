package com.nadi2.client.data.artifacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TableTextTest {
    private fun table(text: String, tabs: Boolean = false) = TableText.read(text.encodeToByteArray(), tabs)

    private fun rows(text: String, tabs: Boolean = false) = table(text, tabs)?.let { listOf(it.header) + it.rows }

    @Test
    fun readsCellsInQuotesPastAByteOrderMarkAndAStrayQuote() {
        assertEquals(listOf(listOf("name, full", "size"), listOf("Pipe", "5\" wide")), rows("\uFEFF\"name, full\",size\nPipe,5\" wide"))
        assertEquals(listOf(listOf("a", "b"), listOf("He said \"hi\"", "")), rows("a,b\n\"He said \"\"hi\"\"\","))
        assertEquals(listOf(listOf("a", "b"), listOf("xy", "z")), rows("a,b\n\"x\"y,z"))
        assertEquals(listOf(listOf("a,b", "c")), rows("a,b\tc", tabs = true))
    }

    @Test
    fun aLineBreakInACellStaysInIt() {
        for (end in listOf("\n", "\r\n", "\r")) assertEquals(listOf(listOf("note", "n"), listOf("one${end}two", "1"), listOf("three", "2")), rows("note,n$end\"one${end}two\",1${end}three,2$end"))
    }

    @Test
    fun semicolonsPartTheCellsOnlyWhereTheTitlesHaveNoCommaBetweenThem() {
        assertEquals(listOf(listOf("Name", "Preis, netto"), listOf("Apfel", "1,50")), rows("Name;\"Preis, netto\"\nApfel;1,50"))
        assertEquals(listOf(listOf("Tags (a; b; c)", "Size;\nunit"), listOf("x;y", "2")), rows("Tags (a; b; c),\"Size;\nunit\"\nx;y,2"))
        assertEquals(listOf("Size 5\"", "Note"), table("Size 5\",Note\n1,\"a;b\"")?.header)
        assertEquals(listOf("say \"a, b\"", "c"), table("\"say \"\"a, b\"\"\";c\n1;2")?.header)
        assertEquals(listOf("a;b", "c"), table("a;b\tc", tabs = true)?.header)
    }

    @Test
    fun everyColumnHasATitleAndEmptyRowsStayInTheirPlace() {
        assertEquals(TableText(listOf("Statement", "", ""), listOf(listOf("1", "2", "3"), listOf(""), listOf("4"))), table("Statement\n1,2,3\n\n4\n\n\n"))
    }

    @Test
    fun aFileWithoutWordsOrThatIsNoTextIsNoTable() {
        for (text in listOf("", "\uFEFF", "\n\n", ",,\n ,,\n")) assertNull(table(text), text)
        assertNull(TableText.read(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 0), tabs = false), "a spreadsheet's own file")
        assertNull(TableText.read(byteArrayOf(-1, -2, 0x61, 0, 0x2C, 0), tabs = false), "text of another kind")
        assertNotNull(TableText.read("caf".encodeToByteArray() + byteArrayOf(-23) + ",b".encodeToByteArray(), tabs = false), "one odd letter does not matter")
    }

    @Test
    fun stopsAtTwoThousandRowsUnderTheTitles() {
        val fits = table("n\n" + "1\n".repeat(2_000))!!
        assertEquals(2_000, fits.rows.size)
        assertFalse(fits.cut.any)
        val long = table("n\n" + "1\n".repeat(2_001))!!
        assertEquals(2_000, long.rows.size)
        assertEquals(TableText.Cut(rows = true), long.cut)
    }

    @Test
    fun stopsAtTwoHundredColumns() {
        val fits = table("h\n" + ",".repeat(198) + "x")!!
        assertEquals(199, fits.header.size)
        assertFalse(fits.cut.any)
        val wide = table("h\n1" + ",1".repeat(500))!!
        assertEquals(200, wide.header.size)
        assertEquals(200, wide.rows.single().size)
        assertEquals(TableText.Cut(columns = true), wide.cut)
    }

    @Test
    fun stopsAtFortyThousandCells() {
        val row = "1,".repeat(199) + "1\n"
        assertFalse(table(row.repeat(200))!!.cut.any)
        val dense = table(row.repeat(240))!!
        assertEquals(199, dense.rows.size, "with the titles these are 40,000")
        assertEquals(TableText.Cut(rows = true), dense.cut)
    }

    @Test
    fun readsTheFirstHundredThousandCharactersAndDropsTheHalfRowAtTheCut() {
        val note = "x".repeat(30_000)
        val cut = table("id,note\n1,$note\n2,$note\n3,$note\n4,$note\n")!!
        assertEquals(listOf("1", "2", "3"), cut.rows.map { it[0] })
        assertTrue(cut.rows.all { it[1] == note }, "no cell is cut in the middle")
        assertEquals(TableText.Cut(rows = true), cut.cut)

        val exact = "a,b\n" + "x".repeat(TableText.MAX_CHARS - 6) + ",y"
        assertEquals(TableText.MAX_CHARS, exact.length)
        assertFalse(table(exact)!!.cut.any)
        assertEquals(0, table(exact + "z")!!.rows.size)
    }

    @Test
    fun theOnlyRowStaysAlsoWhenItIsCut() {
        val one = table("é".repeat(TableText.MAX_CHARS + 5))!!
        assertEquals("é".repeat(TableText.MAX_CHARS), one.header.single())
        assertTrue(one.cut.rows)
        assertEquals("a" + "😀".repeat(49_999), table("a" + "😀".repeat(50_100))!!.header.single(), "no letter is cut in two")
    }

    @Test
    fun theStartOfALargeFileIsEnoughToReadIt() {
        // Three bytes to a letter, the most there is, and the file goes on after it.
        val start = "\uFEFF" + "語,語\n".repeat(40_000)
        val bytes = start.encodeToByteArray().copyOf(TableText.MAX_BYTES)
        val table = TableText.read(bytes, tabs = false)!!
        assertEquals(TableText.MAX_ROWS, table.rows.size)
        assertTrue(table.cut.rows)
        assertEquals("語".repeat(TableText.MAX_CHARS), TableText.read(("\uFEFF" + "語".repeat(110_000)).encodeToByteArray().copyOf(TableText.MAX_BYTES), tabs = false)!!.header.single())
    }
}
