package com.nadi2.client.ui

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.RunFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class ChatRowsTest {
    private fun mine(id: String, minute: Int, vararg during: String) =
        ChatMessage(id, minute.toLong(), MessageRole.USER, listOf(MessagePart.Text(id)), Instant.parse("2026-12-10T09:${minute.toString().padStart(2, '0')}:00Z"), sentDuring = during.toSet())

    private fun rows(messages: List<ChatMessage>, vararg runs: String, failures: List<RunFailure> = emptyList()): List<String> {
        val items = chatItems(messages, Instant.parse("2026-12-10T10:00:00Z"), TimeZone.UTC, group = false)
        return chatRows(items, failures, runs.map { LiveRun(it, text = "so far") }).map { it.key.removePrefix("msg-") }.filterNot { it.startsWith("sep-") }
    }

    @Test
    fun repliesBeingWrittenStayLastWhateverIsSentMeanwhile() {
        val messages = listOf(mine("m1", 1), mine("m2", 2, "r1"))
        assertEquals(listOf("m1", "m2", "run-r1", "working"), rows(messages, "r1"))
        assertEquals(listOf("m1", "m2", "m3", "run-r1", "run-r2", "working"), rows(messages + mine("m3", 3, "r1", "r2"), "r1", "r2"))
    }

    /** Bots at work together share the last row, and one with nothing written yet has no other. */
    @Test
    fun botsAtWorkShareOneRowAtTheEnd() {
        val rows = chatRows(emptyList(), emptyList(), listOf(LiveRun("r1"), LiveRun("r2", text = "so far")))
        assertEquals(listOf("run-r2", "working"), rows.map { it.key })
        assertEquals(listOf("r1", "r2"), (rows.last() as ChatRowItem.Working).runs.map { it.runId })
    }

    @Test
    fun theirRowSaysNothingWhileOneWritesAndKeepsItsRoom() {
        val rows = chatRows(emptyList(), emptyList(), listOf(LiveRun("r1"), LiveRun("r2", text = "so far")), atWork = false)
        assertEquals(listOf("run-r2", "working"), rows.map { it.key })
        assertEquals(emptyList(), (rows.last() as ChatRowItem.Working).runs)
        assertEquals(listOf("m1", "working"), rows(listOf(mine("m1", 1))))
    }

    @Test
    fun anEmptyChatHasNoRoomForIt() = assertEquals(emptyList(), rows(emptyList()))

    @Test
    fun aFailedReplyGoesAboveTheMessagesThatWaitedForIt() {
        val failed = listOf(RunFailure("r1", null, "x"))
        assertEquals(listOf("m1", "fail-r1", "m2", "run-r2", "working"), rows(listOf(mine("m1", 1), mine("m2", 2, "r1")), "r2", failures = failed))
        assertEquals(listOf("m1", "fail-r1", "working"), rows(listOf(mine("m1", 1)), failures = failed))
    }

    /** It is older than the reply above it, which must not look like the day going back. */
    @Test
    fun aMessageUnderALaterReplyStartsNoNewDay() {
        val reply = ChatMessage("b1", 3, MessageRole.BOT, listOf(MessagePart.Text("b1")), Instant.parse("2026-12-11T00:10:00Z"))
        val asked = mine("m1", 1).copy(createdAt = Instant.parse("2026-12-10T23:58:00Z"))
        val waited = mine("m2", 2).copy(createdAt = Instant.parse("2026-12-10T23:59:00Z"), belowId = "b1")
        val items = chatItems(listOf(asked, reply, waited), Instant.parse("2026-12-11T10:00:00Z"), TimeZone.UTC, group = false)
        assertEquals(listOf("sep-m1", "msg-m1", "sep-b1", "msg-b1", "msg-m2"), items.map { it.key })
    }

    @Test
    fun theNewLineGoesUnderTheDayAndAFailedReplyOverBoth() {
        val reply = ChatMessage("b1", 3, MessageRole.BOT, listOf(MessagePart.Text("b1")), Instant.parse("2026-12-11T00:10:00Z"), sentDuring = setOf("r1"))
        val items = chatItems(listOf(mine("m1", 1), reply), Instant.parse("2026-12-11T10:00:00Z"), TimeZone.UTC, group = true, unreadFrom = "b1")
        assertEquals(listOf("sep-m1", "msg-m1", "sep-b1", "unread-b1", "msg-b1"), items.map { it.key })
        assertEquals(listOf("sep-m1", "msg-m1", "fail-r1", "sep-b1", "unread-b1", "msg-b1", "working"), chatRows(items, listOf(RunFailure("r1", null, "x")), emptyList()).map { it.key })
    }
}
