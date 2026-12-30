package com.nadi2.client.data.calls

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonArray

/** The cases of the current app's own tests, and what this app keeps in sight beside a call. */
class PhoneCallTest {
    private var seq = 0L

    private fun message(role: String, callId: String? = null, runId: String? = null, blocks: String = """[{"kind":"text","text":"Hello"}]"""): ChatMessage {
        seq++
        return ChatMessage.from(
            "m$seq", seq, role, (Nadi2Json.parseToJsonElement(blocks) as JsonArray).toList(),
            "2026-12-30T08:00:${seq.toString().padStart(2, '0')}Z", runId = runId, callId = callId,
        )
    }

    private fun end(callId: String? = "c1", seconds: Int? = null, title: String = "", runId: String? = null) = message(
        "bot", callId, runId,
        """[{"kind":"voice_call","title":"$title","farewell":""${callId?.let { ""","callId":"$it"""" }.orEmpty()}${seconds?.let { ""","durationSeconds":$it""" }.orEmpty()}}]""",
    )

    /** The key of each message's card, and null for one in the chat itself. */
    private fun keys(messages: List<ChatMessage>) = phoneCalls(messages).let { calls -> messages.map { calls[it.id]?.key } }

    @Test
    fun aCallHasItsMessagesTheAnswersToThemAndItsEnd() {
        val said = listOf(message("user", "c1", "r1"), message("bot", runId = "r1"), end(seconds = 252), message("user"))
        assertEquals(listOf("call:c1", "call:c1", "call:c1", null), keys(said))
        val call = phoneCalls(said).getValue("m1")
        assertEquals(252, call.seconds)
        assertEquals(listOf(CallWords("m1", true, "Hello"), CallWords("m2", false, "Hello")), call.words)
    }

    @Test
    fun whatTheBotDoesAfterItsEndIsChat() =
        assertEquals(listOf("call:c1", "call:c1", null), keys(listOf(message("user", "c1", "r1"), end(title = "Made a list", runId = "r1"), message("bot", runId = "r1"))))

    @Test
    fun anEndAloneIsACallWithItsTitleAndLength() {
        for (seconds in listOf(0, 125)) {
            val call = phoneCalls(listOf(end(seconds = seconds, title = "Trip check"))).values.single()
            assertEquals(Triple("Trip check", seconds, emptyList()), Triple(call.title, call.seconds, call.words))
        }
        assertEquals(1, phoneCalls(listOf(end(callId = null, seconds = 5))).size, "an older one has no id")
    }

    @Test
    fun aCallWithoutALengthIsAsLongAsItsMessages() =
        assertEquals(2, phoneCalls(listOf(message("user", "c1", "r1"), message("bot", runId = "r1"), end())).getValue("m1").seconds)

    @Test
    fun aTypedMessageEndsTheCardAlsoInARunOfTheCall() {
        assertEquals(listOf("call:c1", null, "call:c1:2"), keys(listOf(message("user", "c1"), message("user"), message("user", "c1"))))
        assertEquals(listOf("call:c1", "call:c1", null, null), keys(listOf(message("user", "c1", "r1"), message("bot", runId = "r1"), message("user", runId = "r1"), message("bot", runId = "r1"))))
    }

    @Test
    fun olderMessagesKeepTheKeys() {
        val page = listOf(message("user", "c1"), message("user"), message("user", "c1"))
        assertEquals(listOf("call:c1", "call:c1", null, "call:c1:2"), keys(listOf(message("bot", "c1")) + page))
    }

    @Test
    fun twoCallsAreTwoCards() = assertEquals(listOf("call:c1", "call:c2"), keys(listOf(message("user", "c1"), message("user", "c2"))))

    @Test
    fun aCallThatABotMadeIsLeftAsItIs() {
        for (status in listOf("ringing", "missed", "declined", "answered")) {
            val request = message("bot", "c1", "r0", """[{"kind":"call_request","callId":"c1","reason":"Review","opening":"Ready?","status":"$status","expiresAt":"2026-12-30T08:01:00Z"}]""")
            assertEquals(listOf(MessagePart.WebOnly("call_request")), request.parts)
            assertEquals(List(5) { null }, keys(listOf(request, message("bot", runId = "r0"), message("user", "c1", "r1"), message("bot", runId = "r1"), end())))
        }
    }

    @Test
    fun onlyWhatIsNotWordsShowsBesideTheCall() {
        assertNull(message("bot", "c1", blocks = """[{"kind":"steps","steps":[{"label":"Web search","count":1}]},{"kind":"text","text":"Done"}]""").besideCall)
        assertNull(end().besideCall)
        val made = message("bot", "c1", blocks = """[{"kind":"text","text":"Here"},{"kind":"page","pageId":"p","title":"Trip","version":1}]""")
        assertEquals(listOf<MessagePart>(MessagePart.Page("p", "Trip", 1)), made.besideCall?.parts)
        val asks = message("bot", "c1", blocks = """[{"kind":"ask","approvalEffectId":"e","text":"Allow Send email?","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}]""")
        assertEquals(asks.parts, asks.besideCall?.parts, "a permission stays in sight")
        val line = message("bot", "c1", blocks = """[{"kind":"bot_message_sent","toBotId":"b2","toBotName":"Writer","text":"Hi"}]""")
        assertEquals(line, line.besideCall)
    }
}
