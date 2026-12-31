package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The block of a connected app's own card, whole and with parts missing or wrong. */
class AppCardPartTest {
    private fun part(block: String) = ChatMessage.partOf(Json.parseToJsonElement(block))

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun aWholeCardKeepsWhatItsDocumentNeeds() {
        val got = part(
            """{"kind":"app","artifactId":"f1","server":"ElevenLabs (Work)","serverId":"s1","tool":"text_to_speech","toolArguments":{"text":"Hello"},
               "toolResult":{"content":[]},"csp":{"connectDomains":["https://api.example.com"]},"toolInfo":{"tool":{"name":"text_to_speech","title":"Generate speech"}}}""",
        )
        assertEquals(
            MessagePart.AppCard(
                "f1", "ElevenLabs (Work)", "Generate speech", "s1", json("""{"text":"Hello"}"""), json("""{"content":[]}"""),
                json("""{"connectDomains":["https://api.example.com"]}"""), json("""{"tool":{"name":"text_to_speech","title":"Generate speech"}}"""),
            ),
            got,
        )
    }

    @Test
    fun missingAndWrongFieldsLeaveACardThatCanStillOpen() {
        val bare = MessagePart.AppCard("f1", "Notion", "Search pages")
        assertEquals(bare, part("""{"kind":"app","artifactId":"f1","server":"Notion","tool":"searchPages"}"""))
        assertEquals(
            bare,
            part("""{"kind":"app","artifactId":"f1","server":" Notion ","serverId":7,"tool":"search_pages","toolArguments":[1],"toolResult":"x","csp":"*","toolInfo":{"tool":"x"}}"""),
        )
    }

    @Test
    fun anAccountNamedDefaultIsNotNamed() {
        fun app(server: String) = assertIs<MessagePart.AppCard>(part("""{"kind":"app","artifactId":"f1","server":"$server","tool":"run"}""")).app
        assertEquals(listOf("Notion", "", "Notion (Work)"), listOf("Notion (default)", "Default", "Notion (Work)").map(::app))
    }

    @Test
    fun aCardWithNothingToOpenStaysALine() {
        val line = MessagePart.WebOnly("app")
        assertEquals(line, part("""{"kind":"app","server":"Notion","tool":"search"}"""))
        assertEquals(line, part("""{"kind":"app","artifactId":"../secrets","server":"Notion","tool":"search"}"""))
        assertEquals(line, part("""{"kind":"app","artifactId":"f1"}"""))
        assertEquals(MessagePart.WebOnly("phone_call"), part("""{"kind":"phone_call"}"""), "calls keep their line")
    }

    @Test
    fun aToolsNameIsPutInWords() {
        val names = listOf("generate_speech", "generateSpeech", "get-URL", "notion.pages/create", "HTTP_get")
        assertEquals(listOf("Generate speech", "Generate speech", "Get URL", "Notion pages create", "HTTP get"), names.map(::toolWords))
    }

    @Test
    fun aLongNameIsCut() {
        val card = assertIs<MessagePart.AppCard>(part("""{"kind":"app","artifactId":"f1","server":"${"a".repeat(900)}","tool":"run"}"""))
        assertEquals(200, card.app.length)
        assertEquals(JsonObject(emptyMap()), card.arguments)
    }
}
