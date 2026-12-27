package com.nadi2.client.ui.computers

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.RailWidth
import com.nadi2.client.ui.SplitPaneWidth
import com.nadi2.client.ui.WindowWidthClass
import com.nadi2.client.ui.pages.ChatWidthBesidePage
import com.nadi2.client.ui.theme.Nadi2Layout

/** The chat's width beside a computer that has room enough: about 60 letters to a line. */
internal val ChatWidthBesideComputer = 560.dp

/** The narrowest a computer is beside the chat. In less room it covers the chat, and its bar moves buttons into the menu. */
internal val ComputerMinWidth = 420.dp

/** A computer this wide has room enough. Only what is left after it widens the chat, or keeps the chat list. */
internal val ComputerRoomyWidth = 840.dp

/** Whether the computer fits beside the chat, in the [room] the two share. */
internal fun computerFitsBesideChat(room: Dp): Boolean = room >= ChatWidthBesidePage + Nadi2Layout.hairline + ComputerMinWidth

/** Whether the chat fits beside a computer that has the whole window, [windowWidth] wide. */
internal fun chatFitsFullWindow(windowWidth: Dp): Boolean =
    WindowWidthClass.of(windowWidth) == WindowWidthClass.EXPANDED && computerFitsBesideChat(windowWidth - Nadi2Layout.panelGap * 2)

/** The chat's width beside the computer, in the [room] the two share. */
internal fun chatWidthBesideComputer(room: Dp): Dp = (room - Nadi2Layout.hairline - ComputerRoomyWidth).coerceIn(ChatWidthBesidePage, ChatWidthBesideComputer)

/**
 * Whether a chat list that asks for [listWidth] can stay in a window [windowWidth] wide while a computer or a
 * page is open: it takes nothing from a computer and its chat. A page goes by the same width, so that the
 * list does the same for both.
 */
internal fun listFitsBesideOpenChat(windowWidth: Dp, listWidth: Dp): Boolean {
    val room = windowWidth - RailWidth - Nadi2Layout.panelGap - SplitPaneWidth.clamp(listWidth, windowWidth) - Nadi2Layout.hairline
    return room >= ChatWidthBesideComputer + Nadi2Layout.hairline + ComputerRoomyWidth
}
