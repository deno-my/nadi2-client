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
}

class AppRailTest {
    @Test
    fun botsArtifactsAndUsageOnTopConnectAndSettingsAtTheBottom() {
        assertEquals(listOf(Destination.CHATS, Destination.ARTIFACTS, Destination.USAGE), RailTopItems.map { it.destination })
        assertEquals(listOf(Destination.CONNECT, Destination.SETTINGS), RailBottomItems.map { it.destination })
    }

    @Test
    fun onlyBotsAndSettingsHaveASecondSidebar() {
        assertEquals(setOf(Destination.CHATS, Destination.SETTINGS), Destination.entries.filter { it.hasSecondSidebar }.toSet())
        Destination.entries.forEach { assertEquals(it.hasSecondSidebar, secondSidebarWidth(it) > 0.dp, it.name) }
    }

    @Test
    fun artifactsUsageConnectAndTheProfileAreComingSoon() {
        assertEquals(setOf(Destination.ARTIFACTS, Destination.USAGE, Destination.CONNECT, Destination.PROFILE), Destination.entries.filter { it.comingSoon }.toSet())
    }

    @Test
    fun everyPlaceButThePhonesProfileIsInTheBarOnce() {
        val all = (RailTopItems + RailBottomItems).map { it.destination }
        assertEquals(Destination.entries.toSet() - Destination.PROFILE, all.toSet())
        assertEquals(all.size, all.toSet().size)
    }
}
