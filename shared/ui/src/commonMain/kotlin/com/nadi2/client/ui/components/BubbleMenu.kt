package com.nadi2.client.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.overlapping
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copy
import com.nadi2.client.ui.resources.chat_message_options
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Told after a message was copied, to say so. */
val LocalOnCopied = staticCompositionLocalOf<() -> Unit> { {} }

internal const val BUBBLE_TAG = "bubble"

private val MENU_WIDTH = 160.dp

/** Between the menu and the button or bubble it opens from. */
private val MENU_GAP = 8.dp

/** The 3-dot button as it looks, about as tall as a line of text. On touch it is tapped over a larger area. */
private val MORE_WIDTH = Nadi2Layout.controlHeightSm
private val MORE_HEIGHT = 22.dp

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
    val moreTop = Nadi2Theme.dimens.bubblePadding.calculateTopPadding() + (lineHeight - MORE_HEIGHT) / 2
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
            val beside = if (atEnd) -(MENU_WIDTH + MENU_GAP) else MORE_WIDTH + MENU_GAP
            MessageMenu(open && roomBeside, copied, DpOffset(beside, -MORE_HEIGHT), close)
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
            // The button as it looks ends at the bubble's edge; its tap area reaches past that and the line it takes.
            val past = (Nadi2Layout.touchTarget - MORE_WIDTH) / 2
            MoreButton(
                Modifier.offset(x = if (atEnd) past else -past).overlapping((Nadi2Layout.touchTarget - MORE_HEIGHT) / 2),
                onClick = { open = true },
            )
        }
    }
}

@Composable
private fun MoreButton(modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val tapArea = if (Nadi2Theme.isDesktop) Modifier else Modifier.size(Nadi2Layout.touchTarget)
    Box(
        modifier
            .then(tapArea)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(MORE_WIDTH, MORE_HEIGHT)
                .clip(RoundedCornerShape(Nadi2Radius.control))
                .background(if (hovered || pressed) colors.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Nadi2Icon(Nadi2Icons.Ellipsis, 14.dp, colors.mutedForeground, contentDescription = stringResource(Res.string.chat_message_options)) }
    }
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun MessageMenu(expanded: Boolean, copyText: String, offset: DpOffset, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    val onCopied = LocalOnCopied.current
    DropdownMenu(
        expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        containerColor = colors.dialog,
        border = BorderStroke(Nadi2Layout.hairline, colors.border),
        shape = RoundedCornerShape(if (desktop) 12.dp else Nadi2Radius.card),
        modifier = Modifier.width(if (desktop) MENU_WIDTH else 230.dp),
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(Res.string.chat_copy),
                    color = colors.foreground,
                    style = if (desktop) Nadi2Theme.type.body else Nadi2Theme.type.title.copy(fontWeight = FontWeight.Normal),
                )
            },
            leadingIcon = if (desktop) ({ Nadi2Icon(Nadi2Icons.Copy, 17.dp, colors.foreground) }) else null,
            trailingIcon = if (desktop) null else ({ Nadi2Icon(Nadi2Icons.Copy, 21.dp, colors.foreground) }),
            onClick = {
                onDismiss()
                clipboard.setText(AnnotatedString(copyText))
                onCopied()
            },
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
