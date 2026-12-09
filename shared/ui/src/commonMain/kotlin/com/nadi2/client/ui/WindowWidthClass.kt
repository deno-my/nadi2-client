package com.nadi2.client.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How wide the app's window is, the one layout decision the shared screens make. A phone (and a
 * narrow window) is [COMPACT]: one screen at a time with the side menu. A Mac, an iPad or a wide
 * window is [EXPANDED]: the rail, the chat list and the chat side by side, with the bot profile
 * as an inspector at the right.
 */
enum class WindowWidthClass {
    COMPACT,
    EXPANDED,
    ;

    companion object {
        fun of(width: Dp): WindowWidthClass = if (width >= TwoPaneMinWidth) EXPANDED else COMPACT
    }
}

/** Wider than this, the app shows the rail and the chat list beside the chat pane (Mac, iPad, desktop). */
val TwoPaneMinWidth = 700.dp

/**
 * The narrowest the open chat may get beside the bot profile inspector. In a window too narrow
 * for both, the inspector covers the chat's end instead of squeezing it.
 */
val ChatBesideInspectorMinWidth = 420.dp
