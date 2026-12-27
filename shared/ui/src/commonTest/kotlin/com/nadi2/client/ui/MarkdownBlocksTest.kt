package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownBlocksTest {
    @Test
    fun aReferenceKeepsItsWordsAndEmptyBracketsStay() {
        val lines = "[1]: https://example.com\n\n"
        fun shown(text: String) = parseMarkdown(lines + text).single()
        assertEquals(MdBlock.Paragraph("[a \\] b](https://example.com)"), shown("[a \\] b][1]"))
        assertEquals(MdBlock.Paragraph("[1](https://example.com), ![1](https://example.com), [] and [x](y)"), shown("[1], ![1], [] and [x](y)"))
        assertEquals(MdBlock.Paragraph("\\[1] [a [1](https://example.com)"), shown("\\[1] [a [1]"))
        assertEquals(MdBlock.Rule, shown("- - -  -"))
        assertEquals(MdBlock.Rule, shown("  ***  "))
    }

    @Test
    fun splitsParagraphsListsCodeAndHeadings() {
        val blocks = parseMarkdown(
            """
            # Plan
            Here is a **simple plan**
            for the week:

            - **Mon** groceries
            - **Wed** gym
              after work
            1. First
            2) Second

            ```python
            def total(items):
                return sum(items)
            ```
            > Keep it simple.
            ---
            More at [example.com](https://example.com).
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                MdBlock.Heading(1, "Plan"),
                MdBlock.Paragraph("Here is a **simple plan**\nfor the week:"),
                MdBlock.Bullets(listOf("**Mon** groceries", "**Wed** gym\nafter work")),
                MdBlock.Numbered(listOf("First", "Second")),
                MdBlock.Code("python", "def total(items):\n    return sum(items)"),
                MdBlock.Quote("Keep it simple."),
                MdBlock.Rule,
                MdBlock.Paragraph("More at [example.com](https://example.com)."),
            ),
            blocks,
        )
    }

    @Test
    fun listsInsideListsKeepTheirLevelsAndNumbers() {
        assertEquals(
            listOf(MdBlock.Nested(listOf(MdItem("Pack", 0, 3), MdItem("socks", 1), MdItem("shoes", 1), MdItem("Go", 0, 4)))),
            parseMarkdown("3. Pack\n   - socks\n   - shoes\n4. Go"),
        )
        assertEquals(listOf(MdBlock.Numbered(listOf("Five", "Six"), start = 5)), parseMarkdown("5. Five\n6. Six"))
        // A year at the start of a line is not a list.
        assertEquals(listOf(MdBlock.Paragraph("It opened in\n2026. We went.")), parseMarkdown("It opened in\n2026. We went."))
    }

    @Test
    fun aHeadingCanBeUnderlinedAndALinkCanNameItsAddressLater() {
        assertEquals(listOf(MdBlock.Heading(1, "Plan"), MdBlock.Paragraph("Text")), parseMarkdown("Plan\n===\nText"))
        assertEquals(listOf(MdBlock.Paragraph("See [the site](https://example.com).")), parseMarkdown("See [the site][1].\n\n[1]: https://example.com"))
    }

    @Test
    fun anUnclosedFenceRunsToTheEnd() {
        assertEquals(
            listOf(MdBlock.Paragraph("Run this:"), MdBlock.Code("", "ls -la\npwd", closed = false)),
            parseMarkdown("Run this:\n```\nls -la\npwd"),
        )
    }

    @Test
    fun plainTextIsOneParagraph() {
        assertEquals(listOf(MdBlock.Paragraph("done. i handled: hello")), parseMarkdown("done. i handled: hello"))
        assertEquals(emptyList(), parseMarkdown("  \n\n"))
    }

    @Test
    fun aTableHasAHeaderAlignmentsAndRows() {
        assertEquals(
            listOf(
                MdBlock.Paragraph("Prices:"),
                MdBlock.Table(
                    header = listOf("Hotel", "Area", "Price", "Note"),
                    alignments = listOf(MdAlign.START, MdAlign.START, MdAlign.END, MdAlign.CENTER),
                    rows = listOf(
                        listOf("**Areca**", "George Town", "320", "`quiet`"),
                        listOf("[Seven](https://example.com)", "", "540", "x"),
                    ),
                ),
                MdBlock.Paragraph("Done."),
            ),
            parseMarkdown(
                """
                Prices:
                | Hotel | Area | Price | Note |
                | --- | :--- | ---: | :-: |
                | **Areca** | George Town | 320 | `quiet` |
                | [Seven](https://example.com) |  | 540 | x |

                Done.
                """.trimIndent(),
            ),
        )
    }

    private fun onlyTable(source: String) = parseMarkdown(source).single() as MdBlock.Table

    @Test
    fun aTableNeedsNoOuterPipes() {
        val table = onlyTable("a | b\n- | -:\n1 | 2")
        assertEquals(listOf("a", "b"), table.header)
        assertEquals(listOf(MdAlign.START, MdAlign.END), table.alignments)
        assertEquals(listOf(listOf("1", "2")), table.rows)
    }

    @Test
    fun rowsAreCutOrFilledToTheHeader() {
        assertEquals(
            listOf(listOf("1", ""), listOf("1", "2")),
            onlyTable("| a | b |\n|---|---|\n| 1 |\n| 1 | 2 | 3 |").rows,
        )
    }

    @Test
    fun anEscapedPipeStaysInItsCell() {
        assertEquals(listOf(listOf("x | y", "`a|b`")), onlyTable("| a | b |\n|---|---|\n| x \\| y | `a\\|b` |").rows)
    }

    @Test
    fun aLineBreakTagBreaksTheLineInACell() {
        assertEquals(listOf(listOf("one\ntwo\nthree")), onlyTable("| a |\n|---|\n| one<br>two <br/> three |").rows)
    }

    @Test
    fun aTableEndsWhereAnotherBlockStarts() {
        val blocks = parseMarkdown("| a | b |\n|---|---|\n| 1 | 2 |\n- item\n\n| c |\n|---|\n# Title")
        assertEquals(
            listOf(
                MdBlock.Table(listOf("a", "b"), listOf(MdAlign.START, MdAlign.START), listOf(listOf("1", "2"))),
                MdBlock.Bullets(listOf("item")),
                MdBlock.Table(listOf("c"), listOf(MdAlign.START), emptyList()),
                MdBlock.Heading(1, "Title"),
            ),
            blocks,
        )
    }

    @Test
    fun pipesWithoutADelimiterRowAreText() {
        // Also how a table looks before its second line has arrived.
        assertEquals(listOf(MdBlock.Paragraph("| a | b |")), parseMarkdown("| a | b |"))
        assertEquals(listOf(MdBlock.Paragraph("| a | b |\n| --- |")), parseMarkdown("| a | b |\n| --- |"))
        assertEquals(listOf(MdBlock.Paragraph("yes | no"), MdBlock.Rule), parseMarkdown("yes | no\n---"))
    }

    @Test
    fun aTableInsideACodeBlockIsCode() {
        assertEquals(listOf(MdBlock.Code("", "| a |\n|---|")), parseMarkdown("```\n| a |\n|---|\n```"))
    }
}
