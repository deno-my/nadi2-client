package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.overlapping
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copy
import com.nadi2.client.ui.resources.chat_message_options
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.stringResource

/** Told after a message was copied, to say so. */
val LocalOnCopied = staticCompositionLocalOf<() -> Unit> { {} }

internal const val BUBBLE_TAG = "bubble"
internal const val MENU_TAG = "message-menu"

/** The menu on a computer, sized as a macOS context menu. */
private val MENU_WIDTH = 120.dp

/** The menu on touch, sized by the iOS system menu's rows. */
private val TOUCH_MENU_WIDTH = 180.dp

/** Between the menu and the button or bubble it opens from. */
private val MENU_GAP = 8.dp

/** What a phone's 3-dot button adds under its bubble. It is tapped over more than that. */
private val MORE_LINE = 22.dp

/**
 * A bubble on its side of the transcript, no wider than [fraction] of it, with the message menu
 * when there is [copyText]. On a computer the text can be selected, and Copy then takes only the
 * selection. The menu opens beside the bubble (under it when the window has no room there, so it
 * never covers the message) from a right-click or from the button that shows while the pointer is
 * over the message. On touch it opens under the bubble from a long press, or from a button there
 * ([moreUnderneath]).
 */
@Composable
internal fun BubbleSlot(
    fraction: Float,
    atEnd: Boolean,
    copyText: String?,
    moreUnderneath: Boolean,
    modifier: Modifier = Modifier,
    bubble: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (atEnd) Alignment.CenterEnd else Alignment.CenterStart) {
        val width = Modifier.widthIn(max = maxWidth * fraction)
        when {
            copyText.isNullOrBlank() -> Box(width.testTag(BUBBLE_TAG)) { bubble() }
            Nadi2Theme.isDesktop -> PointerBubble(copyText, atEnd, width, bubble)
            else -> TouchBubble(copyText, atEnd, moreUnderneath, width, bubble)
        }
    }
}

@Composable
private fun PointerBubble(copyText: String, atEnd: Boolean, width: Modifier, bubble: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selection = rememberSelectionState()
    // Read at the press: the button and the menu both take the focus, which drops the selection.
    var selected by remember { mutableStateOf("") }
    val readSelection = { selected = selection.selectedTexts.joinToString("\n") { it.text } }
    val copied = selected.ifEmpty { copyText }
    val close = {
        open = false
        selected = ""
    }
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val window = LocalWindowInfo.current
    val menuRoom = with(LocalDensity.current) { (MENU_WIDTH + MENU_GAP).toPx() }
    var roomBeside by remember { mutableStateOf(true) }
    // Level with the first line of the message.
    val lineHeight = with(LocalDensity.current) { Nadi2Theme.type.body.lineHeight.toDp() }
    val moreTop = Nadi2Theme.dimens.bubblePadding.calculateTopPadding() + (lineHeight - Nadi2Layout.controlHeightSm) / 2
    val more: @Composable () -> Unit = {
        Box(
            Modifier
                .padding(top = moreTop.coerceAtLeast(0.dp))
                .alpha(if (hovered || focused || open) 1f else 0f)
                .beforePress(readSelection)
                .onFocusChanged { focused = it.hasFocus }
                .onGloballyPositioned {
                    val button = it.boundsInWindow(clipBounds = false)
                    roomBeside = if (atEnd) button.left >= menuRoom else button.right + menuRoom <= window.containerSize.width
                },
        ) {
            MoreButton(Modifier, onClick = { open = true })
            val beside = if (atEnd) -(MENU_WIDTH + MENU_GAP) else Nadi2Layout.controlHeightSm + MENU_GAP
            MessageMenu(open && roomBeside, copied, DpOffset(beside, -Nadi2Layout.controlHeightSm), close)
        }
    }
    Row(Modifier.hoverable(interaction), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (atEnd) more()
        Box(Modifier.weight(1f, fill = false).then(width).testTag(BUBBLE_TAG).onSecondaryPress {
            readSelection()
            open = true
        }) {
            SelectionContainer(selection) { bubble() }
            MessageMenu(open && !roomBeside, copied, DpOffset(0.dp, MENU_GAP), close)
        }
        if (!atEnd) more()
    }
}

