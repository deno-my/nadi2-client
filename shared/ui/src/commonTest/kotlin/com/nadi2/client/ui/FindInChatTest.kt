package com.nadi2.client.ui

import com.nadi2.client.data.thread.ChatMessage
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals

class FindInChatTest {
    private fun text(t: String) = buildJsonObject { put("kind", "text"); put("text", t) }
    private fun notice(t: String) = buildJsonObject { put("kind", "handoff"); put("text", JsonPrimitive(t)) }
    private fun message(id: String, role: String, vararg blocks: kotlinx.serialization.json.JsonObject) =
        ChatMessage.from(id, id.drop(1).toLong(), role, blocks.toList(), "2026-12-09T10:00:00.000Z")

    @Test
    fun casesAndRunsOfSpacesDoNotCount() {
        assertEquals("the ferry", normalizeFindQuery("  The   FERRY "))
        assertEquals(listOf(5..14), findRanges("Take the  early ferry", "THE early"))
        assertEquals(listOf(0..4, 6..10), findRanges("Ferry ferry", "ferry"))
        assertEquals(emptyList(), findRanges("anything", "   "))
    }

    @Test
    fun matchesDoNotOverlap() {
        assertEquals(listOf(0..1, 2..3), findRanges("aaaaa", "aa"))
    }

    @Test
    fun greekSigmasMatchEitherForm() {
        assertEquals(1, findRanges("λόγος", "λόγοσ").size)
    }

    @Test
    fun markdownIsSearchedAsItIsShown() {
        val segments = markdownFindSegments("Take the **early** ferry\n\n- [Esplanade](https://x.test) first\n\n```\nferry code\n```")
        assertEquals(listOf("Take the early ferry", "Esplanade first"), segments)
        assertEquals(1, findCount(segments, "the early"))
        // Code blocks are left out, as their text is not marked.
        assertEquals(1, findCount(segments, "ferry"))
    }

    @Test
    fun matchesAreCountedOldestFirstAcrossMessages() {
        val items = listOf(
            ChatItem.Message("msg-m1", message("m1", "user", text("Is the ferry  running?")), showAuthor = false),
            ChatItem.Separator("sep", "Today"),
            ChatItem.Message("msg-m2", message("m2", "bot", text("The **ferry** leaves at 6:30. Another ferry at 7."), notice("Ferry booked")), showAuthor = false),
        )
        assertEquals(
            listOf(FindMatch("msg-m1", "m1", 0), FindMatch("msg-m2", "m2", 0), FindMatch("msg-m2", "m2", 1), FindMatch("msg-m2", "m2", 2)),
            findMatches(items, "FERRY"),
        )
        assertEquals(1, findMatches(items, "ferry running").size)
        assertEquals(emptyList(), findMatches(items, "bus"))
    }

    @Test
    fun nextAndPreviousWrapRound() {
        val state = FindInChatState()
        state.step(-1, 4)
        assertEquals(3, state.index)
        state.step(1, 4)
        assertEquals(0, state.index)
        state.step(1, 0)
        assertEquals(0, state.index)
    }
}
