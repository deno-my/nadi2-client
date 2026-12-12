package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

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

    @Test
    fun snoozedChatsAreApartUntilTheyComeBack() {
        val nine = Instant.parse("2026-12-13T01:00:00Z")
        val snoozed = ChatList(
            listOf(
                ChatSection(
                    "s1", "Personal", isCurrent = true,
                    rows = listOf(
                        row("a", "Nadi", pinned = true).copy(snoozedUntil = nine + 1.hours),
                        row("b", "Writer").copy(snoozedUntil = nine),
                        row("c", "Coach"),
                    ),
                ),
            ),
            emptyList(),
        )
        val before = chatListLayout(snoozed, now = nine - 1.minutes)
        assertEquals(emptyList(), before.pinned)
        assertEquals(listOf("c"), before.groups.single().rows.map { it.id })
        assertEquals(listOf("b", "a"), before.snoozed.map { it.id })
        assertEquals(listOf("b"), chatListLayout(snoozed, "writ", nine - 1.minutes).snoozed.map { it.id })

        val after = chatListLayout(snoozed, now = nine)
        assertEquals(listOf("b", "c"), after.groups.single().rows.map { it.id })
        assertEquals(listOf("a"), after.snoozed.map { it.id })
    }
}
