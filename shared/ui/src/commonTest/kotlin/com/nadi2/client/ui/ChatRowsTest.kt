package com.nadi2.client.ui

import com.nadi2.client.data.thread.BotAtWork
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.WorkingLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class ChatRowsTest {
    private fun mine(id: String, minute: Int) =
        ChatMessage(id, minute.toLong(), MessageRole.USER, listOf(MessagePart.Text(id)), Instant.parse("2026-12-10T09:${minute.toString().padStart(2, '0')}:00Z"))

    private fun rows(messages: List<ChatMessage>, vararg runs: String, failures: List<RunFailure> = emptyList()): List<String> {
        val items = chatItems(messages, Instant.parse("2026-12-10T10:00:00Z"), TimeZone.UTC, group = false)
        return chatRows(items, failures, runs.map { LiveRun(it, text = "so far") }).map { it.key.removePrefix("msg-") }.filterNot { it.startsWith("sep-") }
    }

    @Test
    fun repliesBeingWrittenStayLastWhateverIsSentMeanwhile() {
        val messages = listOf(mine("m1", 1), mine("m2", 2))
        assertEquals(listOf("m1", "m2", "run-r1", "working"), rows(messages, "r1"))
        assertEquals(listOf("m1", "m2", "m3", "run-r1", "run-r2", "working"), rows(messages + mine("m3", 3), "r1", "r2"))
    }

    private fun atWork(vararg runs: String) = runs.map { BotAtWork(listOf(LiveRun(it)), WorkingLine.Thinking) }

    /** Bots at work together share the last row, and one with nothing written yet has no other. */
    @Test
    fun botsAtWorkShareOneRowAtTheEnd() {
        val rows = chatRows(emptyList(), emptyList(), listOf(LiveRun("r1"), LiveRun("r2", text = "so far")), atWork("r1", "r2"))
        assertEquals(listOf("run-r2", "working"), rows.map { it.key })
        assertEquals(atWork("r1", "r2"), (rows.last() as ChatRowItem.Working).bots)
    }

    @Test
    fun theirRowSaysNothingWhileOneWritesAndKeepsItsRoom() {
        val rows = chatRows(emptyList(), emptyList(), listOf(LiveRun("r1"), LiveRun("r2", text = "so far")), atWork = emptyList())
        assertEquals(listOf("run-r2", "working"), rows.map { it.key })
        assertEquals(emptyList(), (rows.last() as ChatRowItem.Working).bots)
        assertEquals(listOf("m1", "working"), rows(listOf(mine("m1", 1))))
    }

    @Test
    fun anEmptyChatHasNoRoomForIt() = assertEquals(emptyList(), rows(emptyList()))

    @Test
    fun aFailedReplyGoesUnderTheMessages() {
        val failed = listOf(RunFailure("r1", null, "x"))
        assertEquals(listOf("m1", "m2", "fail-r1", "run-r2", "working"), rows(listOf(mine("m1", 1), mine("m2", 2)), "r2", failures = failed))
        assertEquals(listOf("m1", "fail-r1", "working"), rows(listOf(mine("m1", 1)), failures = failed))
    }

    /** What a bot changed on a board stands under what its run said, and over the bots at work while it said nothing. */
    @Test
    fun aChangedBoardStandsUnderItsRun() {
        fun reply(id: String, run: String, minute: Int) = ChatMessage(id, minute.toLong(), MessageRole.BOT, listOf(MessagePart.Text(id)), Instant.parse("2026-12-10T09:0$minute:00Z"), runId = run)
        fun boards(vararg runs: String) = runs.map { ChatRowItem.Changed(it, "posts", 1) }
        val items = chatItems(listOf(mine("m1", 1), reply("b1", "r1", 2), mine("m2", 3)), Instant.parse("2026-12-10T10:00:00Z"), TimeZone.UTC, group = false)
        fun keys(live: List<LiveRun>, atWork: Set<String>, vararg changed: String) =
            chatRows(items, emptyList(), live).withBoards(boards(*changed), atWork).map { it.key }.filterNot { it.startsWith("sep-") }
        assertEquals(listOf("msg-m1", "msg-b1", "board-r1-posts", "msg-m2", "working"), keys(emptyList(), emptySet(), "r1"))
        assertEquals(listOf("msg-m1", "msg-b1", "msg-m2", "run-r2", "board-r2-posts", "working"), keys(listOf(LiveRun("r2", text = "so far")), setOf("r2"), "r2"))
        assertEquals(listOf("msg-m1", "msg-b1", "msg-m2", "board-r2-posts", "working"), keys(listOf(LiveRun("r2")), setOf("r2"), "r2"))
        assertEquals(listOf("msg-m1", "msg-b1", "msg-m2", "working"), keys(emptyList(), emptySet(), "older"), "its messages are not loaded")
    }

    @Test
    fun theNewLineGoesUnderTheDay() {
        val reply = ChatMessage("b1", 3, MessageRole.BOT, listOf(MessagePart.Text("b1")), Instant.parse("2026-12-11T00:10:00Z"))
        val items = chatItems(listOf(mine("m1", 1), reply), Instant.parse("2026-12-11T10:00:00Z"), TimeZone.UTC, group = true, unreadFrom = "b1")
        assertEquals(listOf("sep-m1", "msg-m1", "sep-b1", "unread-b1", "msg-b1"), items.map { it.key })
        assertEquals(listOf("sep-m1", "msg-m1", "sep-b1", "unread-b1", "msg-b1", "fail-r1", "working"), chatRows(items, listOf(RunFailure("r1", null, "x")), emptyList()).map { it.key })
    }
}
