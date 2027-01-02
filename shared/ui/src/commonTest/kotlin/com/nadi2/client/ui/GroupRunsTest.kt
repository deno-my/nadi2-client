package com.nadi2.client.ui

import com.nadi2.client.data.thread.BlockFacts
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ReactionCount
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.ToolStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** Who is named, and which message has the photo, in a group of people and bots. */
class GroupRunsTest {
    private var minute = 0

    private fun said(id: String, role: MessageRole, at: String? = null, parts: List<MessagePart> = listOf(MessagePart.Text(id)), person: String? = null, bot: String? = null, delivery: Delivery = Delivery.SENT, facts: BlockFacts = BlockFacts()) =
        ChatMessage(id, (++minute).toLong(), role, parts, Instant.parse(at ?: "2026-12-10T09:${minute.toString().padStart(2, '0')}:00Z"), botId = bot, authorId = person, delivery = delivery, blocks = facts)

    private fun person(id: String, who: String?, at: String? = null, delivery: Delivery = Delivery.SENT) = said(id, MessageRole.USER, at, person = who, delivery = delivery)
    private fun bot(id: String, which: String, vararg parts: MessagePart = arrayOf(MessagePart.Text(id)), facts: BlockFacts = BlockFacts()) = said(id, MessageRole.BOT, parts = parts.toList(), bot = which, facts = facts)

    private fun rows(messages: List<ChatMessage>, me: String? = "me", group: Boolean = true, unreadFrom: String? = null, writing: List<LiveRun> = emptyList(), failures: List<RunFailure> = emptyList(), reactions: Map<String, List<ReactionCount>> = emptyMap()) =
        chatRows(chatItems(messages, Instant.parse("2026-12-11T10:00:00Z"), TimeZone.UTC, group, reactions = reactions, unreadFrom = unreadFrom, me = me), failures, writing, group = group)

    /** Each message's id, with "name" before it where its sender is named, "photo" after it, and "right" for the reader's side. */
    private fun List<ChatRowItem>.seen() = mapNotNull { row ->
        when (row) {
            is ChatRowItem.Live -> listOfNotNull("name".takeIf { row.showAuthor }, row.run.runId, "photo".takeIf { row.photo })
            is ChatRowItem.Item -> (row.item as? ChatItem.Message)?.let { item ->
                listOfNotNull("name".takeIf { item.showAuthor }, item.message.id, "photo".takeIf { row.photo }, "right".takeIf { item.message.role == MessageRole.USER && !item.ofAnother })
            }
            else -> null
        }?.joinToString(" ")
    }

    @Test
    fun twoPeopleAndTwoBotsInRunsOfOneTwoAndThree() {
        val chat = listOf(
            person("a1", "aina"), person("a2", "aina"), person("d1", "daniel"),
            bot("f1", "finance"), bot("f2", "finance"), bot("f3", "finance"), bot("r1", "research"),
            person("a3", "aina"), person("m1", "me"), person("a4", "aina"),
        )
        assertEquals(
            listOf("name a1", "a2 photo", "name d1 photo", "name f1", "f2", "f3 photo", "name r1 photo", "name a3 photo", "m1 right", "name a4 photo"),
            rows(chat).seen(),
        )
    }

    @Test
    fun aDayLineAndTheNewLineStartARun() {
        val days = listOf(person("a1", "aina", "2026-12-09T10:00:00Z"), person("a2", "aina", "2026-12-10T10:00:00Z"), person("a3", "aina", "2026-12-10T10:01:00Z"), person("a4", "aina", "2026-12-10T10:02:00Z"))
        assertEquals(listOf("name a1 photo", "name a2", "a3", "a4 photo"), rows(days).seen())
        assertEquals(listOf("name a1 photo", "name a2", "a3 photo", "name a4 photo"), rows(days, unreadFrom = "a4").seen())
    }

