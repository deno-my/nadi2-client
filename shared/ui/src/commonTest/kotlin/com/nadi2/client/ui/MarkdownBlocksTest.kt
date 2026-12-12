package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownBlocksTest {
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
    fun anUnclosedFenceRunsToTheEnd() {
        assertEquals(
            listOf(MdBlock.Paragraph("Run this:"), MdBlock.Code("", "ls -la\npwd")),
            parseMarkdown("Run this:\n```\nls -la\npwd"),
        )
    }

    @Test
    fun plainTextIsOneParagraph() {
        assertEquals(listOf(MdBlock.Paragraph("done. i handled: hello")), parseMarkdown("done. i handled: hello"))
        assertEquals(emptyList(), parseMarkdown("  \n\n"))
    }
}
