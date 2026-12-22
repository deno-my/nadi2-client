package com.nadi2.client.ui

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class ChatRowsTest {
    private fun mine(id: String, minute: Int, vararg during: String) =
        ChatMessage(id, minute.toLong(), MessageRole.USER, listOf(MessagePart.Text(id)), Instant.parse("2026-12-10T09:${minute.toString().padStart(2, '0')}:00Z"), sentDuring = during.toSet())

    private fun rows(messages: List<ChatMessage>, vararg runs: String): List<String> {
        val writing = runs.map { LiveRun(it) }
        val items = chatItems(underReplies(messages, runs.toList()), Instant.parse("2026-12-10T10:00:00Z"), TimeZone.UTC, group = false)
        return chatRows(items, emptyList(), writing).map { it.key.removePrefix("msg-") }.filterNot { it.startsWith("sep-") }
    }

    @Test
    fun aMessageSentDuringAReplyGoesUnderItUntilItEnds() {
        val messages = listOf(mine("m1", 1), mine("m2", 2, "r1"))
        assertEquals(listOf("m1", "run-r1", "m2"), rows(messages, "r1"))
        assertEquals(listOf("m1", "m2"), rows(messages))
    }

    @Test
    fun theReplyItStartedGoesUnderItInTurn() {
        val messages = listOf(mine("m1", 1), mine("m2", 2, "r1"), mine("m3", 3, "r1", "r2"))
        assertEquals(listOf("m1", "run-r1", "m2", "run-r2", "m3"), rows(messages, "r1", "r2"))
    }

    @Test
    fun onlyAClearlySidewaysDragIsASwipe() {
        fun intent(dx: Float, dy: Float, x: Float = 200f) = swipeIntent(dx, dy, x, slop = 10f, edge = 32f)
        assertEquals(SwipeIntent.UNDECIDED, intent(9f, 3f))
        assertEquals(SwipeIntent.REPLY, intent(12f, 3f))
        assertEquals(SwipeIntent.TIMES, intent(-12f, 3f))
        assertEquals(SwipeIntent.NONE, intent(12f, 14f))
        assertEquals(SwipeIntent.NONE, intent(-3f, -14f))
        // The left edge goes back.
        assertEquals(SwipeIntent.NONE, intent(12f, 0f, x = 30f))
    }
}
