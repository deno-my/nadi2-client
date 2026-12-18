package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import kotlinx.serialization.json.JsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatMessageTest {
    private fun blocks(json: String) = (Nadi2Json.parseToJsonElement(json) as JsonArray).toList()

    @Test
    fun mapsTheBlocksTheChatShows() {
        val message = ChatMessage.from(
            id = "m1", seq = 4, role = "bot", createdAt = "2026-12-09T21:43:37.271Z", botId = "b1",
            blocks = blocks(
                """[
                  {"kind":"text","text":"Here is **a plan**"},
                  {"kind":"text","text":"   "},
                  {"kind":"image","artifactId":"a1","mimeType":"image/png","name":"beach.png"},
                  {"kind":"file","artifactId":"a2","mimeType":"application/pdf","name":"plan.pdf","size":20480},
                  {"kind":"page","pageId":"p1","version":2,"title":"Weekly plan"},
                  {"kind":"card","lines":[{"k":"Total","v":"RM 12"}]},
                  {"kind":"progress","text":"working…"},
                  {"kind":"steps","steps":[]},
                  {"kind":"choice","question":"Which day?","options":[{"id":"1","letter":"A","label":"Monday"}]},
                  {"kind":"something_new","text":"ignored"}
                ]""",
            ),
        )
        assertEquals(MessageRole.BOT, message.role)
        assertEquals(
            listOf(
                MessagePart.Text("Here is **a plan**"),
                MessagePart.Image("a1", "beach.png", "image/png"),
                MessagePart.File("a2", "plan.pdf", "application/pdf", 20480),
                MessagePart.Page("p1", "Weekly plan", version = 2),
                MessagePart.Card(listOf("Total" to "RM 12")),
                MessagePart.Choice("Which day?", listOf(ChoiceOption("1", "A", "Monday"))),
            ),
            message.parts,
        )
        assertEquals("Here is **a plan**", message.plainText)
        assertEquals(kotlin.time.Instant.parse("2026-12-09T21:43:37.271Z"), message.createdAt)
    }

    @Test
    fun unknownRolesAndBadTimesAreKeptSafe() {
        val message = ChatMessage.from("m", 0, "robot", emptyList(), "not a time")
        assertEquals(MessageRole.SYSTEM, message.role)
        assertNull(message.createdAt)
        assertEquals(true, message.isEmpty)
    }

    @Test
    fun copyingAReplyTakesAllItsBubbleSaysWithTheMarkdown() {
        val parts = listOf(
            MessagePart.Text("**Here** you go"),
            MessagePart.Page("p1", "Trip plan"),
            MessagePart.Card(listOf("Hotel" to "Areca", "Price" to "RM 320")),
            MessagePart.Text("| a |\n|---|\n| 1 |"),
        )
        assertEquals("**Here** you go\n\nHotel: Areca\nPrice: RM 320\n\n| a |\n|---|\n| 1 |", parts.copyText())
        assertEquals("", listOf<MessagePart>(MessagePart.Page("p1", "Trip plan")).copyText())
    }
}
