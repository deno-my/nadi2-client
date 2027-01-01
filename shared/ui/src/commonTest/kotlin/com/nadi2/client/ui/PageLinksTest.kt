package com.nadi2.client.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.ui.components.pageIdOf
import com.nadi2.client.ui.components.pageLinksAsTitles
import com.nadi2.client.ui.components.parseInlineMarkdown
import com.nadi2.client.ui.components.withWebAddresses
import com.nadi2.client.ui.quotes.asServerShows
import com.nadi2.client.ui.quotes.withoutPadding
import com.nadi2.client.ui.theme.LightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `[title](page:<id>)` in a message, by the same rules as the web app. */
class PageLinksTest {
    private val opened = mutableListOf<Pair<String, String>>()
    private val open: (String, String) -> Unit = { id, title -> opened += id to title }

    private fun reply(source: String, open: ((String, String) -> Unit)? = this.open) = parseInlineMarkdown(source, LightColors, FontFamily.Monospace, openPage = open)
    private fun own(source: String, open: ((String, String) -> Unit)? = this.open) = withWebAddresses(source, LightColors.link, openPage = open)
    private fun AnnotatedString.links() = getLinkAnnotations(0, length).map { it.item }

    @Test
    fun anIdIsLettersDigitsUnderscoresAndHyphensAndAtMost64() {
        for (id in listOf("p", "cm1_A-9", "a".repeat(64))) assertEquals(id, pageIdOf("page:$id"))
        for (id in listOf("", "a".repeat(65), "a/b", "a b", "a.b", "é", "a?x=1", "a\n")) assertNull(pageIdOf("page:$id"), id)
        assertNull(pageIdOf("PAGE:p1"))
    }

    @Test
    fun aTitleOpensItsPage() {
        for (text in listOf(reply("See **[Q3 \\[draft\\]](page:p_2-x)** now"), own("See [Q3 \\[draft\\]](page:p_2-x) now"))) {
            opened.clear()
            assertEquals("See Q3 [draft] now", text.withoutPadding())
            val link = text.links().single() as LinkAnnotation.Clickable
            link.linkInteractionListener!!.onClick(link)
            assertEquals(listOf("p_2-x" to "Q3 [draft]"), opened.toList())
        }
    }

    @Test
    fun aBadIdOrNoWayToOpenPagesLeavesTheTitle() {
        for (bad in listOf("page:a/b", "page:", "page:${"a".repeat(65)}", "page:bad id", "PAGE:p1", "Page:x", "<page:bad id>", " page:a.b ")) {
            val text = reply("See [Plan]($bad) now")
            assertEquals("See Plan now", text.text, bad)
            assertEquals(emptyList(), text.links(), bad)
        }
        for (text in listOf(reply("See [Plan](page:p1) now", null), own("See [Plan](page:p1) now", null))) {
            assertEquals("See Plan now", text.text)
            assertEquals(emptyList(), text.links())
        }
        assertEquals(emptyList(), reply("![Plan](page:p1)").links())
    }

    @Test
    fun webLinksAndCodeStayAsTheyAre() {
        val text = reply("[docs](https://example.com) and `[a](page:p1)`")
        assertEquals("https://example.com", (text.links().single() as LinkAnnotation.Url).url)
        assertTrue("[a](page:p1)" in text.text)
        val mine = own("https://example.com and `[a](page:p1)`")
        assertEquals("https://example.com and `[a](page:p1)`", mine.text)
        assertEquals("https://example.com", (mine.links().single() as LinkAnnotation.Url).url)
    }

    @Test
    fun aHalfWrittenLinkIsNoLink() {
        val whole = "See [Weekly plan](page:abc)"
        for (length in 0 until whole.length) assertEquals(emptyList(), reply(whole.take(length)).links(), whole.take(length))
        assertEquals(1, reply(whole).links().size)
    }

    /** The server looks for a passage in a bot's words as shown, and in a person's as they were written. */
    @Test
    fun aQuoteIsWhatTheServerHas() {
        assertEquals("See Plan now", reply("See [Plan](page:p1) now").asServerShows())
        assertEquals("See [Plan](page:p1) now", own("See [Plan](page:p1) now").asServerShows())
    }

    @Test
    fun shortTextHasTheTitle() {
        assertEquals("Use `[a](page:p1)`, see c and [x](page:bad id)", pageLinksAsTitles("Use `[a](page:p1)`, see [c](page:p3) and [x](page:bad id)"))
        val said = { role: MessageRole -> ChatMessage("m", 1, role, listOf(MessagePart.Text("Made [Q3 \\[draft\\]](page:p1) for you")), createdAt = null) }
        for (role in listOf(MessageRole.BOT, MessageRole.USER)) assertEquals("Made Q3 [draft] for you", said(role).quote()?.text, "$role")
        for (role in listOf(MessageRole.BOT, MessageRole.USER)) {
            assertEquals(1, findCount(findSegments(said(role)), "made q3 [draft] for"), "$role")
            assertEquals(0, findCount(findSegments(said(role)), "page:"), "$role")
        }
    }
}
