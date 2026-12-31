package com.nadi2.client.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.ui.calls.shown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.find_in_chat
import com.nadi2.client.ui.resources.find_next
import com.nadi2.client.ui.resources.find_no_matches
import com.nadi2.client.ui.resources.find_previous
import com.nadi2.client.ui.components.pageLinksAsTitles
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * Find in chat, on a computer: the same rules as the web's find bar. It searches the messages that
 * are loaded, in the words their bubbles show (Markdown marks left out), ignoring case, with any
 * run of spaces counting as one. Matches are counted oldest first.
 */

/** One character as find compares it: lower case, the same on every device, and both Greek sigmas alike. */
private fun fold(c: Char): Char = c.lowercaseChar().let { if (it == 'ς') 'σ' else it }

/** [query] as find looks for it: folded, with every run of spaces one space and none at the ends. */
fun normalizeFindQuery(query: String): String = buildString {
    for (c in query.trim()) {
        if (c.isWhitespace()) {
            if (lastOrNull() != ' ') append(' ')
        } else {
            append(fold(c))
        }
    }
}

/** Where each match of [query] is in [text], as ranges of [text]; matches do not overlap. */
fun findRanges(text: String, query: String): List<IntRange> {
    val q = normalizeFindQuery(query)
    if (q.isEmpty()) return emptyList()
    val folded = StringBuilder(text.length)
    val from = ArrayList<Int>(text.length)
    for ((i, c) in text.withIndex()) {
        if (c.isWhitespace()) {
            if (folded.lastOrNull() == ' ') continue
            folded.append(' ')
        } else {
            folded.append(fold(c))
        }
        from += i
    }
    val ranges = mutableListOf<IntRange>()
    var at = 0
    while (true) {
        val start = folded.indexOf(q, at)
        if (start < 0) break
        val end = start + q.length - 1
        ranges += from[start]..from[end]
        at = end + 1
    }
    return ranges
}

/**
 * The words a message's bubble shows, in the order it draws them, one string for each piece of
 * text: a person's message as it is, but for the titles of pages, a bot's Markdown block by block, and its notices.
 */
fun findSegments(message: ChatMessage): List<String> = when (message.role) {
    MessageRole.USER -> listOf(pageLinksAsTitles(message.plainText))
    MessageRole.SYSTEM -> listOf(message.plainText)
    MessageRole.BOT -> message.parts.flatMap { part ->
        when (part) {
            is MessagePart.Text -> markdownFindSegments(part.text)
            is MessagePart.Notice -> listOf(part.text)
            else -> emptyList()
        }
    }
}

/** How many times [query] is in [segments]. */
fun findCount(segments: List<String>, query: String): Int = segments.sumOf { findRanges(it, query).size }

/** One match: the transcript row it is in, and which match of that message, or of that call, it is, from 0. */
data class FindMatch(val itemKey: String, val messageId: String, val occurrence: Int)

/** Every match of [query] in the transcript's messages, oldest first. */
fun findMatches(items: List<ChatItem>, query: String): List<FindMatch> {
    if (normalizeFindQuery(query).isEmpty()) return emptyList()
    return items.flatMap { item ->
        when (item) {
            is ChatItem.Message -> List(findCount(findSegments(item.message), query)) { FindMatch(item.key, item.message.id, it) }
            is ChatItem.Call -> item.call.words.flatMap { said -> List(findCount(listOf(said.shown), query)) { said.messageId } }.mapIndexed { i, id -> FindMatch(item.key, id, i) }
            else -> emptyList()
        }
    }
}

/** What a message marks while the find bar is open: the [query], and which of its matches is the current one (-1 for none). */
data class FindMarks(val query: String, val current: Int = -1)

/** The marks for the message being drawn, or null while the find bar is closed. */
val LocalFindMarks = compositionLocalOf<FindMarks?> { null }

/**
 * [text] with its matches tinted, the current one in the primary colour. [first] is how many of
 * the message's matches come before this text.
 */
