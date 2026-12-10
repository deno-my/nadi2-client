package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatGroupsTest {
    private fun row(id: String, name: String, pinned: Boolean = false, preview: String = "") =
        ChatRow(id, ChatRow.Kind.BOT, name, preview, null, "#2A92FE", emptyList(), pinned = pinned, unread = false)

    private val list = ChatList(
        sections = listOf(
            ChatSection("s1", "Personal", isCurrent = true, rows = listOf(row("a", "Nadi", pinned = true), row("b", "Writer", preview = "thank you note"))),
            ChatSection("s2", "Work", isCurrent = false, rows = listOf(row("c", "Launch", pinned = true), row("d", "Research"))),
            ChatSection("s3", "Empty", isCurrent = false, rows = emptyList()),
        ),
        bots = emptyList(),
    )

    @Test
    fun pinnedChatsOfEverySpaceComeFirstInOneRow() {
        val layout = chatListLayout(list)
        assertEquals(listOf("a", "c"), layout.pinned.map { it.id })
        assertEquals(listOf("Personal", "Work"), layout.groups.map { it.title })
        assertEquals(listOf("b"), layout.groups[0].rows.map { it.id })
        assertEquals(listOf("d"), layout.groups[1].rows.map { it.id })
    }

    @Test
    fun aSpaceWithOnlyPinnedChatsHasNoHeading() {
        val onlyPinned = ChatList(listOf(ChatSection("s1", "Personal", isCurrent = true, rows = listOf(row("a", "Nadi", pinned = true)))), emptyList())
        val layout = chatListLayout(onlyPinned)
        assertEquals(listOf("a"), layout.pinned.map { it.id })
        assertEquals(emptyList(), layout.groups)
    }

    @Test
    fun searchFiltersPinnedAndSpacesAndDropsEmptyGroups() {
        val thank = chatListLayout(list, "THANK")
        assertEquals(emptyList(), thank.pinned)
        assertEquals(listOf("b"), thank.groups.flatMap { g -> g.rows.map { it.id } })
        val launch = chatListLayout(list, " laun ")
        assertEquals(listOf("c"), launch.pinned.map { it.id })
        assertEquals(emptyList(), launch.groups)
        assertTrue(chatListLayout(list, "nothing like this").isEmpty)
    }
}
