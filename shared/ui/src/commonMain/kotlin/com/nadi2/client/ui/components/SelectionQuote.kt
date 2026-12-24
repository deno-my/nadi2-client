package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.quotes.placeInMessage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_quote
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/*
 * The Quote button beside text selected with the mouse. Compose tells which text is selected but
 * not where it is, so each text of a message that can be quoted says where it was laid out.
 */

internal const val SELECTION_QUOTE_TAG = "selection-quote"

/** What of the window the messages show in, without what lies over them; null where nothing does. */
internal val LocalShownArea = staticCompositionLocalOf<(() -> Rect?)?> { null }

/** The texts of the bubble being drawn, for [quotable]; null on touch, where the system places the menu of a selection. */
internal val LocalQuotableTexts = staticCompositionLocalOf<QuotableTexts?> { null }

/** One text of a message as it is laid out. */
@Stable
internal class QuotableText(private val all: QuotableTexts) {
    var text: AnnotatedString = AnnotatedString("")
    var layout: TextLayoutResult? = null
    var coordinates: LayoutCoordinates? = null
        set(value) {
            field = value
            all.moved()
        }
}

/** The lines a selection starts and ends on, as far as they are selected, in the window. */
internal data class SelectedLines(val first: Rect, val last: Rect)

/** The texts of one bubble that can be quoted, and where the selection in them is. */
@Stable
internal class QuotableTexts {
    private val texts = mutableListOf<QuotableText>()

    /** Told when a text has another place, as when the chat or a table is scrolled. */
    var onMoved: () -> Unit = {}

    fun add(text: QuotableText) {
        texts += text
    }

    fun remove(text: QuotableText) {
        texts -= text
    }

    fun moved() = onMoved()

    /**
     * Where the [selected] texts are. Words that are more than once in the one text selected are
     * those nearest to the [pointer], in the window. Null when none of it can be quoted.
     */
    fun find(selected: List<AnnotatedString>, pointer: Offset): SelectedLines? {
        val found = selected.withIndex().filter { (_, part) -> part.isNotBlank() }.mapNotNull { (i, part) ->
            val place = part.placeInMessage() ?: return@mapNotNull null
            val text = texts.firstOrNull { it.text.placeInMessage() == place && it.coordinates?.isAttached == true && it.layout != null } ?: return@mapNotNull null
            val whole = text.text.text
            val starts = when {
                selected.size == 1 -> generateSequence(whole.indexOf(part.text)) { whole.indexOf(part.text, it + 1) }.takeWhile { it >= 0 }.toList()
                // A selection over several texts goes to the end of its first and from the start of its last.
                i == 0 -> listOf(whole.length - part.length)
                else -> listOf(0)
            }
            starts.mapNotNull { text.lines(it, it + part.length) }.minByOrNull { minOf(it.first.distanceTo(pointer), it.last.distanceTo(pointer)) }
        }
        if (found.isEmpty()) return null
        return SelectedLines(found.first().first, found.last().last)
    }

    private fun QuotableText.lines(start: Int, end: Int): SelectedLines? {
        val layout = layout ?: return null
        val at = coordinates ?: return null
        if (start < 0 || end > layout.layoutInput.text.length || end <= start) return null
        val top = layout.getLineForOffset(start)
        val bottom = layout.getLineForOffset(end - 1)
        val from = layout.getHorizontalPosition(start, usePrimaryDirection = true)
        val to = layout.getBoundingBox(end - 1).right
        fun line(n: Int, left: Float, right: Float) =
            Rect(at.localToWindow(Offset(minOf(left, right), layout.getLineTop(n))), at.localToWindow(Offset(maxOf(left, right), layout.getLineBottom(n))))
        if (top == bottom) return line(top, from, to).let { SelectedLines(it, it) }
        return SelectedLines(line(top, from, layout.getLineRight(top)), line(bottom, layout.getLineLeft(bottom), to))
    }
}

private fun Rect.distanceTo(at: Offset): Float =
    (at - Offset(at.x.coerceIn(left, right.coerceAtLeast(left)), at.y.coerceIn(top, bottom.coerceAtLeast(top)))).getDistance()

/** Where [text] is laid out, told to the bubble it is in; null where nothing asks. Its [QuotableText.layout] is the caller's to set. */
@Composable
internal fun rememberQuotable(text: AnnotatedString): QuotableText? {
    val all = LocalQuotableTexts.current ?: return null
    val quotable = remember(all) { QuotableText(all) }
    quotable.text = text
    DisposableEffect(all, quotable) {
        all.add(quotable)
        onDispose { all.remove(quotable) }
    }
    return quotable
}

/** Goes last in the modifier of the text, inside its padding and scrolling. */
internal fun Modifier.quotable(text: QuotableText?): Modifier = if (text == null) this else onGloballyPositioned { text.coordinates = it }

/**
 * The button over the [selected] lines, or under them when there is no room above. It never takes
 * the keyboard, so the selection stays and can still be copied. [onDismiss] is told of a press
 * anywhere else.
 */
@Composable
internal fun SelectionQuote(selected: SelectedLines, onDismiss: () -> Unit, onQuote: () -> Unit) {
    val colors = Nadi2Theme.colors
    val area = LocalShownArea.current?.invoke()
    val density = LocalDensity.current
    val position = remember(selected, area, density) { with(density) { SelectionQuotePosition(selected, area, gap = 6.dp.roundToPx(), margin = 8.dp.roundToPx()) } }
    val quote by rememberUpdatedState(onQuote)
    val label = stringResource(Res.string.chat_quote)
    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = false)) {
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        Row(
            Modifier
                .testTag(SELECTION_QUOTE_TAG)
                .menuSurface()
                .clip(RoundedCornerShape(Nadi2Radius.mark))
                .background(if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                // Not clickable(), which would take the focus and with it the selection.
                .pointerInput(Unit) { detectTapGestures { quote() } }
                .clearAndSetSemantics {
                    text = AnnotatedString(label)
                    role = Role.Button
                    onClick(label) { quote(); true }
                }
                .height(24.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Nadi2Icon(Nadi2Icons.Reply, 14.dp, colors.foreground)
            Text(label, color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1)
        }
    }
}

/** Over the middle of the first line of [selected], or under its last, inside [area] and [margin] inside the window. */
internal class SelectionQuotePosition(private val selected: SelectedLines, private val area: Rect?, private val gap: Int, private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val (width, height) = popupContentSize
        val top = maxOf(margin, area?.top?.roundToInt() ?: 0)
        val bottom = minOf(windowSize.height - margin, area?.bottom?.roundToInt() ?: Int.MAX_VALUE)
        val above = selected.first.top.roundToInt() - gap - height
        val fits = above >= top
        val line = if (fits) selected.first else selected.last
        val y = if (fits) above else selected.last.bottom.roundToInt() + gap
        return IntOffset(
            (line.center.x - width / 2f).roundToInt().coerceIn(margin, (windowSize.width - margin - width).coerceAtLeast(margin)),
            y.coerceIn(top, (bottom - height).coerceAtLeast(top)),
        )
    }
}

/** Any of the selected text can be seen. */
internal fun SelectedLines.showIn(area: Rect?): Boolean = area == null || (last.bottom > area.top && first.top < area.bottom)
