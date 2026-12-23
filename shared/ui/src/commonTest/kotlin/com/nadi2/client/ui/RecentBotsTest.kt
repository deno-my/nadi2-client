package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class RecentBotsTest {
    private val now = Instant.parse("2026-12-24T08:00:00Z")

    private fun row(id: String, hoursAgo: Int?, kind: ChatRow.Kind = ChatRow.Kind.BOT, snoozedUntil: Instant? = null) =
        ChatRow(id, kind, id, "", hoursAgo?.let { now - it.hours }, null, emptyList(), pinned = false, unread = id == "a", spaceId = "s", snoozedUntil = snoozedUntil)

    @Test
    fun theFiveWithTheNewestNewsNewestFirst() {
        val rows = listOf(row("old", 90), row("never", null), row("c", 3), row("a", 1), row("group", 0, ChatRow.Kind.GROUP), row("away", 0, snoozedUntil = now + 1.hours), row("back", 2, snoozedUntil = now - 1.hours), row("d", 4), row("e", 5))
        assertEquals(listOf("a", "back", "c", "d", "e"), recentBots(rows, now).map { it.id })
        assertEquals(RecentBot("a", "a", "s", unread = true), recentBots(rows, now).first())
    }
}