@Composable
private fun TouchBubble(copyText: String, atEnd: Boolean, moreUnderneath: Boolean, width: Modifier, bubble: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val options = stringResource(Res.string.chat_message_options)
    Column(horizontalAlignment = if (atEnd) Alignment.End else Alignment.Start) {
        Box(
            width
                .testTag(BUBBLE_TAG)
                .semantics { onLongClick(options) { open = true; true } }
                .onLongPress {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    open = true
                },
        ) {
            bubble()
            MessageMenu(open, copyText, DpOffset(0.dp, MENU_GAP)) { open = false }
        }
        if (moreUnderneath) {
            // Its glyph lines up near the bubble's edge, and its tap area reaches past the line it takes.
            MoreButton(
                Modifier.offset(x = if (atEnd) 6.dp else (-6).dp).overlapping((Nadi2Layout.touchTarget - MORE_LINE) / 2),
                onClick = { open = true },
            )
        }
    }
}

@Composable
private fun MoreButton(modifier: Modifier, onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Nadi2IconButton(
        Nadi2Icons.Ellipsis,
        stringResource(Res.string.chat_message_options),
        onClick,
        modifier,
        tint = Nadi2Theme.colors.mutedForeground,
        iconSize = if (desktop) 16.dp else 18.dp,
        size = if (desktop) Nadi2Layout.controlHeightSm else Nadi2Layout.touchTarget,
        square = true,
    )
}

/**
 * The message menu: Copy, as compact as the system's own context menu. Material's dropdown menu
 * cannot be used for it, as its rows are at least 48 points and it pads them by 8 above and below.
 */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun MessageMenu(expanded: Boolean, copyText: String, offset: DpOffset, onDismiss: () -> Unit) {
    if (!expanded) return
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    val density = LocalDensity.current
    // On touch the menu also stays clear of the status bar and the home indicator.
    val position = with(density) {
        MenuPosition(IntOffset(offset.x.roundToPx(), offset.y.roundToPx()), margin = (if (desktop) 8.dp else 48.dp).roundToPx())
    }
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else Nadi2Radius.card)
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        // The menu takes the focus to hear Escape and the arrow keys: Android's Popup has no key handler of its own.
        val focus = LocalFocusManager.current
        val keys = remember { FocusRequester() }
        LaunchedEffect(Unit) { keys.requestFocus() }
        Column(
            Modifier
                .width(if (desktop) MENU_WIDTH else TOUCH_MENU_WIDTH)
                .testTag(MENU_TAG)
                .menuShadow(shape)
                .clip(shape)
                .background(colors.dialog)
                .border(Nadi2Layout.hairline, colors.border, shape)
                .padding(if (desktop) 5.dp else 0.dp)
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
            MenuRow(Nadi2Icons.Copy, stringResource(Res.string.chat_copy)) {
                onDismiss()
                clipboard.setText(AnnotatedString(copyText))
                onCopied()
            }
        }
    }
}

/** One choice in the menu: the icon before the word on a computer, after it on touch. */
@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val body = Nadi2Theme.type.body
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (desktop) Nadi2Layout.controlHeightXs else Nadi2Layout.touchTarget)
            .clip(RoundedCornerShape(if (desktop) Nadi2Radius.mark else 0.dp))
            .background(if (hovered || pressed || focused) colors.accent else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (desktop) 6.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (desktop) Nadi2Icon(icon, 14.dp, colors.foreground, contentDescription = null)
        Text(label, Modifier.weight(1f), color = colors.foreground, style = if (desktop) body.copy(fontSize = 13.sp, lineHeight = 16.sp) else body)
        if (!desktop) Nadi2Icon(icon, 20.dp, colors.foreground, contentDescription = null)
    }
}

/**
 * [offset] from the bottom left of what the menu opens from, and kept in the window, [margin] from
 * its top and bottom. A menu meant to open underneath goes above when there is no room there.
 */
private class MenuPosition(private val offset: IntOffset, private val margin: Int) : PopupPositionProvider {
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

/** Takes the right-click before the text selection does, which would open a menu of its own. */
@Composable
private fun Modifier.onSecondaryPress(action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    latest()
                }
            }
        }
    }
}

/** A long press anywhere, also on a link or a button inside, which then does not act on the release. */
@Composable
private fun Modifier.onLongPress(action: () -> Unit): Modifier {
    val latest by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (awaitLongPressOrCancellation(down.id) != null) {
                latest()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}
