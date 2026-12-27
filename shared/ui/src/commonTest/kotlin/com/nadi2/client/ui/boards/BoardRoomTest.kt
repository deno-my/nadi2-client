package com.nadi2.client.ui.boards

import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.SidebarViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoardRoomTest {
    @Test
    fun theListStaysWhereItTakesNothingFromFourColumnsAndTheItem() {
        assertEquals(960.dp, BoardRoomyWidth)
        assertFalse(listFitsBesideBoardItem(1470.dp, 264.dp, 360.dp))
        assertFalse(listFitsBesideBoardItem(1645.dp, 264.dp, 360.dp))
        assertTrue(listFitsBesideBoardItem(1646.dp, 264.dp, 360.dp))
        assertTrue(listFitsBesideBoardItem(1920.dp, 264.dp, 360.dp))
    }

    @Test
    fun aWiderListOrItemNeedsAWiderWindow() {
        assertFalse(listFitsBesideBoardItem(1646.dp, 265.dp, 360.dp))
        assertFalse(listFitsBesideBoardItem(1646.dp, 264.dp, 361.dp))
        // Never counted wider than they can be.
        assertTrue(listFitsBesideBoardItem(1922.dp, 900.dp, 900.dp))
        assertFalse(listFitsBesideBoardItem(1921.dp, 900.dp, 900.dp))
    }

    @Test
    fun theBoardsKeepAChoiceOfTheirOwn() {
        val preferences = InMemoryLocalPreferences()
        SidebarViewModel(preferences, SidebarViewModel.KEY_BOARDS_EXPANDED).toggle()
        assertFalse(SidebarViewModel(preferences, SidebarViewModel.KEY_BOARDS_EXPANDED).state.value.expanded)
        assertTrue(SidebarViewModel(preferences).state.value.expanded)
        SidebarViewModel(preferences).toggle()
        SidebarViewModel(preferences, SidebarViewModel.KEY_BOARDS_EXPANDED).toggle()
        assertTrue(SidebarViewModel(preferences, SidebarViewModel.KEY_BOARDS_EXPANDED).state.value.expanded)
        assertFalse(SidebarViewModel(preferences).state.value.expanded)
    }
}
