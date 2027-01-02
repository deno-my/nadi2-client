package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import com.nadi2.client.ui.LocalFindMarks
import com.nadi2.client.ui.findMarked
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.BotTag
import com.nadi2.client.ui.LocalFindTint
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copy_code
import com.nadi2.client.ui.resources.chat_new
import com.nadi2.client.ui.resources.chat_new_messages
import com.nadi2.client.ui.resources.chat_page
import com.nadi2.client.ui.resources.chat_tool_done
import com.nadi2.client.ui.resources.chat_tool_failed
import com.nadi2.client.ui.resources.page_open
import com.nadi2.client.ui.resources.page_updated
import com.nadi2.client.ui.drawings.appendFormula
import com.nadi2.client.ui.drawings.formulaContent
import com.nadi2.client.ui.drawings.mathAt
import com.nadi2.client.ui.quotes.MAX_CITES
import com.nadi2.client.ui.quotes.SHOWN_AFTER
import com.nadi2.client.ui.quotes.SHOWN_AS
import com.nadi2.client.ui.quotes.SHOWN_BEFORE
import com.nadi2.client.ui.quotes.TextPlace
import com.nadi2.client.ui.quotes.asServerShows
import com.nadi2.client.ui.quotes.codeSpanAt
import com.nadi2.client.ui.quotes.emphasisMarks
import com.nadi2.client.ui.quotes.entityAt
import com.nadi2.client.ui.quotes.htmlEnd
import com.nadi2.client.ui.quotes.isAddressBracket
import com.nadi2.client.ui.quotes.isEscape
import com.nadi2.client.ui.quotes.linkAt
import com.nadi2.client.ui.quotes.placed
import com.nadi2.client.ui.resources.card_show_less
import com.nadi2.client.ui.resources.chat_show_more
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The quiet line that names the day and time above a run of messages, such as "Today 09:30". */
@Composable
fun DateSeparator(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.caption)
    }
}

/** The line over the first message that is new since the chat was last read. */
@Composable
fun UnreadDivider(modifier: Modifier = Modifier) {
    val color = Nadi2Theme.colors.unread
    val ink = Nadi2Theme.colors.link
    val said = stringResource(Res.string.chat_new_messages)
    Row(
        modifier.fillMaxWidth().padding(vertical = 6.dp).clearAndSetSemantics { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = color.copy(alpha = 0.5f))
        Text(
            stringResource(Res.string.chat_new).uppercase(),
            color = ink,
            style = Nadi2Theme.type.footnote.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
        )
        HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = color.copy(alpha = 0.5f))
    }
}

/**
 * Your own message: right-aligned, in [colors] (the bot's colour in a bot's chat, the neutral
 * grey in a group, see [com.nadi2.client.ui.theme.userBubbleColors]), at most 82% of the width
 * on touch, and 70% on desktop up to 624 points, with what it quotes [above] its text. [copyText] gives it the message menu, which copies that.
 * The bots its text names are [tags], and [onOpenBot] opens one. Another person's in a group is not [atEnd]: it has the side and the size of a [BotBubble].
 */
