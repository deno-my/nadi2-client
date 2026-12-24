package com.nadi2.client.data.thread

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The web app's peer lines (packages/core peer-exchanges.test.ts), case for case: receipts in a row
 * with one bot are one line, and the line counts the replies that were not sent back word for word.
 */
class PeerExchangesTest {
    private fun message(id: String, runId: String?, blocks: String, role: String = "bot", replyTo: String? = null) =
        ChatMessage.from(
            id = id, seq = 1, role = role, blocks = Json.parseToJsonElement(blocks).jsonArray.toList(),
            createdAt = "2026-10-20T10:00:00.000Z", runId = runId, replyToMessageId = replyTo,
        )

    private fun received(id: String, intent: String? = null, peer: String = "peer", markUnread: Boolean = false) = message(
        id, "run-$id",
        """[{"kind":"bot_message_received","fromBotId":"$peer","fromBotName":"Peer","text":"Request"""" +
            (intent?.let { ""","intent":"$it"""" } ?: "") + (if (markUnread) ""","markUnread":true""" else "") + "}]",
    )

    private fun sent(id: String, runId: String?, text: String = "Answer", name: String = "Peer", peer: String = "peer") =
        message(id, runId, """[{"kind":"bot_message_sent","toBotId":"$peer","toBotName":"$name","text":${Json.encodeToString(String.serializer(), text)}}]""")

    private fun reply(id: String, runId: String, text: String = "Answer") =
        message(id, runId, """[{"kind":"text","text":${Json.encodeToString(String.serializer(), text)}}]""")

    private fun lines(messages: List<ChatMessage>) = peerExchangeLines(foldPeerReplies(messages, TranscriptOptions(includePeerReceipts = true)))

    @Test
    fun repliesToNewWorkFoldAndCountWhenNotSentBack() {
        for (intent in listOf(null, "request", "question")) {
            val wake = received("m1", intent)
            val transcript = foldPeerReplies(listOf(wake, reply("m2", "run-m1")), TranscriptOptions(includePeerReceipts = true))
            assertEquals(listOf("m1"), transcript.messages.map { it.id })
            assertEquals("m1", transcript.markerOf["m2"])
            assertEquals(2, peerExchangeLines(transcript).lines["m1"]?.count, "intent $intent")
        }
    }

    @Test
    fun richRepliesCountDespiteATextEcho() {
        for (block in listOf(
            """{"kind":"chart","name":"Summary","spec":{},"data":[]}""",
            """{"kind":"products","items":[{"title":"Kettle"}]}""",
            """{"kind":"page","pageId":"page","title":"Summary","version":1}""",
        )) {
            val messages = listOf(
                received("m1"),
                message("m2", "run-m1", "[$block]"),
                message("m3", "run-m1", """[{"kind":"text","text":"Answer"},$block]"""),
                sent("m4", "run-m1"),
            )
            assertEquals(4, lines(messages).lines["m1"]?.count, block)
        }
    }

    @Test
    fun anOversizedReplyAndItsCutEchoCountOnce() {
        val text = "x".repeat(BOT_MESSAGE_MAX_LENGTH + 500)
        val messages = listOf(received("m1"), reply("m2", "run-m1", text), sent("m3", "run-m1", clampBotMessage(text)))
        assertEquals(2, lines(messages).lines["m1"]?.count)
    }

    @Test
    fun aReplyAndItsTrimmedEchoCountOnce() {
        val messages = listOf(received("m1"), reply("m2", "run-m1", "Answer\n"), sent("m3", "run-m1"))
        assertEquals(2, lines(messages).lines["m1"]?.count)
    }

    @Test
    fun receiptsInARowWithOneBotAreOneLineWithItsLatestName() {
        val messages = listOf(received("m1"), reply("m2", "run-m1"), sent("m3", "run-m1", name = "Renamed"))
        val projection = lines(messages)
        assertEquals(listOf(PeerExchange("peer", "Renamed", 2, sent = false)), projection.lines.values.toList())
        assertEquals("m1", projection.lineOf["m3"])
    }

    @Test
    fun anotherMessageOrAnotherBotEndsALine() {
        val messages = listOf(
            received("m1"),
            message("m2", null, """[{"kind":"ask","text":"Choose"}]"""),
            received("m3"),
            received("m4", peer = "other"),
            received("m5"),
        )
        assertEquals(4, lines(messages).lines.size)
    }

    @Test
    fun aReceiptSavedUnreadStartsItsOwnLine() {
        val messages = listOf(received("m1"), received("m2", markUnread = true))
        assertEquals(listOf("m1", "m2"), lines(messages).lines.keys.toList())
    }

    @Test
    fun eachIdenticalEchoIsUsedOnce() {
        val messages = listOf(received("m1"), reply("m2", "run-m1"), reply("m3", "run-m1"), sent("m4", "run-m1"))
        assertEquals(3, lines(messages).lines["m1"]?.count)
    }

    @Test
    fun sentLinesInARowAreOneLine() {
        val messages = listOf(sent("m1", "run-a", "One"), sent("m2", "run-b", "Two"), sent("m3", "run-c", "Three"))
        val projection = lines(messages)
        assertEquals(listOf(PeerExchange("peer", "Peer", 3, sent = true)), projection.lines.values.toList())
    }

    @Test
    fun theChatShowsOneLineForAGroupAndOpensIt() {
        val messages = listOf(
            message("user", null, """[{"kind":"text","text":"Ask Peer."}]""", role = "user"),
            sent("m1", "run-a", "First"),
            sent("m2", "run-b", "Second"),
            message("after", null, """[{"kind":"text","text":"Done."}]"""),
        )
        val closed = transcriptView(messages)
        assertEquals(listOf("user", "m1", "after"), closed.messages.map { it.id })
        val line = closed.peerLines.getValue("m1")
        assertEquals(2, line.exchange.count)
        assertTrue(line.opens)
        assertFalse(line.open)

        val open = transcriptView(messages, openPeerLines = setOf("m1"))
        assertEquals(listOf("user", "m1", "m2", "after"), open.messages.map { it.id })
        assertEquals(listOf(1, 1), listOf("m1", "m2").map { open.peerLines.getValue(it).exchange.count })
        assertTrue(open.peerLines.values.all { it.open && it.lineId == "m1" })
    }

    @Test
    fun openingAReceivedLineShowsTheRepliesFoldedUnderIt() {
        val messages = listOf(received("m1"), reply("m2", "run-m1"))
        val closed = transcriptView(messages)
        assertEquals(listOf("m1"), closed.messages.map { it.id })
        assertEquals(2, closed.peerLines.getValue("m1").exchange.count)
        assertEquals(listOf("m1", "m2"), transcriptView(messages, openPeerLines = setOf("m1")).messages.map { it.id })
    }

    @Test
    fun aLoneLineWithNothingFoldedDoesNotOpen() {
        val line = transcriptView(listOf(sent("m1", "run-a"))).peerLines.getValue("m1")
        assertEquals(1, line.exchange.count)
        assertFalse(line.opens)
    }

    @Test
    fun whatOneBotSaidToAnotherIsNotABubble() {
        val receipt = sent("m1", "run-a", "## Otto report\n\n- item")
        assertTrue(receipt.isEmpty)
        assertEquals(PeerReceipt("peer", "Peer", sent = true, "## Otto report\n\n- item"), receipt.blocks.peerReceipt)
        assertNull(received("m2").parts.firstOrNull())
    }
}