    @Test
    fun whoeverCannotBeToldApartStaysWhereTheyWere() {
        val chat = listOf(person("a1", "aina"), person("x1", null), person("m1", "me"), person("m2", null, delivery = Delivery.SENDING))
        assertEquals(listOf("name a1 photo", "x1 right", "m1 right", "m2 right"), rows(chat).seen())
        // The reader is not known yet.
        assertEquals(listOf("a1 right", "x1 right", "m1 right", "m2 right"), rows(chat, me = null).seen())
    }

    @Test
    fun rowsThatAreNoMessagesOfTheSender() {
        val step = MessagePart.Steps(listOf(ToolStep("Web search", 1)))
        val receipt = BlockFacts(kinds = listOf("bot_message_sent"))
        // A line of the app ends a run.
        assertEquals(listOf("name f1 photo", "s1", "name f2 photo"), rows(listOf(bot("f1", "finance"), said("s1", MessageRole.SYSTEM), bot("f2", "finance"))).seen())
        // What draws nothing, or only a receipt's line, is passed over, wherever it is in the run and whoever's it is.
        val around = listOf(bot("e0", "finance", *emptyArray()), bot("f1", "finance"), bot("e1", "finance", *emptyArray(), facts = receipt), bot("f2", "finance"), bot("e2", "research", *emptyArray(), facts = receipt))
        assertEquals(listOf("e0", "name f1", "e1", "f2 photo", "e2"), rows(around).seen())
        // Steps alone are a line of the bot, and have the photo when they are the last.
        assertEquals(listOf("name f1", "f2 photo"), rows(listOf(bot("f1", "finance"), bot("f2", "finance", step))).seen())
        // An emptied message of a new day leaves the name to the one after it.
        val newDay = listOf(person("a1", "aina", "2026-12-09T10:00:00Z"), person("e3", "aina", "2026-12-10T10:00:00Z").copy(parts = emptyList()), person("a2", "aina", "2026-12-10T10:01:00Z"))
        assertEquals(listOf("name a1 photo", "e3", "name a2 photo"), rows(newDay).seen())
    }

    @Test
    fun aReplyBeingWrittenIsInTheRunAsItIsOnceSaved() {
        val chat = listOf(bot("f1", "finance"))
        assertEquals(listOf("name f1", "r photo"), rows(chat, writing = listOf(LiveRun("r", "finance", "so far"))).seen())
        assertEquals(listOf("name f1", "r photo"), rows(chat + bot("r", "finance")).seen())
        assertEquals(listOf("name f1 photo", "name r photo"), rows(chat, writing = listOf(LiveRun("r", "research", "so far"))).seen())
        assertEquals(listOf("name f1 photo", "name r photo"), rows(chat + bot("r", "research")).seen())
        // A reply that failed stands between the two.
        assertEquals(listOf("name f1 photo", "name r photo"), rows(chat, writing = listOf(LiveRun("r", "finance", "so far")), failures = listOf(RunFailure("x", "finance", "no"))).seen())
    }

    @Test
    fun messagesOfARunSitCloseButNotUnderReactions() {
        val chat = listOf(person("a1", "aina"), person("a2", "aina"), person("a3", "aina"), person("d1", "daniel"))
        fun close(rows: List<ChatRowItem>) = rows.filter { it.joined }.map { it.key }
        assertEquals(listOf("msg-a2", "msg-a3"), close(rows(chat)))
        assertEquals(listOf("msg-a2"), close(rows(chat, reactions = mapOf("a2" to listOf(ReactionCount("👍", 1))))))
    }

    @Test
    fun aBotsOwnChatHasNoneOfIt() {
        val rows = rows(listOf(person("a1", "aina"), person("m1", "me"), bot("f1", "finance"), bot("f2", "finance")), group = false, writing = listOf(LiveRun("r", "finance", "so far")))
        assertEquals(listOf("a1 right", "m1 right", "f1", "f2", "r"), rows.seen())
        assertEquals(false, rows.any { it.joined })
    }
}
