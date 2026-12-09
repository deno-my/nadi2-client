package com.nadi2.client.ui

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SidebarViewModelTest {
    @Test
    fun listStartsOpenWhenNothingWasSaved() {
        val prefs = InMemoryLocalPreferences()
        val state = SidebarViewModel(prefs).state.value
        assertTrue(state.listOpen)
        assertFalse(state.railShowsBots)
        // Opening with the default writes nothing.
        assertNull(prefs.boolean(SidebarViewModel.KEY_LIST_OPEN))
    }

    @Test
    fun toggleCollapsesAndShowsBotsInTheRail() {
        val vm = SidebarViewModel(InMemoryLocalPreferences())
        vm.toggleList()
        assertFalse(vm.state.value.listOpen)
        assertTrue(vm.state.value.railShowsBots)
        vm.toggleList()
        assertTrue(vm.state.value.listOpen)
        assertFalse(vm.state.value.railShowsBots)
    }

    @Test
    fun choiceIsSavedAndRestoredOnTheNextLaunch() {
        val prefs = InMemoryLocalPreferences()
        SidebarViewModel(prefs).toggleList()
        assertEquals(false, prefs.boolean(SidebarViewModel.KEY_LIST_OPEN))
        assertFalse(SidebarViewModel(prefs).state.value.listOpen, "a new launch reopens collapsed")
        SidebarViewModel(prefs).setListOpen(true)
        assertTrue(SidebarViewModel(prefs).state.value.listOpen)
    }

    @Test
    fun settingTheSameValueWritesNothing() {
        val writes = mutableListOf<Boolean>()
        val prefs = object : com.nadi2.client.data.prefs.LocalPreferences {
            override fun boolean(key: String): Boolean? = null
            override fun setBoolean(key: String, value: Boolean) {
                writes += value
            }
        }
        val vm = SidebarViewModel(prefs)
        vm.setListOpen(true)
        assertEquals(emptyList(), writes)
        vm.setListOpen(false)
        vm.setListOpen(false)
        assertEquals(listOf(false), writes)
    }
}
