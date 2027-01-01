package com.nadi2.client.ui.quotes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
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
import com.nadi2.client.ui.components.pageLinksAsTitles
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_remove_quote
import com.nadi2.client.ui.resources.quote_chip
import com.nadi2.client.ui.resources.quote_chip_open
import com.nadi2.client.ui.resources.quote_count
import com.nadi2.client.ui.resources.quote_remove
import com.nadi2.client.ui.resources.quote_show_in_chat
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.readableOn
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * How a chip is drawn: the chip character is styled transparent, at a 1sp font size, with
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
private fun chipLabel(passage: Passage): String = pageLinksAsTitles(passage.text).replace('\n', ' ').trim()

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

    /** How far under a chip's top its label's baseline is. */
    val baselinePx: Float by lazy {
        val label = measurer.measure("x", metrics.labelStyle)
        with(density) { (metrics.height.toPx() - label.size.height) / 2f } + label.firstBaseline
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

/** What was last copied or cut with chips in it: the text with them, and as other apps got it. */
private class CopiedChips {
    var raw = ""
    var shared = ""

    /** What the last edit took out: a cut deletes before it writes the clipboard, when the selection is gone. */
    var deleted = ""
}

/**
 * Keeps the draft's rules on every edit from the keyboard, an IME or the clipboard. What was cut
 * with chips in it is pasted with them. [onTooLong] is told of an edit refused for its length.
 */
@OptIn(ExperimentalFoundationApi::class)
private class ChipInput(private val draft: CiteDraft, private val copied: CopiedChips, private val onTooLong: () -> Unit) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        copied.deleted = if (changes.changeCount == 1 && changes.getRange(0).collapsed) changes.getOriginalRange(0).let { originalText.substring(it.min, it.max) } else ""
        // Chips copied and still in the text go in as words, as a chip is there only once.
        if (changes.changeCount == 1 && copied.shared.isNotEmpty() && copied.raw.none { isChipChar(it) && it in originalText }) {
            val put = changes.getRange(0)
            if (put.length == copied.shared.length && asCharSequence().substring(put.min, put.max) == copied.shared) {
                replace(put.min, put.max, copied.raw)
                selection = TextRange(put.min + copied.raw.length)
            }
        }
        val proposed = DraftText(asCharSequence().toString(), selection.start, selection.end)
        val ok = draft.filter(originalText, proposed)
        when {
            ok == null -> {
                revertAllChanges()
                onTooLong()
            }
            ok.text != proposed.text -> {
                replace(0, length, ok.text)
                selection = TextRange(ok.selectionStart, ok.selectionEnd)
            }
        }
    }
}

/** Puts a chip for [passage] at [state]'s caret. False when the draft holds [MAX_CITES]. */
fun citeInto(state: TextFieldState, draft: CiteDraft, passage: Passage): Boolean {
    val next = draft.insert(state.draftText(), passage) ?: return false
    state.show(next)
    return true
}

private fun TextFieldState.draftText() = DraftText(text.toString(), selection.start, selection.end)

private fun TextFieldState.show(value: DraftText) = edit {
    replace(0, length, value.text)
    selection = TextRange(value.selectionStart, value.selectionEnd)
}

/** Both of two transformations, each adding its styles. */
@OptIn(ExperimentalFoundationApi::class)
private data class BothOutputs(val first: OutputTransformation, val second: OutputTransformation) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        with(first) { transformOutput() }
        with(second) { transformOutput() }
    }
}

