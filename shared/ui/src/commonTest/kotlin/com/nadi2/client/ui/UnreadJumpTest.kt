package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatRow
import kotlin.test.Test
import kotlin.test.assertEquals

class UnreadJumpTest {
    private fun row(id: String, unread: Boolean) = ChatRow(id, ChatRow.Kind.BOT, id, "", null, "#2A92FE", emptyList(), pinned = false, unread = unread)

    @Test
    fun unreadRowsAreFoundByTheirPlaceInTheList() {
        val pinned = listOf(row("p1", true), row("p2", true), row("p3", false))
        val groups = listOf(
            ListGroupSpan(listOf(row("a", false), row("b", true)), folded = false),
            ListGroupSpan(listOf(row("c", true)), folded = true),
            ListGroupSpan(listOf(row("d", true)), folded = false),
        )
        // 1 line before; pinned at 1; heading 2, a 3, b 4; folded heading 5; heading 6, d 7.
        assertEquals(mapOf(1 to 2, 4 to 1, 7 to 1), unreadListItems(1, pinned, groups))
        assertEquals(mapOf(1 to 2, 6 to 1, 9 to 1), unreadListItems(1, pinned, groups, features = 2))
        assertEquals(emptyMap(), unreadListItems(0, emptyList(), listOf(ListGroupSpan(listOf(row("a", false)), false))))
    }

    @Test
    fun halfHiddenRowsCountAsOutOfView() {
        val unread = mapOf(1 to 2, 4 to 1, 7 to 1, 9 to 1)
        // Items 3 to 7 are on screen, 100 pixels each, in a window from 0 to 400.
        val shown = (3..7).map { ShownItem(it, (it - 3) * 100 - 30, 100) }
        val out = offscreenUnreads(unread, shown, top = 0, bottom = 400)
        // 4 is whole, 7 is under the bottom edge by more than half (370 to 470: 30 seen), 9 is below, 1 above.
        assertEquals(OffscreenUnreads(above = listOf(1), aboveCount = 2, below = listOf(7, 9), belowCount = 2), out)
    }

    @Test
    fun nearestComesFirst() {
        val shown = listOf(ShownItem(5, 0, 100))
        val out = offscreenUnreads(mapOf(1 to 1, 3 to 1, 8 to 1, 12 to 1), shown, 0, 100)
        assertEquals(listOf(3, 1), out.above)
        assertEquals(listOf(8, 12), out.below)
    }

    @Test
    fun nothingShownSaysNothing() {
        assertEquals(OffscreenUnreads(), offscreenUnreads(mapOf(1 to 1), emptyList(), 0, 100))
    }
}
