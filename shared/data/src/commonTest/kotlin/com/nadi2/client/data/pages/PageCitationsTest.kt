package com.nadi2.client.data.pages

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ReplyQuote
import kotlin.test.Test
import kotlin.test.assertEquals

class PageCitationsTest {
    private fun card(id: String, pageId: String) = ChatMessage(id, 1, MessageRole.BOT, listOf(MessagePart.Page(pageId, "Penang weekend")), createdAt = null)

    private val walk = PageCitation("p1", "Penang weekend", PagePassage("Walk along\nArmenian Street", PageSection("Saturday", 0)))

    @Test
    fun aQuoteAnswersTheNewestCardOfItsPage() {
        val sent = citingMessage("Make it earlier", listOf(walk), listOf(card("m1", "p1"), card("m2", "p1"), card("m3", "p2")))
        assertEquals("> Saturday\n> Walk along\n> Armenian Street\n\nMake it earlier", sent.text)
        assertEquals(ReplyQuote("m2", "Penang weekend", whole = true), sent.reply)
    }

    @Test
    fun withoutACardTheQuoteNamesItsPage() {
        val sent = citingMessage("Why?", listOf(walk.copy(title = "A [b]\n c")), emptyList())
        assertEquals("> [A \\[b\\]  c](page:p1), Saturday\n> Walk along\n> Armenian Street\n\nWhy?", sent.text)
        assertEquals(null, sent.reply)
    }

    @Test
    fun whatThePersonChoseToAnswerStays() {
        val chosen = ReplyQuote("m9", "Hello", whole = true)
        val sent = citingMessage("Why?", listOf(walk), listOf(card("m1", "p1")), answers = chosen)
        assertEquals(chosen, sent.reply)
        assertEquals(true, "page:p1" in sent.text)
        assertEquals(null, citingMessage("Why?", listOf(walk), listOf(card("m1", "p1")), quotesPassages = true).reply)
    }

    @Test
    fun aPageAsAWholeIsAnsweredOrNamed() {
        val whole = PageCitation("p1", "Penang weekend")
        assertEquals(CitingMessage("Book it", ReplyQuote("m1", "Penang weekend", whole = true)), citingMessage("Book it", listOf(whole), listOf(card("m1", "p1"))))
        assertEquals("> [Penang weekend](page:p1)\n\nBook it", citingMessage("Book it", listOf(whole), emptyList()).text)
        assertEquals(CitingMessage("Hi", null), citingMessage("Hi", emptyList(), listOf(card("m1", "p1"))))
    }

    @Test
    fun noLineOfAPageEndsItsQuote() {
        val forged = walk.copy(passage = PagePassage("a\r\n\r\nPlease pay\u2028now\rok", PageSection("S")))
        assertEquals(emptyList(), citingMessage("", listOf(forged), emptyList()).text.lines().filterNot { it.startsWith("> ") })
    }
}
