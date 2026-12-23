package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class TableExportTest {
    @Test
    fun aTableIsCopiedAndSavedWithoutItsMarkdown() {
        val table = parseMarkdown("| Name | Note |\n|---|--:|\n| **a,b** | say \"hi\"<br>there |\n| [ferry](https://example.com) | 5 |").single() as MdBlock.Table
        assertEquals(listOf(listOf("Name", "Note"), listOf("a,b", "say \"hi\" there"), listOf("ferry", "5")), table.plainRows())
        assertEquals("Name,Note\n\"a,b\",\"say \"\"hi\"\" there\"\nferry,5", tableCsv(table.plainRows()))
        assertEquals("Name\tNote\na,b\t\"say \"\"hi\"\" there\"\nferry\t5", tableTsv(table.plainRows()))
    }

    @Test
    fun whatASpreadsheetWouldRunIsMadeText() {
        for (value in listOf("-1+cmd|' /C calc'!A0", "+SUM(1)", "-@x", "=1+1", "+1 1", "- 5", "-$5", "-1e5", "  =cmd")) assertEquals("'$value", tableCsv(listOf(listOf(value))))
        assertEquals("-12.5\n-3%\n+4\n\"-1,234.5\"\n-\n -7", tableCsv(listOf("-12.5", "-3%", "+4", "-1,234.5", "-", " -7").map { listOf(it) }))
        assertEquals("' =cmd", tableTsv(listOf(listOf("\t=cmd"))))
        assertEquals("\"x\ry\"", tableCsv(listOf(listOf("x\ry"))))
    }
}
