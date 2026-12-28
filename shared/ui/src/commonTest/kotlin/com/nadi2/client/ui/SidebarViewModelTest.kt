package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SidebarViewModelTest {
    @Test
    fun startsExpandedWhenNothingWasSaved() {
        val prefs = InMemoryLocalPreferences()
        assertTrue(SidebarViewModel(prefs).state.value.expanded)
        // Opening with the default writes nothing.
        assertNull(prefs.boolean(SidebarViewModel.KEY_EXPANDED))
    }

    @Test
    fun toggleCollapsesAndExpands() {
        val vm = SidebarViewModel(InMemoryLocalPreferences())
        vm.toggle()
        assertFalse(vm.state.value.expanded)
        vm.toggle()
        assertTrue(vm.state.value.expanded)
    }

    @Test
    fun choiceIsSavedAndRestoredOnTheNextLaunch() {
        val prefs = InMemoryLocalPreferences()
        SidebarViewModel(prefs).toggle()
        assertEquals(false, prefs.boolean(SidebarViewModel.KEY_EXPANDED))
        assertFalse(SidebarViewModel(prefs).state.value.expanded, "a new launch opens collapsed")
        SidebarViewModel(prefs).setExpanded(true)
        assertTrue(SidebarViewModel(prefs).state.value.expanded)
    }

    @Test
    fun aChoiceSavedByTheFirstSidebarStillApplies() {
        val prefs = InMemoryLocalPreferences(mapOf("sidebar.listOpen" to false))
        assertFalse(SidebarViewModel(prefs).state.value.expanded)
    }

    @Test
    fun settingTheSameValueWritesNothing() {
        val writes = mutableListOf<Boolean>()
        val prefs = object : LocalPreferences {
            override fun boolean(key: String): Boolean? = null
            override fun setBoolean(key: String, value: Boolean) {
                writes += value
            }
            override fun string(key: String): String? = null
            override fun setString(key: String, value: String) = Unit
        }
        val vm = SidebarViewModel(prefs)
        vm.setExpanded(true)
        assertEquals(emptyList(), writes)
        vm.setExpanded(false)
        vm.setExpanded(false)
        assertEquals(listOf(false), writes)
    }

    @Test
    fun whatStandsBesideTheChatHidesItWhereItDoesNotFitAndGivesTheKeptChoiceBack() {
        val prefs = InMemoryLocalPreferences()
        val vm = SidebarViewModel(prefs)
        vm.besideChat("a", fits = true)
        assertTrue(vm.state.value.expanded)
        vm.besideChat("a", fits = false)
        assertFalse(vm.state.value.expanded)
        vm.besideChat(null, fits = false)
        assertTrue(vm.state.value.expanded)
        assertNull(prefs.boolean(SidebarViewModel.KEY_EXPANDED))
    }

    @Test
    fun aChoiceLastsUntilNothingStandsBesideTheChatAndIsNotKept() {
        val prefs = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to false))
        val vm = SidebarViewModel(prefs)
        vm.besideChat("a", fits = false)
        vm.setExpanded(true)
        assertTrue(vm.state.value.expanded)
        // The window gets narrower: what the person asked for stays.
        vm.besideChat("a", fits = true)
        vm.besideChat("a", fits = false)
        assertTrue(vm.state.value.expanded)
        // Beside another chat it starts afresh.
        vm.besideChat("b", fits = false)
        assertFalse(vm.state.value.expanded)
        vm.toggle()
        assertTrue(vm.state.value.expanded)
        vm.besideChat(null, fits = true)
        assertFalse(vm.state.value.expanded)
        assertEquals(false, prefs.boolean(SidebarViewModel.KEY_EXPANDED))
        // What was chosen before is forgotten: the same chat starts afresh too.
        vm.setExpanded(true)
        vm.besideChat("b", fits = false)
        assertFalse(vm.state.value.expanded)
    }

    @Test
    fun aListThePersonHidStaysHiddenWhereItFits() {
        val vm = SidebarViewModel(InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to false)))
        vm.besideChat("a", fits = true)
        assertFalse(vm.state.value.expanded)
        vm.besideChat(null, fits = true)
        assertFalse(vm.state.value.expanded)
    }
}

class AppRailTest {
    @Test
    fun botsArtifactsBoardsAndUsageOnTopConnectAndSettingsAtTheBottom() {
        assertEquals(listOf(Destination.CHATS, Destination.ARTIFACTS, Destination.BOARDS, Destination.USAGE), RailTopItems.map { it.destination })
        assertEquals(listOf(Destination.CONNECT, Destination.SETTINGS), RailBottomItems.map { it.destination })
    }

    @Test
    fun appConnectHasTheSameIconOnAComputerAndAPhone() {
        assertEquals(PhoneSettingsRow.APP_CONNECT.icon, Destination.CONNECT.railIcon)
    }

    @Test
    fun onlyBotsBoardsUsageAndSettingsHaveASecondSidebar() {
        assertEquals(setOf(Destination.CHATS, Destination.BOARDS, Destination.USAGE, Destination.SETTINGS), Destination.entries.filter { it.hasSecondSidebar }.toSet())
        Destination.entries.forEach { assertEquals(it.hasSecondSidebar, secondSidebarWidth(it) > 0.dp, it.name) }
    }

    @Test
    fun everyPlaceIsInTheBarOnce() {
        val all = (RailTopItems + RailBottomItems).map { it.destination }
        assertEquals(Destination.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
    }
}
