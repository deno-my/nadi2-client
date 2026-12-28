package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.thread.MESSAGE_REACTIONS
import com.nadi2.client.ui.LocalRowSwipe
import com.nadi2.client.ui.ReplyArrow
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.quotes.withoutPadding
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_helper_reply
import com.nadi2.client.ui.resources.chat_copy
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.resources.chat_message_options
import com.nadi2.client.ui.resources.chat_pin
import com.nadi2.client.ui.resources.chat_quote
import com.nadi2.client.ui.resources.chat_reaction_add
import com.nadi2.client.ui.resources.chat_reaction_remove
import com.nadi2.client.ui.resources.chat_select_stop
import com.nadi2.client.ui.resources.chat_select_text
import com.nadi2.client.ui.resources.chat_unpin
import com.nadi2.client.ui.resources.menu_select_all
import com.nadi2.client.ui.resources.read_aloud
import com.nadi2.client.ui.resources.read_stop
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

/** Told after a message was copied, to say so. */
val LocalOnCopied = staticCompositionLocalOf<() -> Unit> { {} }

/** Quotes the texts selected in the message, or with none the message, in a reply; null where that is not possible. */
internal val LocalOnQuote = compositionLocalOf<((selected: List<AnnotatedString>) -> Unit)?> { null }

/** Of each message shown in a chat on a computer: quotes the text selected in it, and answers whether there was any. */
internal val LocalSelections = staticCompositionLocalOf<MutableList<() -> Boolean>?> { null }

/** What the message menu can do to its message besides Copy and, on touch, Quote. */
internal class MessageActions(
    /** Puts the person's emoji on the message or takes it back; null where the chat takes no reactions. */
    val onReact: ((emoji: String) -> Unit)? = null,
    /** The emoji the person has on the message. */
    val reacted: Set<String> = emptySet(),
    /** Pins the message or unpins it; null where the chat takes no pins. */
    val onPin: (() -> Unit)? = null,
    val pinned: Boolean = false,
    /** Reads the message aloud, or stops; null where it is not read. */
    val onRead: (() -> Unit)? = null,
    val reading: Boolean = false,
    /** Deletes a message that could not be sent; null for any other. */
    val onDelete: (() -> Unit)? = null,
    /** What features add to the menu. */
    val more: List<PlaceAction> = emptyList(),
)

/** The time of day of the message being drawn, shown beside its buttons on a computer; null where it has none. */
internal val LocalMessageTime = compositionLocalOf<String?> { null }

/** The message was just jumped to: its bubble wears a ring for a moment. */
internal val LocalBubbleRing = compositionLocalOf { false }

internal val LocalMessageActions = compositionLocalOf { MessageActions() }

internal const val BUBBLE_TAG = "bubble"
internal const val REACTION_ROW_TAG = "message-menu-reactions"
internal const val MENU_TAG = "message-menu"
internal const val BUTTONS_TIME_TAG = "message-buttons-time"

/** The menu on a computer, sized as a macOS context menu. */
private val MENU_WIDTH = 120.dp

/** The menu on touch, sized by the iOS system menu's rows. */
private val TOUCH_MENU_WIDTH = 180.dp

/** Wide enough for the row of emoji to react with, and for what features add. */
private val REACT_MENU_WIDTH = 204.dp
private val TOUCH_REACT_MENU_WIDTH = 236.dp

@Composable
private fun menuWidth(): Dp {
    val wide = LocalMessageActions.current.let { it.onReact != null || it.more.isNotEmpty() }
    return if (Nadi2Theme.isDesktop) (if (wide) REACT_MENU_WIDTH else MENU_WIDTH) else (if (wide) TOUCH_REACT_MENU_WIDTH else TOUCH_MENU_WIDTH)
}

/** Between the menu on touch and the bubble it opens from. */
private val MENU_GAP = 8.dp

/** Between a message and its buttons on a computer, and between those and its time. */
private val BUTTONS_GAP = 6.dp

/** How much of the room beside the messages their times may take. */
private val TIME_OVERHANG = 8.dp

/** Between the menu on a computer and the button it opens from, and around it in the window. */
private val MENU_BUTTON_GAP = 2.dp
private val MENU_MARGIN = 8.dp

/**
 * A bubble on its side of the transcript, no wider than [fraction] of it, with the message menu
 * when there is [copyText]. On a computer the text can be selected, and Copy then takes only the
 * selection. While the pointer is over the message it has Reply beside the menu's button, and its time. The menu opens under the button that shows while the pointer is over
 * the message, or at the pointer from a right-click. Text selected with the mouse has a Quote button of its own. On touch it opens under the bubble from a long press; Select text in it lets
 * the text be selected, with a menu beside it.
 */
