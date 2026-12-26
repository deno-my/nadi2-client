package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import com.nadi2.client.ui.boards.BOARDS_MAC_WIDTH
import com.nadi2.client.ui.boards.BoardsMacMock
import com.nadi2.client.ui.boards.BoardsMacPicture
import com.nadi2.client.ui.boards.BoardsPhoneMock
import com.nadi2.client.ui.boards.BoardsPhonePicture

/** Mockups of Boards on a Mac and an iPhone: every picture in dark, the Kanban in light too. */
internal fun boardsMockShots(phone: Boolean, dark: Boolean, shot: (name: String, window: Pair<Int, Int>?, content: @Composable () -> Unit) -> Unit) {
    if (phone) {
        fun picture(name: String, of: BoardsPhonePicture) = shot("boards-mock-phone-$name", null) { BoardsPhoneMock(of) }
        picture("4-board", BoardsPhonePicture.KANBAN)
        if (!dark) return
        picture("1-menu", BoardsPhonePicture.MENU)
        picture("1b-menu-higher", BoardsPhonePicture.MENU_HIGHER)
        picture("2-lists", BoardsPhonePicture.BOARDS)
        picture("3-first-visit", BoardsPhonePicture.FIRST_VISIT)
        picture("4b-move-to", BoardsPhonePicture.MOVE_TO)
        picture("5-list-view", BoardsPhonePicture.LIST)
        picture("6-item", BoardsPhonePicture.ITEM)
        picture("7-new-item", BoardsPhonePicture.NEW_ITEM)
        picture("8-calendar", BoardsPhonePicture.CALENDAR)
    } else {
        fun picture(name: String, of: BoardsMacPicture) = shot("boards-mock-mac-$name", BOARDS_MAC_WIDTH to 820) { BoardsMacMock(of) }
        picture("2-board", BoardsMacPicture.KANBAN)
        if (!dark) return
        picture("1-first-visit", BoardsMacPicture.FIRST_VISIT)
        picture("3-table", BoardsMacPicture.TABLE)
        picture("4-calendar", BoardsMacPicture.CALENDAR)
        picture("5-item-open", BoardsMacPicture.ITEM_OPEN)
        picture("6-edit-columns", BoardsMacPicture.EDIT_COLUMNS)
        picture("7-ask-a-bot", BoardsMacPicture.ASK_A_BOT)
    }
}
