package com.nadi2.client.ui

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.nadi2.client.ui.components.highlightCode
import com.nadi2.client.ui.components.parseInlineMarkdown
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

    @Test
    fun highlightingKeepsTheCode() {
        val code = "def f(x):\n    # note\n    return x"
        val text = highlightCode(code, LightColors)
        assertEquals(code, text.text)
        assertTrue(text.spanStyles.isNotEmpty())
    }
}
