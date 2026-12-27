package com.nadi2.client.ui.boards

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.SplitEndPaneWidth
import com.nadi2.client.ui.splitRoomBesideLeft
import com.nadi2.client.ui.theme.Nadi2Layout

/** A Kanban column this wide shows a card's title and details without squeezing them. */
private val ColumnRoomyWidth = 220.dp

/** The columns a board is given room for, whatever it has, so that the list does the same beside every board and view. */
private const val ROOMY_COLUMNS = 4

/** A board this wide has room enough: 960. Only what is left keeps the list of boards beside an open item. */
internal val BoardRoomyWidth = PageInset * 2 + ColumnRoomyWidth * ROOMY_COLUMNS + ColumnGap * (ROOMY_COLUMNS - 1)

/**
 * Whether a list of boards that asks for [listWidth] can stay in a window [windowWidth] wide while an item
 * that asks for [itemWidth] is open: it takes nothing from the board's [BoardRoomyWidth].
 */
internal fun listFitsBesideBoardItem(windowWidth: Dp, listWidth: Dp, itemWidth: Dp): Boolean =
    splitRoomBesideLeft(windowWidth, listWidth) >= BoardRoomyWidth + Nadi2Layout.hairline + SplitEndPaneWidth.clamp(itemWidth)
