package com.nadi2.client.ui.quotes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt

/*
 * SPIKE. How a chip is drawn: the chip character is styled transparent, at a 1sp font size, with
 * letter spacing as wide as the chip. So the text lays out, wraps, places the caret and hit-tests
 * as if a chip-sized glyph stood there. The chip itself is a composable laid over that spot, found
 * from the text layout. BasicTextField has no inline composables, and this keeps the field a plain
 * TextFieldState field: the platform's own input (hardware keys, iOS keyboard, IME, autocorrect,
 * paste, undo) works on text and never sees anything chip-shaped.
 */

/** What the chip measures, so the letter spacing and the drawn pill agree. */
private class ChipMetrics(
    val margin: Dp,
    val padStart: Dp,
    val padEnd: Dp,
    val icon: Dp,
    val gap: Dp,
    val close: Dp,
    val maxLabel: Dp,
    val height: Dp,
    val labelStyle: TextStyle,
)

@Composable
private fun chipMetrics(desktop: Boolean, body: TextStyle): ChipMetrics = remember(desktop, body) {
    ChipMetrics(
        margin = 3.dp,
        padStart = 7.dp,
        padEnd = 6.dp,
        icon = if (desktop) 13.dp else 14.dp,
        gap = 5.dp,
        close = if (desktop) 10.dp else 11.dp,
        maxLabel = if (desktop) 170.dp else 150.dp,
        height = if (desktop) 22.dp else 26.dp,
        labelStyle = body.copy(fontSize = body.fontSize * 0.93f, lineHeight = body.fontSize * 1.1f),
    )
}

/** The passage on one line, ellipsized, as the chip shows it. */
private fun chipLabel(passage: Passage): String = passage.text.replace('\n', ' ').trim()

/** Measures each chip's whole width (with its margins) and caches it by chip character. */
private class ChipSizer(
    private val draft: CiteDraft,
    private val measurer: TextMeasurer,
    private val metrics: ChipMetrics,
    private val density: Density,
) {
    private val cache = HashMap<Char, Float>()

    fun labelWidthPx(chip: Char): Int {
        val passage = draft.passage(chip) ?: return 0
        val max = with(density) { metrics.maxLabel.roundToPx() }
        return measurer.measure(
            chipLabel(passage), metrics.labelStyle, TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
            constraints = Constraints(maxWidth = max),
        ).size.width
    }

    fun widthPx(chip: Char): Float = cache.getOrPut(chip) {
        with(density) {
            (metrics.margin * 2 + metrics.padStart + metrics.icon + metrics.gap + metrics.gap + metrics.close + metrics.padEnd).toPx() +
                labelWidthPx(chip)
        }
    }
}

/** Styles each chip character as an invisible, chip-wide glyph. */
@OptIn(ExperimentalFoundationApi::class)
private class ChipOutput(private val sizer: ChipSizer, private val density: Density) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val text = asCharSequence()
        for (i in 0 until length) {
            val c = text[i]
            if (!isChipChar(c)) continue
            val spacing = with(density) { sizer.widthPx(c).toSp() }
            addStyle(SpanStyle(color = Color.Transparent, fontSize = 1.sp, letterSpacing = spacing), i, i + 1)
        }
    }

    override fun equals(other: Any?) = other is ChipOutput && other.sizer === sizer
    override fun hashCode() = sizer.hashCode()
}

/** Keeps the draft's rules on every edit from the keyboard, an IME or the clipboard. */
private class ChipInput(private val draft: CiteDraft) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val proposed = DraftText(asCharSequence().toString(), selection.start, selection.end)
        val ok = draft.filter(originalText, proposed)
        when {
            ok == null -> revertAllChanges()
            ok.text != proposed.text -> {
                replace(0, length, ok.text)
                selection = TextRange(ok.selectionStart, ok.selectionEnd)
            }
        }
    }
}

/**
 * The composer's text field with cited passages as chips inside the text. [draft] knows each
 * chip's passage. A chip opens a popover with the whole passage, Show in chat and Remove; its X
 * removes it. [tint] colours the chips, the bot's colour.
 */
