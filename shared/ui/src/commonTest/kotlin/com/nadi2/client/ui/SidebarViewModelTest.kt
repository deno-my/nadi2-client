package com.nadi2.client.ui

import com.nadi2.client.data.chats.BotEntry
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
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

class SidebarIconsTest {
    private fun row(id: String, kind: ChatRow.Kind = ChatRow.Kind.BOT, pinned: Boolean = false) =
        ChatRow(id, kind, id, preview = "", updatedAt = null, color = null, memberColors = emptyList(), pinned = pinned, unread = false)

    @Test
    fun pinnedChatsComeFirstThenEveryOtherChatInListOrder() {
        val list = ChatList(
            sections = listOf(
                ChatSection("personal", "Personal", isCurrent = true, rows = listOf(row("travel", pinned = true), row("writer"), row("family", ChatRow.Kind.GROUP))),
                ChatSection("work", "Work", isCurrent = false, rows = listOf(row("nadi", pinned = true), row("launch", ChatRow.Kind.GROUP))),
            ),
            bots = listOf(BotEntry("writer", "Writer", null)),
        )
        val icons = sidebarIcons(list)
        assertEquals(listOf("travel", "nadi"), icons.pinned.map { it.id })
        assertEquals(listOf("writer", "family", "launch"), icons.others.map { it.id }, "groups stay where the list has them")
    }

    @Test
    fun anEmptyListHasNoIcons() {
        assertEquals(SidebarIcons(emptyList(), emptyList()), sidebarIcons(ChatList.EMPTY))
    }
}
