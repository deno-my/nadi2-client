package com.nadi2.client.data.pages

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ReplyQuote

/** A [passage] of a page that a message is about, or the page as a whole. */
data class PageCitation(val pageId: String, val title: String, val passage: PagePassage? = null)

/** A message about pages as it is sent: the words, and the card in the chat it answers. */
data class CitingMessage(val text: String, val reply: ReplyQuote?)

private val BREAKS = Regex("\r\n?|[\u2028\u2029]")
private val LINE_BREAKS = Regex("[\r\n\u2028\u2029]+")
private val MARKED = Regex("""[\\\[\]]""")

/** Every line inside the quote, so that no words of a page can stand for the person's own. */
internal fun quotePageContent(text: String): String = text.replace(BREAKS, "\n").lineSequence().joinToString("\n") { "> $it" }

/** A link that names the page by its id, which outlives a new title. */
internal fun pageLink(pageId: String, title: String): String =
    "[${title.replace(LINE_BREAKS, " ").replace(MARKED) { "\\" + it.value }}](page:$pageId)"

/**
 * [typed] about [citations]. The chat's own card of the page is answered where it has one and the
 * person [answers] nothing else; otherwise each quote says which page it is from.
 */
fun citingMessage(typed: String, citations: List<PageCitation>, messages: List<ChatMessage>, answers: ReplyQuote? = null, quotesPassages: Boolean = false): CitingMessage {
    if (citations.isEmpty()) return CitingMessage(typed, answers)
    val page = citations.first().takeIf { first -> answers == null && !quotesPassages && citations.all { it.pageId == first.pageId } }
    val card = page?.let { p -> messages.lastOrNull { m -> m.delivery == Delivery.SENT && m.parts.any { it is MessagePart.Page && it.pageId == p.pageId } } }
    val quotes = citations.mapNotNull { cited ->
        val link = pageLink(cited.pageId, cited.title)
        val passage = cited.passage
        when {
            passage == null -> if (card == null) quotePageContent(link) else null
            card == null -> quotePageContent("$link, ${passage.section.name}\n${passage.text}")
            else -> quotePageContent("${passage.section.name}\n${passage.text}")
        }
    }
    val reply = card?.let { ReplyQuote(it.id, page.title, whole = true) } ?: answers
    return CitingMessage((quotes + typed).filter { it.isNotBlank() }.joinToString("\n\n"), reply)
}
