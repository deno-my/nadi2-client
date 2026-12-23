package com.nadi2.client.ui

import com.nadi2.client.ui.drawings.MathSpan
import com.nadi2.client.ui.drawings.mathAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MathSyntaxTest {
    private fun math(text: String, start: Int = 0): MathSpan? = mathAt(text, start)

    @Test
    fun dollarsHoldMathsOnlyWhenNoSpaceIsInsideThem() {
        assertEquals(MathSpan(5, "x^2", false), math("\$x^2\$ is"))
        assertEquals(MathSpan(7, "x^2", true), math("\$\$x^2\$\$"))
        assertEquals(MathSpan(8, "a \\$ b", false), math("\$a \\$ b\$"))
        for (text in listOf("\$5 and \$6", "\$ x\$", "\$x \$", "\$x\$y", "\$x", "\$x\ny\$", "\$\$", "\$\$) x\$\$", "\$\$ x \$\$")) assertNull(math(text), text)
        assertNull(math("5\$x\$", 1))
        assertNull(math("\\\$x\$", 1))
    }

    @Test
    fun bracketsHoldMaths() {
        assertEquals(MathSpan(8, "a\n+b", false), math("\\(a\n+b\\) c"))
        assertEquals(MathSpan(7, "x+", true), math("\\[x+ \\]"))
        for (text in listOf("\\(a", "\\(a \\( b\\)", "\\[ \\]", "\\[x\\] then")) assertNull(math(text), text)
        assertNull(math("so \\[x\\]", 3))
    }

    @Test
    fun aFormulaOnItsOwnLinesIsABlock() {
        val display = "\$\$\nx = 1\n\$\$"
        assertEquals(
            listOf(MdBlock.Paragraph("So:"), MdBlock.Math("x = 1", display), MdBlock.Paragraph("Done.")),
            parseMarkdown("So:\n$display\nDone."),
        )
        assertEquals(listOf(MdBlock.Math("a\n- b", "\\[\na\n- b\n\\]")), parseMarkdown("\\[\na\n- b\n\\]"))
        assertEquals(
            listOf(MdBlock.Paragraph("Here"), MdBlock.Math("x", "\$\$x\$\$"), MdBlock.Paragraph("holds.")),
            parseMarkdown("Here \$\$x\$\$ holds."),
        )
    }

    @Test
    fun whatIsNotFinishedStaysAsItsSource() {
        assertEquals(listOf(MdBlock.Math(null, "\$\$\nx = ")), parseMarkdown("\$\$\nx = "))
        assertEquals(listOf(MdBlock.Code("mermaid", "graph TD", closed = false)), parseMarkdown("```mermaid\ngraph TD"))
        assertEquals(listOf(MdBlock.Paragraph("Use `\$\$x\$\$` for it")), parseMarkdown("Use `\$\$x\$\$` for it"))
    }

    @Test
    fun aFormulasTextIsItsSourceAndAPriceLosesItsBackslash() {
        assertEquals(listOf("Take \$x^2\$ for \$5"), markdownFindSegments("Take \$x^2\$ for \\\$5"))
    }
}