@Composable
internal fun BubbleSlot(
    fraction: Float,
    atEnd: Boolean,
    copyText: String?,
    modifier: Modifier = Modifier,
    bubble: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (atEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        val width = Modifier.widthIn(max = minOf(maxWidth * fraction, Nadi2Theme.dimens.bubbleMaxWidth))
        when {
            copyText.isNullOrBlank() -> Box(width.testTag(BUBBLE_TAG)) {
                bubble()
                ReplyArrow()
            }
            Nadi2Theme.isDesktop -> PointerBubble(copyText, atEnd, width, bubble)
            else -> TouchBubble(copyText, atEnd, width, bubble)
        }
    }
}

@Composable
private fun PointerBubble(copyText: String, atEnd: Boolean, width: Modifier, bubble: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Where in the bubble the right-click was that opened the menu; null when the button did.
    var clicked by remember { mutableStateOf<IntOffset?>(null) }
    val selection = rememberSelectionState()
    // Read at the press: the button and the menu both take the focus, which drops the selection.
    var selected by remember { mutableStateOf(emptyList<AnnotatedString>()) }
    val readSelection = { selected = selection.selectedTexts }
    val quote by rememberUpdatedState(LocalOnQuote.current)
    val selections = LocalSelections.current
    DisposableEffect(selections, selection) {
        val quoteSelection = {
            val texts = selection.selectedTexts
            (texts.any { it.isNotBlank() } && quote != null).also { if (it) quote?.invoke(texts) }
        }
        selections?.add(quoteSelection)
        onDispose { selections?.remove(quoteSelection) }
    }
    val texts = remember { QuotableTexts() }
    var bubbleAt by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Where the mouse let go of a selection, in the bubble; null until it does, and once the button for it is gone.
    var released by remember { mutableStateOf<Offset?>(null) }
    var lines by remember { mutableStateOf<SelectedLines?>(null) }
    val area = LocalShownArea.current
    val findLines = {
        val at = released
        val from = bubbleAt?.takeIf { it.isAttached }
        lines = if (at == null || from == null) null else texts.find(selection.selectedTexts, from.localToWindow(at))?.takeIf { it.showIn(area?.invoke()) }
    }
    texts.onMoved = { if (released != null) findLines() }
    val close = {
        open = false
        selected = emptyList()
    }
    val reply = quote?.let { { it(emptyList()) } }
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val density = LocalDensity.current
    val position = remember(density, atEnd, clicked) {
        with(density) { PointerMenuPosition(atEnd, clicked, gap = MENU_BUTTON_GAP.roundToPx(), margin = MENU_MARGIN.roundToPx()) }
    }
    // Level with the last line of the message, where whoever has read it is.
    val lineHeight = with(LocalDensity.current) { Nadi2Theme.type.body.lineHeight.toDp() }
    val underButtons = Nadi2Theme.dimens.bubblePadding.calculateBottomPadding() + (lineHeight - Nadi2Layout.controlHeightSm) / 2
    // The arrow of a swipe comes where the buttons of your own message are.
    val pulled = LocalRowSwipe.current?.pulled == true
    val showsButtons = (hovered || focused || open) && !pulled
    val time = LocalMessageTime.current
    val buttons: @Composable () -> Unit = {
        Row(
            Modifier
                .alpha(if (showsButtons) 1f else 0f)
                .onFocusChanged { focused = it.hasFocus },
        ) {
            if (reply != null) ReplyButton(reply)
            Box(Modifier.beforePress(readSelection)) {
                MoreButton(onClick = {
                    clicked = null
                    open = true
                })
                MessageMenu(open && clicked == null, copyText, selected, position, onDismiss = close)
            }
        }
    }
    BesideBubble(atEnd, underButtons.coerceAtLeast(0.dp), Modifier.hoverable(interaction), buttons, time = if (showsButtons && time != null) ({
        Text(time, Modifier.testTag(BUTTONS_TIME_TAG), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.footnote, maxLines = 1, softWrap = false)
    }) else null) {
        Box(width.testTag(BUBBLE_TAG).onGloballyPositioned {
            bubbleAt = it
            if (released != null) findLines()
        }.onSelecting { at ->
            released = at?.takeIf { selection.selectedTexts.any { text -> text.isNotBlank() } }
            findLines()
        }.onPreviewKeyEvent { event ->
            (lines != null && event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) { released = null; lines = null } }
        }.onSecondaryPress { at ->
            readSelection()
            clicked = at.round()
            open = true
        }) {
            CompositionLocalProvider(LocalQuotableTexts provides texts) { SelectionContainer(selection) { bubble() } }
            ReplyArrow()
            val onQuote = quote
            val at = lines
            if (at != null && onQuote != null && !open && !pulled && selection.selectedTexts.any { it.isNotBlank() }) {
                SelectionQuote(at, onDismiss = { released = null; lines = null }) {
                    val chosen = selection.selectedTexts
                    released = null
                    lines = null
                    selection.clear()
                    onQuote(chosen)
                }
            }
            MessageMenu(open && clicked != null, copyText, selected, position, onDismiss = close)
        }
    }
}