@Composable
fun CiteTextField(
    state: TextFieldState,
    draft: CiteDraft,
    placeholder: String,
    modifier: Modifier = Modifier,
    tint: Color = Nadi2Theme.colors.primary,
    onShowInChat: (Passage) -> Unit = {},
    /** SPIKE: start with the first chip's popover open, for screenshots. */
    openFirst: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val body = Nadi2Theme.type.body
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val metrics = chipMetrics(desktop, body)
    val sizer = remember(draft, measurer, metrics, density) { ChipSizer(draft, measurer, metrics, density) }
    val output = remember(sizer, density) { ChipOutput(sizer, density) }
    val input = remember(draft) { ChipInput(draft) }
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    var openChip by remember { mutableStateOf(if (openFirst) draft.spans(state.text).firstOrNull()?.chip else null) }

    BasicTextField(
        state = state,
        modifier = modifier.semantics { contentDescription = placeholder },
        inputTransformation = input,
        outputTransformation = output,
        textStyle = body.copy(color = colors.foreground),
        cursorBrush = SolidColor(colors.foreground),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
        scrollState = scroll,
        onTextLayout = { getResult -> layout = getResult },
        decorator = TextFieldDecorator { inner ->
            Box(Modifier.clipToBounds()) {
                if (state.text.isEmpty()) BasicText(placeholder, style = body.copy(color = colors.faintForeground))
                inner()
                val result = layout?.invoke()
                if (result != null) {
                    val text = state.text
                    for (span in draft.spans(text)) {
                        if (span.index >= result.layoutInput.text.length) continue
                        ChipOverlay(
                            chip = span.chip,
                            passage = draft.passage(span.chip) ?: continue,
                            result = result,
                            index = span.index,
                            scrollY = scroll.value,
                            sizer = sizer,
                            metrics = metrics,
                            tint = tint,
                            open = openChip == span.chip,
                            onOpen = { openChip = span.chip },
                            onClose = { openChip = null },
                            onRemove = {
                                openChip = null
                                val now = state.text
                                val at = now.indexOf(span.chip)
                                if (at >= 0) {
                                    val removed = draft.remove(DraftText(now.toString(), state.selection.start, state.selection.end), at)
                                    state.edit {
                                        replace(0, length, removed.text)
                                        selection = TextRange(removed.selectionStart, removed.selectionEnd)
                                    }
                                }
                            },
                            onShowInChat = { openChip = null; onShowInChat(it) },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun ChipOverlay(
    chip: Char,
    passage: Passage,
    result: TextLayoutResult,
    index: Int,
    scrollY: Int,
    sizer: ChipSizer,
    metrics: ChipMetrics,
    tint: Color,
    open: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    onShowInChat: (Passage) -> Unit,
) {
    val density = LocalDensity.current
    val colors = Nadi2Theme.colors
    val box = result.getBoundingBox(index)
    val line = result.getLineForOffset(index)
    val lineTop = result.getLineTop(line)
    val lineBottom = result.getLineBottom(line)
    val heightPx = with(density) { metrics.height.toPx() }
    val marginPx = with(density) { metrics.margin.toPx() }
    val x = (box.left + marginPx).roundToInt()
    val y = ((lineTop + lineBottom - heightPx) / 2f - scrollY).roundToInt()
    val width = with(density) { (sizer.widthPx(chip) - 2 * marginPx).toDp() }
    val labelWidth = with(density) { sizer.labelWidthPx(chip).toDp() }
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.offset { IntOffset(x, y) }) {
        Row(
            Modifier
                .width(width)
                .height(metrics.height)
                .clip(shape)
                .background(tint.copy(alpha = if (open) 0.26f else 0.15f))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClickLabel = "Show passage", onClick = onOpen)
                .semantics { contentDescription = "Cite: ${passage.text}" }
                .padding(start = metrics.padStart, end = metrics.padEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Nadi2Icon(Nadi2Icons.Quote, metrics.icon, tint)
            Box(Modifier.width(metrics.gap))
            BasicText(
                chipLabel(passage), Modifier.width(labelWidth),
                style = metrics.labelStyle.copy(color = colors.foreground),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.width(metrics.gap))
            Box(
                Modifier
                    .size(metrics.close + 6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "Remove cited passage" },
                contentAlignment = Alignment.Center,
            ) { Nadi2Icon(Nadi2Icons.X, metrics.close, colors.mutedForeground) }
        }
        if (open) ChipPopover(passage, tint, onClose, onRemove, onShowInChat)
    }
}

/** Above the chip, its left edge on the chip's, kept inside the window. */
private object AboveAnchor : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = anchorBounds.left.coerceIn(8, maxOf(8, windowSize.width - popupContentSize.width - 8))
        val above = anchorBounds.top - popupContentSize.height - 8
        val y = if (above >= 8) above else anchorBounds.bottom + 8
        return IntOffset(x, y)
    }
}

@Composable
private fun ChipPopover(passage: Passage, tint: Color, onClose: () -> Unit, onRemove: () -> Unit, onShowInChat: (Passage) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Popup(popupPositionProvider = AboveAnchor, onDismissRequest = onClose, properties = PopupProperties(focusable = desktop)) {
        Column(
            Modifier.widthIn(max = if (desktop) 320.dp else 300.dp).menuSurface().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (passage.source.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(tint))
                    BasicText(passage.source, style = type.caption.copy(color = colors.mutedForeground))
                }
            }
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(tint))
                BasicText(passage.text, Modifier.padding(start = 10.dp), style = type.body.copy(color = colors.foreground))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PopoverAction(Nadi2Icons.CornerUpLeft, "Show in chat", colors.mutedForeground) { onShowInChat(passage) }
                PopoverAction(Nadi2Icons.X, "Remove", colors.destructive, onRemove)
            }
        }
    }
}

@Composable
private fun PopoverAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(icon, 15.dp, color)
        BasicText(label, style = Nadi2Theme.type.control.copy(color = color))
    }
}