@Composable
fun UserBubble(
    text: String,
    colors: BubbleColors,
    modifier: Modifier = Modifier,
    copyText: String? = null,
    tags: List<BotTag> = emptyList(),
    onOpenBot: ((botId: String) -> Unit)? = null,
    atEnd: Boolean = true,
    above: (@Composable () -> Unit)? = null,
) {
    val dimens = Nadi2Theme.dimens
    val selection = LocalTextSelectionColors.current
    val selected = remember(colors, selection) { colors.highlight?.let { TextSelectionColors(handleColor = selection.handleColor, backgroundColor = it) } ?: selection }
    BubbleSlot(if (atEnd) dimens.userBubbleMaxFraction else dimens.botBubbleMaxFraction, atEnd, copyText, modifier) {
        CompositionLocalProvider(LocalTextSelectionColors provides selected, LocalFindTint provides colors.highlight) {
            Column(
                Modifier
                    .jumpRing()
                    .clip(RoundedCornerShape(Nadi2Radius.bubble))
                    .background(colors.background)
                    .padding(if (atEnd) PaddingValues(horizontal = 14.dp, vertical = 9.dp) else dimens.bubblePadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                above?.invoke()
                if (above == null || text.isNotBlank()) {
                    val openPage = rememberOpenPage()
                    val words = remember(text, colors, tags, openPage) { withWebAddresses(text, colors.foreground, tags, openPage).placed(OWN_WORDS) }.findMarked(0)
                    val pages = pageLinks(words, Nadi2Theme.type.body, colors.foreground)
                    val spot = rememberQuotable(words)
                    // A long one folds, such as a meeting's transcript. What is searched for in the chat must be seen.
                    var all by rememberSaveable(text) { mutableStateOf(false) }
                    var folds by remember(text) { mutableStateOf(false) }
                    val open = all || LocalFindMarks.current != null
                    Text(
                        words, Modifier.quotable(spot).then(pages.modifier), color = colors.foreground, style = Nadi2Theme.type.body,
                        maxLines = if (open) Int.MAX_VALUE else FOLDED_LINES, overflow = TextOverflow.Ellipsis,
                        inlineContent = namedBots(words, tags, colors.foreground, onOpenBot) + pages.content,
                        onTextLayout = {
                            spot?.layout = it
                            pages.layout(it)
                            if (!open) folds = it.hasVisualOverflow
                        },
                    )
                    if (folds) Text(
                        stringResource(if (all) Res.string.card_show_less else Res.string.chat_show_more),
                        Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button) { all = !all }.padding(vertical = Nadi2Spacing.xs),
                        color = colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

/** The lines of a message of yours that show before "Show more". */
internal const val FOLDED_LINES = 12

/** Your own words in a message of yours, after the comments on what it quotes. */
private val OWN_WORDS = TextPlace(0, MAX_CITES)

/**
 * The bot's message: left-aligned on its own fill, at most 90% of the width on touch and 85%
 * on desktop, up to 624 points there. Fill it with [BubbleText], [BubbleList] and [CodeBlock]; parts stack 8 points apart.
 * [copyText] gives it the message menu, which copies that.
 */
@Composable
fun BotBubble(modifier: Modifier = Modifier, copyText: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val dimens = Nadi2Theme.dimens
    BubbleSlot(dimens.botBubbleMaxFraction, atEnd = false, copyText, modifier) {
        Column(
            Modifier
                .jumpRing()
                .clip(RoundedCornerShape(Nadi2Radius.bubble))
                .background(Nadi2Theme.colors.botBubble)
                .padding(dimens.bubblePadding),
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            content = content,
        )
    }
}

/** The ring a message jumped to wears for a moment, just outside its bubble or its pictures, whose corners are [corner]. */
@Composable
internal fun Modifier.jumpRing(corner: Dp = Nadi2Radius.bubble): Modifier {
    val ring = LocalBubbleRing.current
    return if (ring == null) {
        this
    } else {
        drawBehind {
            val gap = 3.dp.toPx()
            val width = 2.dp.toPx()
            val radius = corner.toPx() + gap
            drawRoundRect(
                ring,
                topLeft = Offset(-gap, -gap),
                size = Size(size.width + 2 * gap, size.height + 2 * gap),
                cornerRadius = CornerRadius(radius),
                style = Stroke(width),
            )
        }
    }
}

/** Places a message on its side of the transcript, no wider than [fraction] of it. */
@Composable
fun MessageSlot(fraction: Float, alignment: Alignment, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = alignment) {
        Box(Modifier.widthIn(max = maxWidth * fraction)) { content() }
    }
}

/** A paragraph of a message. */
@Composable
fun BubbleText(text: AnnotatedString, modifier: Modifier = Modifier) {
    val color = Nadi2Theme.colors.foreground
    val style = Nadi2Theme.type.body
    val spot = rememberQuotable(text)
    val pages = pageLinks(text, style, color)
    Text(text, modifier.quotable(spot).then(pages.modifier), color = color, style = style, inlineContent = formulaContent(text, style, color) + pages.content, onTextLayout = {
        spot?.layout = it
        pages.layout(it)
    })
}

/** A bulleted or numbered list inside a message: faint markers in an 18-point gutter. */
@Composable
fun BubbleList(items: List<AnnotatedString>, ordered: Boolean = false, modifier: Modifier = Modifier, start: Int = 1) =
    ListRows(items, modifier, number = { if (ordered) start + it else null })

/** A list with lists inside it: each item is as far in as its [levels], and numbered where [numbers] has one. */
@Composable
internal fun NestedList(items: List<AnnotatedString>, levels: List<Int>, numbers: List<Int?>, modifier: Modifier = Modifier) =
    ListRows(items, modifier, number = numbers::get, level = levels::get)

@Composable
private fun ListRows(items: List<AnnotatedString>, modifier: Modifier, number: (Int) -> Int?, level: (Int) -> Int = { 0 }) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        items.forEachIndexed { index, item ->
            val numbered = number(index)
            Row(Modifier.padding(start = LIST_INDENT * level(index).coerceAtMost(MAX_LIST_LEVEL)), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Box(Modifier.width(18.dp).padding(top = if (numbered != null) 0.dp else if (desktop) 8.dp else 9.dp), contentAlignment = Alignment.TopCenter) {
                    if (numbered != null) {
                        // Not part of the message's words, so never of a selection, a copy or a quote.
                        DisableSelection { Text("$numbered.", color = colors.faintForeground, style = type.body.copy(fontSize = type.body.fontSize * 0.9f)) }
                    } else {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(colors.faintForeground))
                    }
                }
                BubbleText(item, Modifier.weight(1f))
            }
        }
    }
}

private val LIST_INDENT = 18.dp

/** Deeper lists are drawn no further in: a phone's bubble has no room. */
private const val MAX_LIST_LEVEL = 4

/**
 * Light inline formatting for message text: `**bold**`, `` `code` `` and `[label](url)`. Blocks
 * (lists, code, headings) are split by [com.nadi2.client.ui.MarkdownContent].
 */
@Composable
fun inlineMarkdown(source: String): AnnotatedString = inlineMarkdown(source, emptyList())

/** [inlineMarkdown], with the [lineMarks] of the source drawn as they are written. */
@Composable
internal fun inlineMarkdown(source: String, lineMarks: List<IntRange>): AnnotatedString {
    val colors = Nadi2Theme.colors
    val mono = Nadi2Theme.type.mono
    val openPage = rememberOpenPage()
    return remember(source, colors, lineMarks, openPage) { parseInlineMarkdown(source, colors, mono.fontFamily ?: FontFamily.Monospace, lineMarks, openPage) }
}

/**
 * The inline marks a message line uses: `**bold**`, `` `code` `` (with a space either side, which
 * pads its grey background), `[label](url)`, a web address written out and maths ([mathAt]), which
 * keeps its source as its text. A mark without its closing half stays as text. Where the server
 * shows other text than is drawn, such as no `*` around words in italics, the text is annotated
 * with that ([SHOWN_AS]), so that it can be quoted. [lineMarks] are marks of the line itself. The title of a
 * page is a link to it with [openPage], and only words without.
 */
internal fun parseInlineMarkdown(source: String, colors: Nadi2Colors, mono: FontFamily, lineMarks: List<IntRange> = emptyList(), openPage: ((pageId: String, title: String) -> Unit)? = null): AnnotatedString =
    InlineParser(colors, mono, openPage = openPage).parse(source, emphasisMarks(source), lineMarks)

/** The text the server shows for [source], where nothing is maths. */
internal fun serverText(source: String, lineMarks: List<IntRange> = emptyList()): String =
    InlineParser(LightColors, FontFamily.Monospace, maths = false).parse(source, emphasisMarks(source), lineMarks).asServerShows()

private class InlineParser(private val colors: Nadi2Colors, private val mono: FontFamily, private val maths: Boolean = true, private val openPage: ((pageId: String, title: String) -> Unit)? = null) {
    /** [marks] says which characters of [source] the server takes for emphasis. */
    fun parse(source: String, marks: BooleanArray, lineMarks: List<IntRange> = emptyList(), links: Boolean = true): AnnotatedString = buildAnnotatedString {
        fun inner(from: Int, to: Int, links: Boolean) = parse(source.substring(from, to), marks.copyOfRange(from, to), links = links)
        var i = 0
        while (i < source.length) {
            val lineMark = lineMarks.firstOrNull { it.first == i }
            val math = if (maths) mathAt(source, i) else null
            val code = codeSpanAt(source, i)
            val link = if (links) linkAt(source, i) else null
            val image = if (source[i] == '!' && i + 1 < source.length) linkAt(source, i + 1) else null
            val address = if (links) webAddressEnd(source, i) else null
            val tag = htmlEnd(source, i)
            val entity = entityAt(source, i)
            when {
                lineMark != null -> {
                    appendShownAs("", source.substring(lineMark))
                    i = lineMark.last + 1
                }
                math != null -> {
                    val written = source.substring(i, math.end)
                    val at = length
                    appendFormula(math, written)
                    addStringAnnotation(SHOWN_AS, serverText(written), at, length)
                    i = math.end
                }
                source.startsWith("\\\n", i) -> i++
                isEscape(source, i) -> {
                    append(source[i + 1])
                    i += 2
                }
                source.startsWith("**", i) && source.indexOf("**", i + 2) > 0 -> {
                    val end = source.indexOf("**", i + 2)
                    val at = length
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(inner(i + 2, end, links)) }
                    // Stars the server does not take for bold are part of its text.
                    val before = "**".filterIndexed { k, _ -> !marks[i + k] }
                    val after = "**".filterIndexed { k, _ -> !marks[end + k] }
                    if (length > at && before.isNotEmpty()) addStringAnnotation(SHOWN_BEFORE, before, at, at + 1)
                    if (length > at && after.isNotEmpty()) addStringAnnotation(SHOWN_AFTER, after, length - 1, length)
                    i = end + 2
                }
                code != null -> {
                    withStyle(SpanStyle(fontFamily = mono, fontSize = 0.88.em, background = colors.secondary)) {
                        appendShownAs("", " ")
                        append(source.substring(code.from, code.to))
                        appendShownAs("", " ")
                    }
                    i = code.end
                }
                image != null -> {
                    val at = length
                    append('!')
                    val label = source.substring(i + 2, image.labelEnd)
                    if (links && !isPageAddress(image.address)) withLink(LinkAnnotation.Url(image.address, linkStyles(colors.link))) { append(label) } else append(label)
                    addStringAnnotation(SHOWN_AS, "", at, length)
                    i = image.end
                }
                link != null -> {
                    val at = length
                    val label = inner(i + 1, link.labelEnd, links = false)
                    val page = if (link.valid) pageIdOf(link.address) else null
                    when {
                        !isPageAddress(link.address) -> withLink(LinkAnnotation.Url(link.address, linkStyles(colors.link))) { append(label) }
                        page != null && openPage != null && label.isNotBlank() -> appendPageLink(page, label, colors.ring, open = openPage)
                        else -> append(label)
                    }
                    if (!link.valid && length > at) {
                        addStringAnnotation(SHOWN_BEFORE, "[", at, at + 1)
                        addStringAnnotation(SHOWN_AFTER, source.substring(link.labelEnd, link.end), length - 1, length)
                    }
                    i = link.end
                }
                address != null -> {
                    append(withWebAddresses(source.substring(i, address), colors.link))
                    i = address
                }
                tag != null -> {
                    appendShownAs("", source.substring(i, tag))
                    i = tag
                }
                entity != null -> {
                    appendShownAs(entity.first, source.substring(i, entity.second))
                    i = entity.second
                }
                marks[i] || isAddressBracket(source, i) -> appendShownAs("", source[i++].toString())
                else -> append(source[i++])
            }
        }
    }

    private fun AnnotatedString.Builder.appendShownAs(shown: String, drawn: String) {
        val at = length
        append(drawn)
        addStringAnnotation(SHOWN_AS, shown, at, length)
    }
}

/**
 * A code block inside a message: the language and a copy button in a header, then the code in
 * monospace on the secondary fill, scrolling sideways rather than wrapping. Keywords take the link
 * colour, strings the success colour, comments the faint colour.
 */
@Composable
fun CodeBlock(code: String, language: String, onCopy: () -> Unit, modifier: Modifier = Modifier) = CodeBlock(code, language, onCopy, place = null, modifier)

/** [CodeBlock] whose code has its [place] in the message, so that it can be quoted. */
@Composable
internal fun CodeBlock(code: String, language: String, onCopy: () -> Unit, place: TextPlace?, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val highlighted = remember(code, colors, place) { highlightCode(code, colors).placed(place) }
    val spot = rememberQuotable(highlighted)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.inset)).background(colors.secondary)) {
        Row(
            Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = Nadi2Spacing.xs, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DisableSelection { Text(language, Modifier.weight(1f), color = colors.mutedForeground, style = type.mono.copy(fontSize = 11.sp, lineHeight = 16.sp)) }
            Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.chat_copy_code), onCopy, tint = colors.mutedForeground, iconSize = 14.dp, size = Nadi2Layout.controlHeightSm, square = true)
        }
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        Text(
            highlighted,
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.md, vertical = 10.dp).quotable(spot),
            color = colors.foreground,
            style = type.mono,
            softWrap = false,
            onTextLayout = { spot?.layout = it },
        )
    }
}

