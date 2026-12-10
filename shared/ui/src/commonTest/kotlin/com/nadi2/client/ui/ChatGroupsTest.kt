package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun pinnedChatsOfEverySpaceComeFirst() {
        val groups = chatGroups(list)
        assertEquals(listOf("Pinned", "Personal", "Work"), groups.map { it.title })
        assertEquals(listOf("a", "c"), groups[0].rows.map { it.id })
        assertEquals(listOf("b"), groups[1].rows.map { it.id })
        assertEquals(listOf("d"), groups[2].rows.map { it.id })
    }

    @Test
    fun pinnedHeadingTakesTheGivenTitle() {
        assertEquals(listOf("Disemat", "Personal", "Work"), chatGroups(list, pinnedTitle = "Disemat").map { it.title })
    }

    @Test
    fun searchMatchesNameOrPreviewAndDropsEmptyGroups() {
        assertEquals(listOf("b"), chatGroups(list, "THANK").flatMap { g -> g.rows.map { it.id } })
        assertEquals(listOf("Work"), chatGroups(list, " res ").map { it.title })
        assertEquals(emptyList(), chatGroups(list, "nothing like this"))
    }
}