@Composable
private fun TouchBubble(copyText: String, atEnd: Boolean, width: Modifier, bubble: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selecting = LocalTextSelecting.current ?: remember { TextSelecting() }
    val message = remember { Any() }
    val haptics = LocalHaptics.current
    val options = stringResource(Res.string.chat_message_options)
    DisposableEffect(selecting) { onDispose { selecting.end(message) } }
    if (selecting.isOf(message)) {
        SelectableBubble(width.onGloballyPositioned { selecting.placed(message, it) }, onEnd = { selecting.end(message) }, bubble)
        return
    }
    Box(
        width
            .testTag(BUBBLE_TAG)
            .semantics { onLongClick(options) { open = true; true } }
            .onLongPress {
                haptics.perform(HapticMoment.IMPACT)
                open = true
            },
    ) {
        bubble()
        ReplyArrow()
        // It stays clear of the status bar and the home indicator.
        val position = with(LocalDensity.current) { MenuPosition(IntOffset(0, MENU_GAP.roundToPx()), margin = 48.dp.roundToPx()) }
        MessageMenu(open, copyText, emptyList(), position, onSelectText = { selecting.start(message) }) { open = false }
    }
}

/**
 * A message whose text is being selected on touch, all of it to start with. The menu beside the
 * selection has Quote, Copy and Select All; the first two end it, as do letting the selection go
 * with a tap on the message and going back. A tap elsewhere is for [endsTextSelection].
 */
@Suppress("DEPRECATION") // As in the menu: the text clipboard works on every target.
@Composable
private fun SelectableBubble(modifier: Modifier, onEnd: () -> Unit, bubble: @Composable () -> Unit) {
    val selection = rememberSelectionState()
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val onQuote = LocalOnQuote.current
    val end by rememberUpdatedState(onEnd)
    val choose: (SelectionChoice) -> Unit = { choice ->
        val selected = selection.selectedTexts
        when (choice) {
            SelectionChoice.QUOTE -> {
                end()
                onQuote?.invoke(selected)
            }
            SelectionChoice.COPY -> {
                val text = selected.asCopied()
                end()
                if (text.isNotEmpty()) {
                    clipboard.setText(AnnotatedString(text))
                    onCopied()
                }
            }
            SelectionChoice.SELECT_ALL -> selection.selectAll()
        }
    }
    LaunchedEffect(selection) {
        // Once the text has been laid out.
        withFrameNanos {}
        selection.selectAll()
        // Empty texts are a selection too, whose handles have met.
        snapshotFlow { selection.selectedTexts.isEmpty() }.dropWhile { it }.first { it }
        end()
    }
    SelectionBack { end() }
    val quote = stringResource(Res.string.chat_quote)
    val copy = stringResource(Res.string.chat_copy)
    val all = stringResource(Res.string.menu_select_all)
    val stop = stringResource(Res.string.chat_select_stop)
    val choices = remember(onQuote != null, quote, copy, all) {
        listOfNotNull((SelectionChoice.QUOTE to quote).takeIf { onQuote != null }, SelectionChoice.COPY to copy, SelectionChoice.SELECT_ALL to all)
    }
    Box(
        modifier
            .testTag(BUBBLE_TAG)
            .selectionMenu(choices, choose)
            // One thing to a screen reader, whose actions do what the menu does.
            .semantics(mergeDescendants = true) {
                customActions = choices.filter { it.first != SelectionChoice.SELECT_ALL }.map { (choice, label) -> CustomAccessibilityAction(label) { choose(choice); true } } +
                    CustomAccessibilityAction(stop) { end(); true }
            },
    ) { SelectionContainer(selection) { bubble() } }
}

/** The selected words, without the space that pads the grey behind inline code. */
private fun List<AnnotatedString>.asCopied(): String = joinToString("\n") { it.withoutPadding() }

/**
 * The [bubble] with its [buttons] beside it, [underButtons] over its bottom edge and in the middle of
 * a bubble of one line, and the [time] past them. The time has no part in the size of this, so nothing
 * moves when it comes. Where the messages are too narrow for it there, it is over the buttons: that is
 * beside the bubble too, and never on what follows the message. Beside a bubble too low for both, the
 * buttons go down to its edge, and the time reaches a few points into the gap over the message.
 */
