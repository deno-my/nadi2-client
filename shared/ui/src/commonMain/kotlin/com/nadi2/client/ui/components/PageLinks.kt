package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.quotes.SHOWN_AS
import com.nadi2.client.ui.quotes.codeSpanAt
import com.nadi2.client.ui.quotes.withoutPadding
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_open
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * Links to pages in a message, written `[title](page:<id>)`: the page's icon and its title, which open
 * the page in the app as its card does. The address means nothing outside the app, so it is never
 * given to the browser.
 */

private const val SCHEME = "page:"
private val PAGE_ADDRESS = Regex("page:([A-Za-z0-9_-]{1,64})")

/** One in a person's own words, where only brackets and `\` are escaped. The limit fits any title. */
private val WRITTEN_LINK = Regex("""\[((?:\\[\\\[\]]|[^\\\[\]\n]){0,400})]\(page:([A-Za-z0-9_-]{1,64})\)""")
private val ESCAPED = Regex("""\\([\\\[\]])""")

/** Marks a title in the drawn text, with the page's id. */
private const val PAGE = "nadi2.page"
private const val PAGE_ICON = "nadi2.pageIcon"

/** Whether [address] is meant to be a page's, also when it is not a right one. */
internal fun isPageAddress(address: String): Boolean = address.trimStart().startsWith(SCHEME, ignoreCase = true)

/** The page [address] leads to; null when it is not a right one. */
internal fun pageIdOf(address: String): String? = PAGE_ADDRESS.matchEntire(address)?.groupValues?.get(1)

/** A link to a page in a person's own words, which runs to [end]. */
internal data class WrittenPageLink(val id: String, val title: String, val end: Int)

/** Whether [text] can have a link to a page, which saves looking for one. */
internal fun mayLinkPages(text: String): Boolean = "](page:" in text

internal fun writtenPageLinkAt(text: String, start: Int): WrittenPageLink? {
    if (text[start] != '[') return null
    val found = WRITTEN_LINK.matchAt(text, start) ?: return null
    return WrittenPageLink(found.groupValues[2], found.groupValues[1].replace(ESCAPED, "$1"), found.range.last + 1)
}

/** [text] with its links to pages as their titles, for a place that shows it short. Code stays as it is written. */
internal fun pageLinksAsTitles(text: String): String {
    if (!mayLinkPages(text)) return text
    return buildString {
        var i = 0
        while (i < text.length) {
            val code = codeSpanAt(text, i)
            val link = writtenPageLinkAt(text, i)
            when {
                code != null -> append(text, i, code.end).also { i = code.end }
                link != null -> append(link.title).also { i = link.end }
                else -> append(text[i++])
            }
        }
    }
}

/** Opens a page as its card does, always the same function; null where pages cannot be opened. */
@Composable
internal fun rememberOpenPage(): ((pageId: String, title: String) -> Unit)? {
    val open = LocalOpenPage.current
    val latest by rememberUpdatedState(open)
    val stable: (String, String) -> Unit = remember { { id, title -> latest?.invoke(id, title) } }
    return if (open == null) null else stable
}

/**
 * Adds the [title] of page [id] as a link that calls [open], with room for the icon before it. [source]
 * is what the server has in its place, when that is not the title. [pageLinks] draws it.
 */
internal fun AnnotatedString.Builder.appendPageLink(id: String, title: AnnotatedString, focus: Color, source: String? = null, open: (pageId: String, title: String) -> Unit) {
    val at = length
    val name = title.withoutPadding().trim()
    withLink(LinkAnnotation.Clickable(id, TextLinkStyles(focusedStyle = SpanStyle(background = focus.copy(alpha = 0.35f)))) { open(id, name) }) {
        appendInlineContent(PAGE_ICON, " ")
        append(title)
    }
    addStringAnnotation(SHOWN_AS, "", at, at + 1)
    if (source != null) addStringAnnotation(SHOWN_AS, source, at + 1, length)
    addStringAnnotation(PAGE, id, at + 1, length)
}

/** What a `Text` with links to pages needs: its [modifier], its [content], and its [layout] once it has one. */
internal class PageLinks(val modifier: Modifier, val content: Map<String, InlineTextContent>, private val laidOut: (TextLayoutResult) -> Unit) {
    fun layout(result: TextLayoutResult) = laidOut(result)

    companion object {
        val None = PageLinks(Modifier, emptyMap()) {}
    }
}

private class Laid {
    var out by mutableStateOf<TextLayoutResult?>(null)
}

/** How the links to pages in [text] are drawn in [style] and [ink]. A screen reader has an action for each, as it reads the text as one. */
@Composable
internal fun pageLinks(text: AnnotatedString, style: TextStyle, ink: Color): PageLinks {
    val titles = remember(text) { text.getStringAnnotations(PAGE, 0, text.length) }
    val open = rememberOpenPage()
    if (titles.isEmpty() || open == null) return PageLinks.None
    val laid = remember { Laid() }
    val line = ink.copy(alpha = if (Nadi2Theme.isDesktop) 0.1f else 0.3f)
    val actions = titles.map {
        val title = text.subSequence(it.start, it.end).withoutPadding().trim()
        CustomAccessibilityAction(stringResource(Res.string.page_open, title)) { open(it.item, title); true }
    }
    val fontSize = with(LocalDensity.current) { style.fontSize.toDp() }
    val icon = InlineTextContent(Placeholder((ICON_WIDTH + ICON_GAP).em, ICON_HEIGHT.em, PlaceholderVerticalAlign.AboveBaseline)) {
        val rightToLeft = laid.out?.takeIf { it.layoutInput.text.length >= titles[0].end }?.getParagraphDirection(titles[0].start) == ResolvedTextDirection.Rtl
        Box(Modifier.fillMaxSize().offset(y = fontSize * ICON_DROP), contentAlignment = if (rightToLeft) AbsoluteAlignment.TopRight else AbsoluteAlignment.TopLeft) {
            PageIcon(fontSize * ICON_WIDTH)
        }
    }
    return PageLinks(
        Modifier.drawBehind { laid.out?.let { layout -> for (title in titles) underline(layout, title.start, title.end, line) } }.semantics { customActions = actions },
        mapOf(PAGE_ICON to icon),
    ) { laid.out = it }
}

/** In ems, as the web has them: the icon a little taller than the letters, and its foot a little under the line. */
private const val ICON_HEIGHT = 1.0625f
private const val ICON_WIDTH = 0.85f
private const val ICON_GAP = 0.4375f
private const val ICON_DROP = 0.125f

/** A fainter line than `TextDecoration.Underline` has, which is always as dark as the letters. */
private fun DrawScope.underline(layout: TextLayoutResult, start: Int, end: Int, color: Color) {
    // The layout of the text before, while this one is not laid out yet.
    if (end > layout.layoutInput.text.length) return
    for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
        val from = maxOf(start, layout.getLineStart(line))
        val to = minOf(end, layout.getLineEnd(line, visibleEnd = true))
        if (from >= to) continue
        val words = layout.getPathForRange(from, to).getBounds()
        val y = layout.getLineBaseline(line) + 3.dp.toPx()
        drawLine(color, Offset(words.left, y), Offset(words.right, y), strokeWidth = 1.dp.toPx())
    }
}
