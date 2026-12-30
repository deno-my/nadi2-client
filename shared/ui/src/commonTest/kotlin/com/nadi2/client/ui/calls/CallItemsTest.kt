package com.nadi2.client.ui.calls

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.ChatItem
import com.nadi2.client.ui.FindMatch
import com.nadi2.client.ui.chatItems
import com.nadi2.client.ui.findMatches
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray

/** A call among the rows of the chat. */
class CallItemsTest {
    private fun message(id: String, seq: Long, role: String, text: String, callId: String? = "c1", runId: String? = null, more: String = "", minute: Long = seq) = ChatMessage.from(
        id, seq, role, (Nadi2Json.parseToJsonElement("""[{"kind":"text","text":"$text"}$more]""") as JsonArray).toList(),
        (Instant.parse("2026-12-30T08:00:00Z") + minute.minutes).toString(), runId = runId, callId = callId,
    )

    private val page = """,{"kind":"page","pageId":"p","title":"Trip","version":1}"""

    private fun items(messages: List<ChatMessage>, unreadFrom: String? = null) =
        chatItems(messages, Instant.parse("2026-12-30T12:00:00Z"), TimeZone.UTC, group = false, unreadFrom = unreadFrom)

    @Test
    fun aCallIsOneRowAndWhatItMadeIsUnderIt() {
        val got = items(
            listOf(
                message("m1", 1, "user", "Typed", callId = null),
                message("m2", 2, "user", "Can we leave later?", runId = "r1"),
                message("m3", 3, "bot", "Yes.", callId = null, runId = "r1", more = page),
                message("m4", 4, "user", "Good."),
                message("m5", 5, "user", "Typed again", callId = null),
            ),
        )
        assertEquals(listOf("sep-m1", "msg-m1", "call:c1", "msg-m3", "msg-m5"), got.map { it.key })
        assertEquals(listOf("m2", "m3", "m4"), assertIs<ChatItem.Call>(got[2]).call.messages.map { it.id })
        assertEquals(listOf<MessagePart>(MessagePart.Page("p", "Trip", 1)), assertIs<ChatItem.Message>(got[3]).message.parts)
        // A jump to the page's message finds the page, and one to what was said finds the call.
        assertEquals("msg-m3", got.last { it.holds("m3") }.key)
        assertEquals("call:c1", got.last { it.holds("m4") }.key)
    }

    @Test
    fun aLongCallIsNotCutByTimesAndTheNextMessageHasItsOwn() =
        assertEquals(
            listOf("sep-m1", "call:c1", "sep-m3", "msg-m3"),
            items(listOf(message("m1", 1, "user", "Hi", minute = 0), message("m2", 2, "user", "Still here", minute = 70), message("m3", 3, "user", "Typed", callId = null, minute = 140))).map { it.key },
        )

    @Test
    fun theNewLineStandsOverTheCallThatHoldsIt() =
        assertEquals(listOf("sep-m1", "unread-m2", "call:c1"), items(listOf(message("m1", 1, "user", "Hi", runId = "r1"), message("m2", 2, "bot", "Hello", callId = null, runId = "r1")), unreadFrom = "m2").map { it.key })

    @Test
    fun wordsOfACallAreFoundAsTheCardShowsThem() {
        val rows = items(listOf(message("m1", 1, "user", "Is the ferry late?", runId = "r1"), message("m2", 2, "bot", "The **ferry** is on time. Another ferry at 7.", callId = null, runId = "r1")))
        assertEquals(listOf(FindMatch("call:c1", "m1", 0), FindMatch("call:c1", "m2", 1), FindMatch("call:c1", "m2", 2)), findMatches(rows, "ferry"))
        assertEquals(1, findMatches(rows, "the ferry is").size)
    }

    @Test
    fun aLengthReadsAsOnAPhone() = assertEquals(listOf("0:00", "0:42", "4:12", "1:02:04"), listOf(0, 42, 252, 3724).map(::callLength))
}
