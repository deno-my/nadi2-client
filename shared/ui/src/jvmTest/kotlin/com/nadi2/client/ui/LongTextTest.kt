package com.nadi2.client.ui

import com.nadi2.client.ui.files.isNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Java's patterns call themselves for each letter of some groups. The packaged app draws on a thread with a stack of 512 kB. */
class LongTextTest {
    private fun <T> onTheAppsStack(work: () -> T): T {
        var result: Result<T>? = null
        Thread(null, { result = runCatching(work) }, "drawing", 512L * 1024).run {
            start()
            join()
        }
        return result!!.getOrThrow()
    }

    private fun failure(line: String) = onTheAppsStack { runCatching { parseMarkdown("[1]: https://example.com\n\n$line") }.exceptionOrNull() }

    @Test
    fun aLongTextInBracketsIsDrawn() {
        val words = "lorem ipsum \\] ".repeat(2_000).trim()
        val blocks = onTheAppsStack { parseMarkdown("[1]: https://example.com\n\n[$words][1] and [$words") }
        assertEquals(listOf<MdBlock>(MdBlock.Paragraph("[$words](https://example.com) and [$words")), blocks)
    }

    @Test
    fun noLongLineOfMarksIsTooMuch() {
        for (mark in listOf("-", "- ", "* ", "_", "#", "# ", "=", "`", "~", ">", "> ", "|", "|-", "[", "]", "[a]", "[a][", "\\", "\\a", "[\\a", "1.", "1. ", "$", " ", "<br>", "a ", "!", "(", "\"a"))
            assertNull(failure(mark.repeat(20_000 / mark.length)), "“$mark” over and over")
    }

    @Test
    fun aLongCellIsNoNumber() {
        assertTrue(onTheAppsStack { listOf("1", "-1,234.50", "12%", ".5").all(::isNumber) })
        assertFalse(onTheAppsStack { isNumber("1." + "1.".repeat(10_000) + "1") })
    }
}
