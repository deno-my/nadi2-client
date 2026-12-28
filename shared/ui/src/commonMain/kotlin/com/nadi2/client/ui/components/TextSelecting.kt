package com.nadi2.client.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.nadi2.client.ui.BackEdge
import com.nadi2.client.ui.PhonePages
import kotlin.math.abs

/** Which message's text is being selected on touch: one at a time, until something ends it. */
@Stable
internal class TextSelecting {
    private var message by mutableStateOf<Any?>(null)
    private var bubble: LayoutCoordinates? = null

    val on: Boolean get() = message != null

    fun isOf(message: Any): Boolean = this.message === message

    fun start(message: Any) {
        this.message = message
        bubble = null
    }

    fun placed(message: Any, bubble: LayoutCoordinates) {
        if (isOf(message)) this.bubble = bubble
    }

    /** Ends it, unless another message's text is being selected by now. */
    fun end(message: Any) {
        if (isOf(message)) end()
    }

    fun end() {
        message = null
        bubble = null
    }

    fun covers(area: LayoutCoordinates, at: Offset): Boolean {
        val shown = bubble?.takeIf { it.isAttached } ?: return false
        return area.isAttached && area.localToWindow(at) in shown.boundsInWindow()
    }
}

/** Shared by the messages of one screen or sheet, which also has [endsTextSelection]. */
internal val LocalTextSelecting = staticCompositionLocalOf<TextSelecting?> { null }

/**
 * A tap anywhere here but on the message whose text is being selected ends that, and still does
 * what it is on. So does a swipe back from the screen's edge, for which the pages stay where they
 * are (see [PhonePages]). A scroll or any other drag does not. The selection's handles and menu
 * are not here: they have layers of their own.
 */
@Composable
internal fun Modifier.endsTextSelection(selecting: TextSelecting): Modifier {
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    return onGloballyPositioned { area[0] = it }.pointerInput(selecting, ltr) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!selecting.on) return@awaitEachGesture
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: return@awaitEachGesture
                val moved = change.position - down.position
                if (moved.getDistance() > viewConfiguration.touchSlop) {
                    val fromEdge = if (ltr) down.position.x else size.width - down.position.x
                    val inward = if (ltr) moved.x else -moved.x
                    if (fromEdge <= BackEdge.toPx() && inward > abs(moved.y)) selecting.end()
                    return@awaitEachGesture
                }
                if (!change.pressed) break
            }
            if (area[0]?.let { selecting.covers(it, down.position) } != true) selecting.end()
        }
    }
}

internal enum class SelectionChoice { QUOTE, COPY, SELECT_ALL }

/**
 * The menu beside selected text: [choices] with their words, in that order, in place of the
 * system's own Copy and Select All. [onChoice] is told of a press, when the selection is still there.
 */
internal fun Modifier.selectionMenu(choices: List<Pair<SelectionChoice, String>>, onChoice: (SelectionChoice) -> Unit): Modifier =
    filterTextContextMenuComponents { it.key != TextContextMenuKeys.CopyKey && it.key != TextContextMenuKeys.SelectAllKey }
        .appendTextContextMenuComponents {
            for ((choice, label) in choices) selectionItem(choice, label) {
                if (choice != SelectionChoice.SELECT_ALL) close()
                onChoice(choice)
            }
        }

/** Adds an item to the menu beside selected text. Compose has this for each platform, but not for all of them. */
internal expect fun TextContextMenuBuilderScope.selectionItem(key: Any, label: String, onClick: TextContextMenuSession.() -> Unit)

/**
 * Hears the system's way back while text is selected: Android's Back, and on an iPhone the swipe
 * from the left edge and VoiceOver's escape gesture.
 */
@Composable
internal expect fun SelectionBack(onBack: () -> Unit)
