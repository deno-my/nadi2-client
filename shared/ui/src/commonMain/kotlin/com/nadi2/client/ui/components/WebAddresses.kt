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

/** [text] as it was written, with its web addresses as links in [color] and the bots its [tags] name. */
internal fun withWebAddresses(text: String, color: Color, tags: List<BotTag> = emptyList()): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val end = if (text[i] == 'h' || text[i] == 'H') webAddressEnd(text, i) else null
        val tag = if (text[i] == '@') tags.indexOfFirst { it.start == i } else -1
        val code = if (tags.isEmpty()) null else codeSpanAt(text, i)
        if (tag >= 0) {
            appendNamedBot(tag, text.substring(i, tags[tag].end))
            i = tags[tag].end
        } else if (code != null) {
            // A name in code is only text, but an address in it is still a link.
            append(withWebAddresses(text.substring(i, code.end), color))
            i = code.end
        } else if (end == null) append(text[i++])
        else {
            val address = text.substring(i, end)
            withLink(LinkAnnotation.Url(address, linkStyles(color))) { append(address) }
            i = end
        }
    }
}