@Composable
private fun BesideBubble(atEnd: Boolean, underButtons: Dp, modifier: Modifier, buttons: @Composable () -> Unit, time: (@Composable () -> Unit)?, bubble: @Composable () -> Unit) {
    Layout(content = { Box { bubble() }; Box { buttons() }; time?.let { Box { it() } } }, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = BUTTONS_GAP.roundToPx()
        val beside = measurables[1].measure(loose)
        val message = measurables[0].measure(loose.copy(maxWidth = (loose.maxWidth - beside.width - gap).coerceAtLeast(0)))
        val clock = measurables.getOrNull(2)?.measure(Constraints())
        val width = message.width + gap + beside.width
        val height = maxOf(message.height, beside.height)
        val timePast = clock != null && loose.maxWidth - width + TIME_OVERHANG.roundToPx() >= gap + clock.width
        val lowest = height - beside.height
        val level = maxOf(lowest - underButtons.roundToPx(), lowest / 2)
        val top = if (clock == null || timePast) level else level.coerceAtLeast(minOf(clock.height, lowest))
        layout(width, height) {
            message.placeRelative(if (atEnd) beside.width + gap else 0, 0)
            beside.placeRelative(if (atEnd) 0 else message.width + gap, top)
            when {
                clock == null -> Unit
                timePast -> clock.placeRelative(if (atEnd) -gap - clock.width else width + gap, top + (beside.height - clock.height) / 2)
                else -> clock.placeRelative(if (atEnd) beside.width - clock.width else width - beside.width, top - clock.height)
            }
        }
    }
}

/** Answers the whole message with one press. */
@Composable
private fun ReplyButton(onClick: () -> Unit) {
    val label = stringResource(Res.string.card_helper_reply)
    HoverLabel(label, HoverLabelPlace.BELOW) {
        Nadi2IconButton(Nadi2Icons.Reply, label, onClick, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = Nadi2Layout.controlHeightSm, square = true)
    }
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    Nadi2IconButton(
        Nadi2Icons.Ellipsis,
        stringResource(Res.string.chat_message_options),
        onClick,
        tint = Nadi2Theme.colors.mutedForeground,
        iconSize = 16.dp,
        size = Nadi2Layout.controlHeightSm,
        square = true,
    )
}

/**
 * The message menu: Copy, of the text [selected] or else the whole message, and on touch Quote and
 * Select text; a computer has buttons for both. It is as compact as the system's own context menu. Material's dropdown menu
 * cannot be used for it, as its rows are at least 48 points and it pads them by 8 above and below.
 */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun MessageMenu(expanded: Boolean, copyText: String, selected: List<AnnotatedString>, position: PopupPositionProvider, onSelectText: (() -> Unit)? = null, onDismiss: () -> Unit) {
    if (!expanded) return
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val onQuote = LocalOnQuote.current
    val actions = LocalMessageActions.current
    val width = menuWidth()
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        // The menu takes the focus to hear Escape and the arrow keys: Android's Popup has no key handler of its own.
        val focus = LocalFocusManager.current
        val keys = remember { FocusRequester() }
        LaunchedEffect(Unit) { keys.requestFocus() }
        Column(
            Modifier
                .width(width)
                .testTag(MENU_TAG)
                .menuSurface()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.Escape -> onDismiss()
                        Key.DirectionDown -> focus.moveFocus(FocusDirection.Next)
                        Key.DirectionUp -> focus.moveFocus(FocusDirection.Previous)
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusRequester(keys)
                .focusable(),
        ) {
            actions.onReact?.let { react -> ReactionRow(actions.reacted, onReact = { onDismiss(); react(it) }) }
            MenuChoice(Nadi2Icons.Copy, stringResource(Res.string.chat_copy)) {
                onDismiss()
                clipboard.setText(AnnotatedString(selected.asCopied().ifEmpty { copyText }))
                onCopied()
            }
            if (onQuote != null && !Nadi2Theme.isDesktop) {
                MenuChoice(Nadi2Icons.Reply, stringResource(Res.string.chat_quote)) {
                    onDismiss()
                    onQuote(selected)
                }
            }
            actions.onPin?.let { pin ->
                MenuChoice(Nadi2Icons.Pin, stringResource(if (actions.pinned) Res.string.chat_unpin else Res.string.chat_pin)) {
                    onDismiss()
                    pin()
                }
            }
            actions.onRead?.let { read ->
                MenuChoice(if (actions.reading) Nadi2Icons.Square else Nadi2Icons.Volume, stringResource(if (actions.reading) Res.string.read_stop else Res.string.read_aloud)) {
                    onDismiss()
                    read()
                }
            }
            if (onSelectText != null) {
                MenuChoice(Nadi2Icons.TextSelect, stringResource(Res.string.chat_select_text)) {
                    onDismiss()
                    onSelectText()
                }
            }
            for (action in actions.more) MenuChoice(action.icon, action.label, destructive = action.destructive) {
                onDismiss()
                action.onClick()
            }
            actions.onDelete?.let { delete ->
                MenuChoice(Nadi2Icons.Trash2, stringResource(Res.string.chat_delete), destructive = true) {
                    onDismiss()
                    delete()
                }
            }
        }
    }
}

