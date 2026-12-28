package com.nadi2.client.ui.quotes

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.markdownServerTexts
import com.nadi2.client.ui.theme.LightColors
import kotlin.test.Test
import kotlin.test.assertEquals

class QuotableTextTest {
    private fun drawn(source: String, part: Int, index: Int) = parseInlineMarkdown(source, LightColors, FontFamily.Monospace).placed(TextPlace(part, index))

    @Test
    fun whatIsDrawnAsAPictureInsideTheSelectionIsQuotedAsItsSource() {
        val source = "The sum:\n\n\$\$x^2\$\$\n\nis **known**."
        assertEquals(listOf("The sum:", "\$\$x^2\$\$", "is known."), markdownServerTexts(source))
        val selected = listOf(drawn("The sum:", 0, 0), drawn("is **known**.", 0, 2))
        assertEquals(listOf("The sum:\n\$\$x^2\$\$\nis known."), passagesOf(selected) { markdownServerTexts(source) })
    }

    @Test
    fun eachPartOfTheMessageIsAPassageAndTextWithoutAPlaceIsNone() {
        val selected = listOf(drawn("one", 0, 0), drawn("two", 0, 1), AnnotatedString("A notice"), drawn("three", 2, 0))
        assertEquals(listOf("one\ntwo", "three"), passagesOf(selected) { emptyList() })
        assertEquals(emptyList(), passagesOf(listOf(AnnotatedString("A notice"))) { emptyList() })
        assertEquals(emptyList(), passagesOf(listOf(AnnotatedString(""))) { emptyList() })
    }

    @Test
    fun aPartOfAWordKeepsOnlyWhatIsSelected() {
        val text = drawn("Run `npm test` and *then* go", 0, 0)
        assertEquals("Run  npm test  and *then* go", text.text)
        assertEquals("Run npm test and then go", text.asServerShows())
        assertEquals("test and the", text.subSequence(9, 23).asServerShows())
        assertEquals("Run npm test and *then* go", text.withoutPadding())
    }
}
