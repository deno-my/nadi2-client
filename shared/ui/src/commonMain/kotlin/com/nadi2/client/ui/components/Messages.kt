package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copy_code
import com.nadi2.client.ui.resources.chat_page
import com.nadi2.client.ui.resources.chat_tool_done
import com.nadi2.client.ui.resources.chat_tool_failed
import com.nadi2.client.ui.resources.home_working
import org.jetbrains.compose.resources.stringResource

/** The quiet line that names the day and time above a run of messages, such as "Today 09:30". */
@Composable
fun DateSeparator(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.caption)
    }
}

/**
 * Your own message: right-aligned, in [colors] (the bot's colour in a bot's chat, the neutral
 * grey in a group, see [com.nadi2.client.ui.theme.userBubbleColors]), at most 82% of the width
 * on touch and 70% on desktop. [copyText] gives it the message menu, which copies that; on touch
 * the menu's button sits under the bubble.
 */
@Composable
fun UserBubble(text: String, colors: BubbleColors, modifier: Modifier = Modifier, copyText: String? = null) {
    val dimens = Nadi2Theme.dimens
    BubbleSlot(dimens.userBubbleMaxFraction, atEnd = true, copyText, moreUnderneath = true, modifier) {
        Box(
            Modifier
                .clip(RoundedCornerShape(Nadi2Radius.bubble))
                .background(colors.background)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) { Text(text, color = colors.foreground, style = Nadi2Theme.type.body) }
    }
}

/**
 * The bot's message: left-aligned on the muted fill, at most 90% of the width on touch and 85%
 * on desktop. Fill it with [BubbleText], [BubbleList] and [CodeBlock]; parts stack 8 points apart.
 * [copyText] gives it the message menu, which copies that. On touch the menu's button sits under
 * the bubble, unless the reply is still being [written].
 */
@Composable
fun BotBubble(modifier: Modifier = Modifier, copyText: String? = null, written: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val dimens = Nadi2Theme.dimens
    BubbleSlot(dimens.botBubbleMaxFraction, atEnd = false, copyText, moreUnderneath = written, modifier) {
        Column(
            Modifier
                .clip(RoundedCornerShape(Nadi2Radius.bubble))
                .background(Nadi2Theme.colors.muted)
                .padding(dimens.bubblePadding),
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            content = content,
        )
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
    Text(text, modifier, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}

/** A bulleted or numbered list inside a message: faint markers in an 18-point gutter. */
@Composable
fun BubbleList(items: List<AnnotatedString>, ordered: Boolean = false, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        items.forEachIndexed { index, item ->
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Box(Modifier.width(18.dp).padding(top = if (ordered) 0.dp else if (desktop) 8.dp else 9.dp), contentAlignment = Alignment.TopCenter) {
                    if (ordered) {
                        Text("${index + 1}.", color = colors.faintForeground, style = type.body.copy(fontSize = type.body.fontSize * 0.9f))
                    } else {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(colors.faintForeground))
                    }
                }
                BubbleText(item, Modifier.weight(1f))
            }
        }
    }
}

/**
 * Light inline formatting for message text: `**bold**`, `` `code` `` and `[label](url)`. Blocks
 * (lists, code, headings) are split by [com.nadi2.client.ui.MarkdownContent].
 */
@Composable
fun inlineMarkdown(source: String): AnnotatedString {
    val colors = Nadi2Theme.colors
    val mono = Nadi2Theme.type.mono
    return remember(source, colors) { parseInlineMarkdown(source, colors, mono.fontFamily ?: FontFamily.Monospace) }
}

/**
 * The inline marks a message line uses: `**bold**`, `` `code` `` (with a space either side, which
 * pads its grey background) and `[label](url)`. A mark without its closing half stays as text.
 */
internal fun parseInlineMarkdown(source: String, colors: Nadi2Colors, mono: FontFamily): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < source.length) {
        when {
            source.startsWith("**", i) && source.indexOf("**", i + 2) > 0 -> {
                val end = source.indexOf("**", i + 2)
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(source.substring(i + 2, end)) }
                i = end + 2
            }
            source[i] == '`' && source.indexOf('`', i + 1) > 0 -> {
                val end = source.indexOf('`', i + 1)
                withStyle(SpanStyle(fontFamily = mono, fontSize = 0.88.em, background = colors.secondary)) {
                    append(" ${source.substring(i + 1, end)} ")
                }
                i = end + 1
            }
            source[i] == '[' && source.indexOf("](", i) > 0 && source.indexOf(')', source.indexOf("](", i)) > 0 -> {
                val mid = source.indexOf("](", i)
                val end = source.indexOf(')', mid)
                val label = source.substring(i + 1, mid)
                val url = source.substring(mid + 2, end)
                withLink(
                    androidx.compose.ui.text.LinkAnnotation.Url(
                        url,
                        TextLinkStyles(SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(label) }
                i = end + 1
            }
            else -> {
                append(source[i])
                i++
            }
        }
    }
}

/**
 * A code block inside a message: the language and a copy button in a header, then the code in
 * monospace on the secondary fill, scrolling sideways rather than wrapping. Keywords take the link
 * colour, strings the success colour, comments the faint colour.
 */
@Composable
fun CodeBlock(code: String, language: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val highlighted = remember(code, colors) { highlightCode(code, colors) }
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
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.md, vertical = 10.dp),
            color = colors.foreground,
            style = type.mono,
            softWrap = false,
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

/**
 * A page the bot saved: a preview of its first lines on the page colour, then its icon tile,
 * title and kind. 270 points wide on touch, 320 on desktop.
 */
@Composable
fun PageCard(title: String, modifier: Modifier = Modifier, kind: String = stringResource(Res.string.chat_page), onClick: () -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(Nadi2Radius.pageCard)
    Column(
        modifier
            .width(if (Nadi2Theme.isDesktop) 320.dp else 270.dp)
            .clip(shape)
            .background(colors.card)
            .hairline(colors.border, shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(Modifier.fillMaxWidth().aspectRatio(1200f / 630f).background(colors.background).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(title, color = colors.foreground, style = type.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
            for (w in listOf(0.80f, 0.64f, 0.72f, 0.40f)) {
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Box(Modifier.fillMaxWidth(w).height(7.dp).alpha(0.55f).clip(RoundedCornerShape(4.dp)).background(colors.pageTileLine))
            }
            Spacer(Modifier.height(Nadi2Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                Nadi2Brand.pageIconBars.forEachIndexed { i, bar ->
                    Box(Modifier.width(14.dp).height((10 + i * 6).dp).clip(RoundedCornerShape(3.dp)).background(bar))
                }
            }
        }
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        Row(
            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = Nadi2Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        ) {
            val tile = RoundedCornerShape(9.dp)
            Box(
                Modifier.size(36.dp).clip(tile).background(colors.pageTile).hairline(colors.pageTileEdge, tile),
                contentAlignment = Alignment.Center,
            ) { Nadi2Icon(Nadi2Icons.FileText, 18.dp, colors.mutedForeground) }
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.foreground, style = type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(kind, color = colors.mutedForeground, style = type.secondary)
            }
            Nadi2Icon(Nadi2Icons.ChevronRight, 18.dp, colors.faintForeground)
        }
    }
}

/** The line under a reply that is still being written: a sparkle in the working colour and "Working". */
@Composable
fun WorkingLabel(text: String = stringResource(Res.string.home_working), modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Icon(Nadi2Icons.Sparkles, 15.dp, colors.statusWorking)
        Text(text, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}
