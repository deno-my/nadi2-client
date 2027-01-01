package com.nadi2.client.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.nadi2.client.data.thread.BotTag
import com.nadi2.client.ui.quotes.SHOWN_AS
import com.nadi2.client.ui.quotes.codeSpanAt

private val SCHEMES = listOf("https://", "http://")
private const val ENDS_ADDRESS = "<>\"`|"
private const val TRAILING = ".,;:!?'*"

/**
 * Where the web address written out at [start] of [text] ends, or null where none starts. Only one
 * with its scheme counts, so a file name or a bare domain stays text. The punctuation of the
 * sentence around it is not part of it, but brackets that belong to it are.
 */
internal fun webAddressEnd(text: String, start: Int): Int? {
    val scheme = SCHEMES.firstOrNull { text.startsWith(it, start, ignoreCase = true) } ?: return null
    if (start > 0 && text[start - 1].isLetterOrDigit()) return null
    val host = start + scheme.length
    var round = 0
    var square = 0
    var end = host
    while (end < text.length) {
        when (val c = text[end]) {
            '(' -> round++
            '[' -> square++
            ')' -> if (--round < 0) break
            ']' -> if (--square < 0) break
            else -> if (c.isWhitespace() || c in ENDS_ADDRESS) break
        }
        end++
    }
    while (end > host && text[end - 1] in TRAILING) end--
    return end.takeIf { it > host && text[host].isLetterOrDigit() }
}

/** How a link looks in a message, in [color]. */
internal fun linkStyles(color: Color): TextLinkStyles = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))

/** [text] as it was written, with its web addresses as links in [color], the bots its [tags] name, and its links to pages as their titles, which [openPage] opens. */
internal fun withWebAddresses(text: String, color: Color, tags: List<BotTag> = emptyList(), openPage: ((pageId: String, title: String) -> Unit)? = null): AnnotatedString = webAddresses(text, color, tags, openPage, pages = mayLinkPages(text))

private fun webAddresses(text: String, color: Color, tags: List<BotTag>, openPage: ((String, String) -> Unit)?, pages: Boolean): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val end = if (text[i] == 'h' || text[i] == 'H') webAddressEnd(text, i) else null
        val tag = if (text[i] == '@') tags.indexOfFirst { it.start == i } else -1
        val code = if (tags.isEmpty() && !pages) null else codeSpanAt(text, i)
        val page = if (pages) writtenPageLinkAt(text, i) else null
        if (page != null) {
            val title = AnnotatedString(page.title)
            val source = text.substring(i, page.end)
            if (openPage != null && page.title.isNotBlank()) {
                appendPageLink(page.id, title, color, source, openPage)
            } else {
                val at = length
                append(title)
                addStringAnnotation(SHOWN_AS, source, at, length)
            }
            i = page.end
        } else if (tag >= 0) {
            appendNamedBot(tag, text.substring(i, tags[tag].end))
            i = tags[tag].end
        } else if (code != null) {
            // A name or a page in code is only text, but an address in it is still a link.
            append(webAddresses(text.substring(i, code.end), color, emptyList(), openPage = null, pages = false))
            i = code.end
        } else if (end == null) append(text[i++])
        else {
            val address = text.substring(i, end)
            withLink(LinkAnnotation.Url(address, linkStyles(color))) { append(address) }
            i = end
        }
    }
}