/**
 * [offset] from the bottom left of what the menu opens from, and kept in the window, [margin] from
 * its top and bottom. A menu meant to open underneath goes above when there is no room there.
 */
internal class MenuPosition(private val offset: IntOffset, private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val (width, height) = popupContentSize
        val start = anchorBounds.left + offset.x
        val x = if (start + width <= windowSize.width) start else anchorBounds.right - width
        val under = anchorBounds.bottom + offset.y
        val above = offset.y > 0 && under + height > windowSize.height - margin
        val y = if (above) anchorBounds.top - offset.y - height else under
        return IntOffset(
            x.coerceIn(0, (windowSize.width - width).coerceAtLeast(0)),
            y.coerceIn(margin, (windowSize.height - margin - height).coerceAtLeast(margin)),
        )
    }
}

/**
 * The message menu on a computer: [gap] under its button, on the side of it that is away from the
 * bubble, or at [clicked] in the bubble. Without room underneath it goes above; it stays [margin]
 * inside the window.
 */
internal class PointerMenuPosition(private val atEnd: Boolean, private val clicked: IntOffset?, private val gap: Int, private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val (width, height) = popupContentSize
        val right = windowSize.width - margin
        val bottom = windowSize.height - margin
        val from = if (clicked == null) anchorBounds else IntRect(anchorBounds.topLeft + clicked, IntSize.Zero)
        val between = if (clicked == null) gap else 0
        val x = when {
            clicked != null -> if (from.left + width <= right) from.left else from.left - width
            atEnd -> from.right - width
            else -> from.left
        }
        val under = from.bottom + between
        val y = if (under + height <= bottom) under else from.top - between - height
        return IntOffset(x.coerceIn(margin, (right - width).coerceAtLeast(margin)), y.coerceIn(margin, (bottom - height).coerceAtLeast(margin)))
    }
}

/** Told with null when the mouse is pressed here, as a selection may start, and with the place where it is let go, also outside. */
@Composable
private fun Modifier.onSelecting(action: (released: Offset?) -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            var pressed = false
            while (true) {
                // After the text under it has taken the event.
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.type == PointerEventType.Press) {
                    pressed = event.buttons.isPrimaryPressed
                    latest(null)
                } else if (event.type == PointerEventType.Release && pressed) {
                    pressed = false
                    latest(event.changes.first().position)
                }
            }
        }
    }
}

/** Told of a press before what is under the pointer acts on it. */
@Composable
private fun Modifier.beforePress(action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) latest()
            }
        }
    }
}

/** The emoji to react with, at the top of the message menu; those the person has on it are lit. */
@Composable
private fun ReactionRow(reacted: Set<String>, onReact: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (desktop) 0.dp else 8.dp, vertical = if (desktop) 2.dp else 6.dp).testTag(REACTION_ROW_TAG),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            for (emoji in MESSAGE_REACTIONS) {
                val on = emoji in reacted
                val label = stringResource(if (on) Res.string.chat_reaction_remove else Res.string.chat_reaction_add, emoji)
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                Box(
                    Modifier
                        .size(if (desktop) 30.dp else 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) colors.accent else if (hovered) colors.muted else Color.Transparent)
                        .then(if (on) Modifier.hairline(colors.border, RoundedCornerShape(8.dp)) else Modifier)
                        .hoverable(interaction)
                        .clickable(interaction, indication = null, role = Role.Button) { onReact(emoji) }
                        .clearAndSetSemantics {
                            contentDescription = label
                            selected = on
                            role = Role.Button
                            onClick(label) { onReact(emoji); true }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = if (desktop) 17.sp else 20.sp)
                }
            }
        }
        Box(Modifier.padding(vertical = 4.dp, horizontal = if (desktop) 4.dp else 0.dp).fillMaxWidth().height(Nadi2Layout.hairline).background(colors.border))
    }
}
