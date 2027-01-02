package com.nadi2.client.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.nadi2.client.ui.components.highlightCode
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.components.withWebAddresses
import com.nadi2.client.ui.theme.LightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarkdownTest {
    @Test
    fun boldCodeAndLinksLoseTheirMarks() {
        val text = parseInlineMarkdown("A **simple** plan, `run()` and [the meals](https://example.com/m).", LightColors, FontFamily.Monospace)
        // Inline code keeps a space either side, which pads its grey background.
        assertEquals("A simple plan,  run()  and the meals.", text.text)
        val bold = text.spanStyles.single { it.item.fontWeight == FontWeight.SemiBold || it.item.fontWeight == FontWeight.Bold }
        assertEquals("simple", text.text.substring(bold.start, bold.end))
        val link = text.getLinkAnnotations(0, text.length).single()
        assertEquals("https://example.com/m", (link.item as LinkAnnotation.Url).url)
        assertEquals("the meals", text.text.substring(link.start, link.end))
    }

    @Test
    fun unclosedMarksStayAsText() {
        assertEquals("2 ** 3 and `x", parseInlineMarkdown("2 ** 3 and `x", LightColors, FontFamily.Monospace).text)
    }

    private fun AnnotatedString.links() = getLinkAnnotations(0, length).map { (it.item as LinkAnnotation.Url).url }

    @Test
    fun webAddressesWrittenOutAreLinks() {
        val source = "See http://example.test and **https://example.com/a?b=1**, or (HTTPS://example.com/foo_(bar))."
        val bot = parseInlineMarkdown(source, LightColors, FontFamily.Monospace)
        val addresses = listOf("http://example.test", "https://example.com/a?b=1", "HTTPS://example.com/foo_(bar)")
        assertEquals(addresses, bot.links())
        val own = withWebAddresses(source, LightColors.foreground)
        assertEquals(source, own.text)
        assertEquals(addresses, own.links())
        assertEquals(listOf("https://nadi.bot/invite/a_b-C"), withWebAddresses("https://nadi.bot/invite/a_b-C", LightColors.link).links())
    }

    @Test
    fun fileNamesBareDomainsAndOtherSchemesStayText() {
        val source = "setup.py notes.md example.com www.example.com ftp://example.com //example.com javascript:alert(1) https:// xhttps://example.com `https://example.com`"
        assertEquals(emptyList(), parseInlineMarkdown(source, LightColors, FontFamily.Monospace).links())
    }

    @Test
    fun highlightingKeepsTheCode() {
        val code = "def f(x):\n    # note\n    return x"
        val text = highlightCode(code, LightColors)
        assertEquals(code, text.text)
        assertTrue(text.spanStyles.isNotEmpty())
    }

    /** A file can hold anything, and each of these took minutes or ran out of stack. */
    @Test
    fun aFileMadeToBeSlowIsReadToo() {
        for (text in listOf("[".repeat(50_000), "\\[ x\n".repeat(5_000), "\\[ \\[ a \\]\n".repeat(5_000), "\\[".repeat(25_000), "<!--".repeat(10_000), "<a" + " b".repeat(40_000))) {
            assertTrue(markdownFindSegments(text).isNotEmpty(), text.take(8))
        }
    }

    @Test
    fun aFormulaOverLinesAndACommentEndWhereTheyDid() {
        assertEquals(listOf(MdBlock.Math("a\nb", "\\[ a\nb \\]"), MdBlock.Paragraph("after")), parseMarkdown("\\[ a\nb \\]\nafter"))
        assertEquals("one  two", markdownFindSegments("one <!-- a > b --> two").single())
        assertEquals("one  two", markdownFindSegments("one <a b=\"c\" d/> two").single())
    }
}