fun AnnotatedString.withFindMarks(marks: FindMarks?, first: Int, tint: Color, current: Color, onCurrent: Color): AnnotatedString {
    if (marks == null) return this
    val ranges = findRanges(text, marks.query)
    if (ranges.isEmpty()) return this
    val base = this
    return buildAnnotatedString {
        append(base)
        ranges.forEachIndexed { i, r ->
            val style = if (first + i == marks.current) SpanStyle(background = current, color = onCurrent) else SpanStyle(background = tint)
            addStyle(style, r.first, r.last + 1)
        }
    }
}

/** What stands behind a match in a bubble with a colour of its own; null for the theme's. */
internal val LocalFindTint = compositionLocalOf<Color?> { null }

/** [withFindMarks] with the theme's colours: an 18% tint of the text colour (or [LocalFindTint]), and the primary colour for the current match. */
@Composable
fun AnnotatedString.findMarked(first: Int): AnnotatedString {
    val marks = LocalFindMarks.current ?: return this
    val colors = Nadi2Theme.colors
    val tint = LocalFindTint.current ?: colors.foreground.copy(alpha = 0.18f)
    return remember(this, marks, first, colors, tint) { withFindMarks(marks, first, tint, colors.primary, colors.primaryForeground) }
}

/** The find bar's state for one open chat. */
@Stable
class FindInChatState {
    var open by mutableStateOf(false)
        private set
    val query = TextFieldState()
    var index by mutableIntStateOf(0)
    /** Counts each request to put the cursor in the field, so a second Command-F focuses it again. */
    var focusRequests by mutableIntStateOf(0)
        private set

    fun show() {
        open = true
        focusRequests++
    }

    fun close() {
        open = false
        index = 0
    }

    /** Moves [by] matches, wrapping round at either end. */
    fun step(by: Int, count: Int) {
        if (count > 0) index = ((index + by) % count + count) % count
    }
}

/**
 * The bar at the top right of a chat: the field, "2/4" or "No matches", Previous, Next and Close.
 * Return goes to the next match and Shift-Return to the previous; Escape closes it.
 */
@Composable
fun FindBar(state: FindInChatState, count: Int, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.focusRequests) { runCatching { focus.requestFocus() } }
    val typed = state.query.text.isNotEmpty()
    val current = if (count == 0) 0 else state.index.coerceIn(0, count - 1) + 1
    Row(
        modifier
            .menuSurface()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> {
                        state.step(if (event.isShiftPressed) -1 else 1, count)
                        true
                    }
                    Key.Escape -> {
                        state.close()
                        true
                    }
                    else -> false
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val field = RoundedCornerShape(Nadi2Radius.control)
        Row(
            Modifier
                .width(224.dp)
                .height(28.dp)
                .border(2.dp, colors.ring, field)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Nadi2Icon(Nadi2Icons.Search, 14.dp, colors.mutedForeground)
            PlainTextField(
                state.query, stringResource(Res.string.find_in_chat), Nadi2Theme.type.control,
                Modifier.weight(1f).focusRequester(focus), placeholderColor = colors.mutedForeground,
            )
        }
        if (typed) {
            Text(
                if (count == 0) stringResource(Res.string.find_no_matches) else "$current/$count",
                Modifier.padding(horizontal = 6.dp).widthIn(min = 28.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption,
                maxLines = 1,
            )
        }
        Nadi2IconButton(Nadi2Icons.ChevronUp, stringResource(Res.string.find_previous), { state.step(-1, count) }, tint = colors.mutedForeground, iconSize = 15.dp, size = 26.dp, square = true, enabled = count > 0)
        Nadi2IconButton(Nadi2Icons.ChevronDown, stringResource(Res.string.find_next), { state.step(1, count) }, tint = colors.mutedForeground, iconSize = 15.dp, size = 26.dp, square = true, enabled = count > 0)
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), { state.close() }, tint = colors.mutedForeground, iconSize = 15.dp, size = 26.dp, square = true)
    }
}
