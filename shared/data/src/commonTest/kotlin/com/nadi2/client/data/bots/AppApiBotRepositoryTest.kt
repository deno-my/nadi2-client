package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppApiBotRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()
    private val bodies = mutableListOf<JsonObject>()
    private val routes = mutableMapOf<String, Pair<HttpStatusCode, String>>()

    private val repository = AppApiBotRepository(
        AppApiTransport(
            Nadi2Config("https://example.test"),
            { "t" },
            engine = MockEngine { request ->
                requests += request
                (request.body as? OutgoingContent.ByteArrayContent)?.let { bodies += Json.parseToJsonElement(it.bytes().decodeToString()).jsonObject }
                val (status, body) = routes["${request.method.value} ${request.url.encodedPath}"]
                    ?: (HttpStatusCode.NotFound to """{"defined":false,"code":"NOT_FOUND","status":404,"message":"Not found"}""")
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
    )

    @Test
    fun profileReadsTheBot() = runTest {
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to bot("b1", "Writer", modelProvider = "anthropic", modelId = "claude-sonnet-5-5")
        val profile = (repository.profile("b1") as Nadi2Result.Success).value
        assertEquals("Writer", profile.name)
        assertEquals("Drafts emails, posts and notes in your voice", profile.description)
        assertEquals("Write in a warm, plain voice.", profile.instructions)
        assertEquals("#A27952", profile.color)
        assertFalse(profile.followsDefaultModel)
        assertTrue(profile.notifyOnFinish)
    }

    @Test
    fun modelsLeaveOutPlaceholdersAndKnowTheDefault() = runTest {
        routes["GET /api/app/models"] = HttpStatusCode.OK to """[
            {"provider":"openai","id":"gpt-6","label":"GPT-6","billing":"credits"},
            {"provider":"anthropic","id":"claude-sonnet-5-5","label":"Claude Sonnet 5.5","billing":"credits","recommended":true},
            {"provider":"x","id":"soon","label":"Coming soon","billing":"credits","placeholder":true},
            {"provider":"x","id":"judge","label":"Judge","billing":"credits","protocol":"decisions"}
        ]"""
        routes["GET /api/app/me"] = HttpStatusCode.OK to me(defaultProvider = "anthropic", defaultModel = "claude-sonnet-5-5")
        val catalog = (repository.models() as Nadi2Result.Success).value
        assertEquals(listOf("Claude Sonnet 5.5", "GPT-6"), catalog.models.map { it.label })
        assertEquals("Claude Sonnet 5.5", catalog.default?.label)
    }

    @Test
    fun modelsStillLoadWithoutTheAccount() = runTest {
        routes["GET /api/app/models"] = HttpStatusCode.OK to """[{"provider":"openai","id":"gpt-6","label":"GPT-6","billing":"credits"}]"""
        val catalog = (repository.models() as Nadi2Result.Success).value
        assertEquals(1, catalog.models.size)
        assertNull(catalog.default)
    }

    @Test
    fun createSendsTheFormAndReadsTheNewBot() = runTest {
        routes["POST /api/app/bots"] = HttpStatusCode.OK to bot("b9", "Meal planner")
        val created = repository.create(NewBot("  Meal planner ", "Plans meals for the week", "#3EC5A8", avatarFamily = 3))
        assertEquals("b9", (created as Nadi2Result.Success).value.id)
        val body = bodies.single()
        assertEquals("Meal planner", body["name"]!!.jsonPrimitive.content)
        assertEquals("Plans meals for the week", body["description"]!!.jsonPrimitive.content)
        assertEquals("#3EC5A8", body["color"]!!.jsonPrimitive.content)
        assertEquals(3, body["avatarFamily"]!!.jsonPrimitive.content.toInt())
        assertEquals(HttpMethod.Post, requests.single().method)
        assertEquals("Bearer t", requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun updateSendsOnlyWhatChanged() = runTest {
        routes["POST /api/app/bots/b1"] = HttpStatusCode.OK to bot("b1", "Writer", notify = false)
        val result = repository.update("b1", BotChanges(notifyOnFinish = false))
        assertFalse((result as Nadi2Result.Success).value.notifyOnFinish)
        assertEquals(setOf("botId", "notifyOnFinish"), bodies.single().keys)
    }

    @Test
    fun backToTheDefaultModelClearsBothModelFields() {
        val body = AppApiBotRepository.updateBody("b1", BotChanges(model = ModelChange.Default))
        assertEquals(JsonNull, body["modelProvider"])
        assertEquals(JsonNull, body["modelId"])
        val pinned = AppApiBotRepository.updateBody("b1", BotChanges(model = ModelChange.To("openai", "gpt-6")))
        assertEquals("openai", pinned["modelProvider"]!!.jsonPrimitive.content)
        assertEquals("gpt-6", pinned["modelId"]!!.jsonPrimitive.content)
    }

    @Test
    fun editsCarryTheInstructionsTheEditorOpened() {
        val body = AppApiBotRepository.updateBody("b1", BotChanges(instructions = " New ", expectedInstructions = "Old"))
        assertEquals("New", body["instructions"]!!.jsonPrimitive.content)
        assertEquals("Old", body["expectedInstructions"]!!.jsonPrimitive.content)
    }

    @Test
    fun aServerWithoutTheWriteRoutesIsRecognised() = runTest {
        val result = repository.update("b1", BotChanges(name = "Scribe"))
        val error = assertIs<Nadi2Result.Failure>(result).error
        assertTrue(error.isMissingRoute)
        assertFalse(Nadi2Error.Http(404, "No such bot", code = "BOT_NOT_FOUND").isMissingRoute)
        assertFalse(Nadi2Error.Network("offline").isMissingRoute)
    }

    private fun me(defaultProvider: String?, defaultModel: String?) =
        """{"userId":"u1","email":"a@example.test","name":"Aina","spaceId":"s1","needsModel":false,"ticketBoardEnabled":false,"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false,"defaultProvider":"$defaultProvider","defaultModel":"$defaultModel"}"""

    companion object {
        fun bot(id: String, name: String, modelProvider: String? = null, modelId: String? = null, notify: Boolean = true): String = """{
            "id":"$id","spaceId":"s1","name":"$name","title":"","description":"Drafts emails, posts and notes in your voice",
            "instructions":"Write in a warm, plain voice.","color":"#A27952","notifyOnFinish":$notify,"pinned":false,"sectionId":null,
            "archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,"threadId":"t1","preview":"","status":"idle",
            "computerMode":"team","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,
            "modelProvider":${modelProvider?.let { "\"$it\"" }},"modelId":${modelId?.let { "\"$it\"" }},"thinkingLevel":null,
            "teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""
    }
}