private val CODE_KEYWORDS = setOf(
    "def", "return", "for", "in", "if", "else", "elif", "while", "import", "from", "class", "fun", "val", "var",
    "const", "let", "function", "async", "await", "true", "false", "null", "None", "True", "False", "and", "or", "not",
)

internal fun highlightCode(code: String, colors: Nadi2Colors): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < code.length) {
        val c = code[i]
        when {
            c == '#' || code.startsWith("//", i) -> {
                val end = code.indexOf('\n', i).let { if (it < 0) code.length else it }
                withStyle(SpanStyle(color = colors.faintForeground)) { append(code.substring(i, end)) }
                i = end
            }
            c == '"' || c == '\'' -> {
                val end = code.indexOf(c, i + 1).let { if (it < 0) code.length - 1 else it }
                withStyle(SpanStyle(color = colors.success)) { append(code.substring(i, end + 1)) }
                i = end + 1
            }
            c.isLetter() || c == '_' -> {
                var end = i
                while (end < code.length && (code[end].isLetterOrDigit() || code[end] == '_')) end++
                val word = code.substring(i, end)
                if (word in CODE_KEYWORDS) withStyle(SpanStyle(color = colors.link)) { append(word) } else append(word)
                i = end
            }
            else -> {
                append(c)
                i++
            }
        }
    }
}