/** Copying from [state] gives other apps the passages as quotes, not the characters that stand for their chips. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun rememberChipClipboard(state: TextFieldState, draft: CiteDraft, copied: CopiedChips): Clipboard {
    val clipboard = LocalClipboard.current
    val texts = LocalClipboardManager.current
    return remember(clipboard, texts, state, draft) {
        object : Clipboard by clipboard {
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val picked = if (state.selection.collapsed) copied.deleted else state.text.substring(state.selection.min, state.selection.max)
                if (picked.none(::isChipChar)) return clipboard.setClipEntry(clipEntry)
                copied.raw = picked
                copied.shared = draft.copied(picked)
                texts.setText(AnnotatedString(copied.shared))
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
    onTooLong: () -> Unit = {},
    /** Sees each edit after the chips' own rules. */
    inputTransformation: InputTransformation? = null,
    /** Styles the rest of the text. */
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val body = Nadi2Theme.type.body
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val metrics = chipMetrics(desktop, body)
    val sizer = remember(draft, measurer, metrics, density) { ChipSizer(draft, measurer, metrics, density) }
    val output = remember(sizer, density) { ChipOutput(sizer, density) }
    val copied = remember(draft) { CopiedChips() }
    val clipboard = rememberChipClipboard(state, draft, copied)
    val tooLong by rememberUpdatedState(onTooLong)
    val rules = remember(draft) { ChipInput(draft, copied) { tooLong() } }
    val input = remember(rules, inputTransformation) { inputTransformation?.let { rules.then(it) } ?: rules }
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    var openChip by remember(draft) { mutableStateOf<Char?>(null) }
    // The chips are characters a screen reader cannot say, so the field tells how many it holds.
    val count = draft.chipCount(state.text)
    val said = if (count == 0) placeholder else placeholder + ", " + pluralStringResource(Res.plurals.quote_count, count, count)

    CompositionLocalProvider(LocalClipboard provides clipboard) { BasicTextField(
        state = state,
        modifier = modifier.semantics { contentDescription = said },
        inputTransformation = input,
        outputTransformation = outputTransformation?.let { BothOutputs(output, it) } ?: output,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        textStyle = body.copy(color = colors.foreground),
        cursorBrush = SolidColor(colors.foreground),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
        scrollState = scroll,
        onTextLayout = { getResult -> layout = getResult },
        decorator = TextFieldDecorator { inner ->
            // Chips scrolled away are cut off. One on the first line stands a little over it.
            Box(Modifier.drawWithContent { clipRect(top = -4.dp.toPx()) { this@drawWithContent.drawContent() } }) {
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
                                val at = state.text.indexOf(span.chip)
                                if (at >= 0) state.show(draft.remove(state.draftText(), at))
                            },
                            onShowInChat = { openChip = null; onShowInChat(it) },
                        )
                    }
                }
            }
        },
    ) }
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
    val marginPx = with(density) { metrics.margin.toPx() }
    val x = (box.left + marginPx).roundToInt()
    // The label stands on the same line as the words around it.
    val y = (result.getLineBaseline(line) - sizer.baselinePx - scrollY).roundToInt()
    val width = with(density) { (sizer.widthPx(chip) - 2 * marginPx).toDp() }
    val labelWidth = with(density) { sizer.labelWidthPx(chip).toDp() }
    val shape = RoundedCornerShape(6.dp)
    val fill = tint.copy(alpha = if (open) 0.26f else 0.15f)
    // A bright bot colour is lost as an icon on its own pale tint.
    val mark = remember(tint, fill, colors) { readableOn(tint, fill.compositeOver(colors.composerFill), colors.foreground) }
    val said = stringResource(Res.string.quote_chip, pageLinksAsTitles(passage.text))
    val remove = stringResource(Res.string.chat_remove_quote)
    Box(Modifier.offset { IntOffset(x, y) }) {
        Row(
            Modifier
                .width(width)
                .height(metrics.height)
                .clip(shape)
                .background(fill)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClickLabel = stringResource(Res.string.quote_chip_open), onClick = onOpen)
                .semantics { contentDescription = said }
                .padding(start = metrics.padStart, end = metrics.padEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Nadi2Icon(Nadi2Icons.Quote, metrics.icon, mark)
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
                    .semantics { contentDescription = remove },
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
                BasicText(pageLinksAsTitles(passage.text), Modifier.padding(start = 10.dp).heightIn(max = 240.dp).verticalScroll(rememberScrollState()), style = type.body.copy(color = colors.foreground))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PopoverAction(Nadi2Icons.CornerUpLeft, stringResource(Res.string.quote_show_in_chat), colors.mutedForeground) { onShowInChat(passage) }
                PopoverAction(Nadi2Icons.X, stringResource(Res.string.quote_remove), colors.destructive, onRemove)
            }
        }
    }
}

@Composable
private fun PopoverAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(icon, 15.dp, color)
        BasicText(label, style = Nadi2Theme.type.control.copy(color = color))
    }
}