/** How a tool call went. */
enum class ToolStatus { RUNNING, DONE, FAILED }

/**
 * A tool the bot used, as one line in the transcript: an icon tile, what it did and which tool,
 * its status, and a chevron to open the details.
 */
@Composable
fun ToolCard(
    label: String,
    detail: String,
    status: ToolStatus,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Nadi2Icons.Terminal,
    onClick: () -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        modifier
            .clip(shape)
            .background(colors.background)
            .hairline(colors.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = Nadi2Spacing.sm, end = Nadi2Spacing.md, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(Nadi2Radius.mark)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(icon, 15.dp, colors.mutedForeground)
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(label, color = colors.foreground, style = type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = colors.mutedForeground, style = type.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Nadi2Spacing.xxs))
        when (status) {
            ToolStatus.DONE -> Nadi2Icon(Nadi2Icons.CircleCheck, 16.dp, colors.success, contentDescription = stringResource(Res.string.chat_tool_done))
            ToolStatus.FAILED -> Nadi2Icon(Nadi2Icons.CircleAlert, 16.dp, colors.destructive, contentDescription = stringResource(Res.string.chat_tool_failed))
            ToolStatus.RUNNING -> CircularProgressIndicator(Modifier.size(14.dp), color = colors.statusWorking, strokeWidth = 1.75.dp)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** The page icon: a small sheet with three lines on it, [width] wide. */
@Composable
internal fun PageIcon(width: Dp) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(if (width > 20.dp) 5.dp else 3.dp)
    Column(
        Modifier.size(width, width * 1.25f).clip(shape).background(colors.pageTile).hairline(colors.pageTileEdge, shape).padding(horizontal = width * 0.18f),
        verticalArrangement = Arrangement.spacedBy(width * 0.11f, Alignment.CenterVertically),
    ) {
        for (w in PAGE_LINES) Box(Modifier.fillMaxWidth(w).height(width * 0.07f).clip(CircleShape).background(colors.pageTileLine))
    }
}

private val PAGE_LINES = listOf(0.8f, 1f, 0.6f)

/**
 * A page the bot saved, in one line where it has no preview: its icon, its title and when it was
 * [updated]. 300 points wide on touch, 320 on desktop. Without [onClick] it only names the page.
 */
@Composable
fun PageCard(title: String, modifier: Modifier = Modifier, updated: String? = null, onClick: (() -> Unit)? = null) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.pageCard)
    val openLabel = stringResource(Res.string.page_open, title)
    Row(
        modifier
            .width(if (Nadi2Theme.isDesktop) 320.dp else 300.dp)
            .clip(shape)
            .background(colors.dialog)
            .hairline(colors.border, shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        PageCardLabel(title, updated, Modifier.weight(1f))
        if (onClick != null) Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** What a page's card says: its icon, its title and when it was [updated]. */
@Composable
internal fun PageCardLabel(title: String, updated: String?, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        PageIcon(28.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (updated == null) stringResource(Res.string.chat_page) else stringResource(Res.string.page_updated, updated),
                color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
