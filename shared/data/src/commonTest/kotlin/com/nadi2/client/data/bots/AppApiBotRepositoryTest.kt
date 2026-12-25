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
import kotlinx.coroutines.Dispatchers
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
            engine = MockEngine.create {
                // One request at a time: some are made side by side, and the lists here take one writer.
                dispatcher = Dispatchers.Default.limitedParallelism(1)
                addHandler { request ->
                    requests += request
                    (request.body as? OutgoingContent.ByteArrayContent)?.let { bodies += Json.parseToJsonElement(it.bytes().decodeToString()).jsonObject }
                    val (status, body) = routes["${request.method.value} ${request.url.encodedPath}"]
                        ?: (HttpStatusCode.NotFound to """{"defined":false,"code":"NOT_FOUND","status":404,"message":"Not found"}""")
                    respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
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
    fun modelsKnowNadi2CreditAndTheirThinkingLevels() = runTest {
        routes["GET /api/app/models"] = HttpStatusCode.OK to """[
            {"provider":"deepseek","id":"v4","label":"DeepSeek V4","billing":"own","providerName":"DeepSeek"},
            {"provider":"openrouter","id":"sonnet","label":"Claude Sonnet 5.5","billing":"Uses Nadi Bot credits","managed":true,"providerName":"Nadi Bot Credit","ownKeyProviderName":"OpenRouter","thinkingLevels":["off","low","medium","high"]},
            {"provider":"openrouter","id":"haiku","label":"Claude Haiku 5.5","billing":"Uses Nadi Bot credits","managed":true,"providerName":"Nadi Bot Credit","ownKeyProviderName":"OpenRouter"}
        ]"""
        val catalog = (repository.models() as Nadi2Result.Success).value
        assertEquals(listOf("sonnet", "haiku", "v4"), catalog.models.map { it.id })
        assertEquals(listOf(true, true, false), catalog.models.map { it.credit })
        assertEquals(listOf("off", "low", "medium", "high"), catalog.models.first().thinkingLevels)
        assertEquals("OpenRouter", catalog.models.first().providerName)
    }

    @Test
    fun botModelsReadTheMainModelAndTheBackups() = runTest {
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to bot("b1", "Writer", modelProvider = "anthropic", modelId = "opus")
        routes["GET /api/app/bots/b1/models"] = HttpStatusCode.OK to
            """{"fallbacks":[{"provider":"openai","modelId":"gpt-6","credentialId":"c2","thinkingLevel":"low"},{"provider":"deepseek","modelId":"v4"}]}"""
        assertEquals(
            BotModels(BotModel("anthropic", "opus"), listOf(BotModel("openai", "gpt-6", "c2", "low"), BotModel("deepseek", "v4"))),
            (repository.botModels("b1") as Nadi2Result.Success).value,
        )
    }

    @Test
    fun botModelsFailWhenTheBackupsCannotBeRead() = runTest {
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to bot("b1", "Writer", modelProvider = "anthropic", modelId = "opus")
        assertIs<Nadi2Result.Failure>(repository.botModels("b1"))
    }

    @Test
    fun savingSendsTheWholeListMainFirst() = runTest {
        val saved = bot("b1", "Writer", modelProvider = "anthropic", modelId = "opus")
        routes["POST /api/app/bots/b1/models"] = HttpStatusCode.OK to """{"bot":$saved,"fallbacks":[{"provider":"openai","modelId":"gpt-6","credentialId":"c2","thinkingLevel":"low"}]}"""
        val models = BotModels(BotModel("anthropic", "opus", "c1"), listOf(BotModel("openai", "gpt-6", "c2", "low")))
        assertEquals(models, (repository.saveModels("b1", models) as Nadi2Result.Success).value)
        val sent = bodies.single()["models"] as kotlinx.serialization.json.JsonArray
        assertEquals(listOf("opus", "gpt-6"), sent.map { it.jsonObject["modelId"]!!.jsonPrimitive.content })
        assertEquals(listOf("c1", "c2"), sent.map { it.jsonObject["credentialId"]!!.jsonPrimitive.content })
        assertFalse("thinkingLevel" in sent[0].jsonObject)
        assertEquals("low", sent[1].jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
    }

    @Test
    fun savingTheDefaultSendsAnEmptyList() = runTest {
        routes["POST /api/app/bots/b1/models"] = HttpStatusCode.OK to """{"bot":${bot("b1", "Writer")},"fallbacks":[]}"""
        val saved = (repository.saveModels("b1", BotModels(null)) as Nadi2Result.Success).value
        assertTrue(saved.followsDefault)
        assertEquals("[]", bodies.single()["models"].toString())
    }

    private fun accounts(catalog: Nadi2Result<ModelCatalog>, inUse: Set<String> = emptySet()) =
        (catalog as Nadi2Result.Success).value.accountsToPick(inUse).map { it.name }

    private fun connect(vararg providers: String) {
        routes["GET /api/app/models/credentials"] = HttpStatusCode.OK to
            providers.mapIndexed { i, it -> """{"id":"c$i","provider":"$it","label":"Work","hasKey":true,"isDefault":false}""" }.joinToString(",", "[", "]")
    }

    private fun threeProviders() {
        routes["GET /api/app/models"] = HttpStatusCode.OK to
            listOf("anthropic", "openai", "deepseek").joinToString(",", "[", "]") { """{"provider":"$it","id":"m","label":"M","billing":"Uses your key"}""" }
        routes["GET /api/app/me"] = HttpStatusCode.OK to me("anthropic", "m")
        routes["GET /api/app/bots"] = HttpStatusCode.OK to "[${bot("b1", "Writer", modelProvider = "openai", modelId = "m")}]"
    }

    @Test
    fun modelsComeWithTheConnectedProviders() = runTest {
        threeProviders()
        connect("deepseek", "deepseek")
        val models = repository.models()
        val connected = (models as Nadi2Result.Success).value.connected
        assertEquals(setOf("deepseek"), connected.ids)
        assertTrue(connected.known)
        // Once for each of its two connections.
        assertEquals(listOf("DeepSeek", "DeepSeek"), accounts(models, inUse = setOf("openai")), "neither the default's nor a bot's provider is guessed")
        assertTrue(requests.none { it.url.encodedPath == "/api/app/bots" })
    }

    @Test
    fun aProviderConnectedMeanwhileShowsAtOnce() = runTest {
        threeProviders()
        connect("deepseek")
        repository.models()
        repository.models()
        fun reads() = requests.count { it.url.encodedPath == "/api/app/models" }
        assertEquals(1, reads(), "the list is kept while the connections stay the same")
        connect("openai", "deepseek")
        assertEquals(listOf("DeepSeek", "OpenAI"), accounts(repository.models()))
        assertEquals(2, reads())
    }

    @Test
    fun aSecondAccountIsFoundOnlyOnceItIsListed() = runTest {
        threeProviders()
        suspend fun find(id: String) = (repository.models() as Nadi2Result.Success).value.let { it.accountOn(id, it.accountsToPick()) }
        connect("deepseek")
        assertEquals("deepseek", find("c0")?.id)
        assertEquals(null, find("c1"), "the account already there is not the new one")
        connect("deepseek", "deepseek")
        assertEquals("c1", find("c1")?.credentialId)
    }

    @Test
    fun accountsOfAProviderAreOrderedByNameAndBadgedToMatch() = runTest {
        threeProviders()
        routes["GET /api/app/models/credentials"] = HttpStatusCode.OK to listOf("DeepSeek 3", "DeepSeek 2", "DeepSeek").withIndex()
            .joinToString(",", "[", "]") { (i, label) -> """{"id":"c$i","provider":"deepseek","label":"$label","hasKey":true,"isDefault":false}""" }
        val accounts = (repository.models() as Nadi2Result.Success).value.accountsToPick()
        assertEquals(listOf(null to null, "DeepSeek 2" to "2", "DeepSeek 3" to "3"), accounts.map { it.label to it.badge })
        assertEquals(listOf(false, false, true), accounts.map { it.runsUnnamed })
    }

    @Test
    fun aCustomServerOffersTheModelsSwitchedOnForIt() = runTest {
        threeProviders()
        fun server(id: String, model: String, vararg enabled: String) =
            """{"id":"$id","provider":"openai-compatible","label":"$id","hasKey":false,"isDefault":false,"modelId":"$model","enabledModelIds":${enabled.joinToString(",", "[", "]") { "\"$it\"" }}}"""
        routes["GET /api/app/models/credentials"] = HttpStatusCode.OK to "[${server("Home", "qwen3-32b", "qwen3-32b", "gemma-3")}]"
        val one = (repository.models() as Nadi2Result.Success).value.accountsToPick().single()
        assertEquals(listOf("qwen3-32b", "gemma-3"), one.models.map { it.id })
        assertEquals("OpenAI-compatible", one.name)

        routes["GET /api/app/models/credentials"] = HttpStatusCode.OK to "[${server("Home", "qwen3-32b", "qwen3-32b")},${server("Office", "llama-4")}]"
        val two = (repository.models() as Nadi2Result.Success).value.accountsToPick()
        assertEquals(listOf("Home" to listOf("qwen3-32b"), "Office" to listOf("llama-4")), two.map { it.credentialId to it.models.map(ModelChoice::id) })
    }

    @Test
    fun aServerWithoutTheCredentialsRouteLeavesTheGuess() = runTest {
        threeProviders()
        val models = repository.models()
        assertEquals(ConnectedProviders(setOf("openai"), known = false), (models as Nadi2Result.Success).value.connected)
        assertEquals(listOf("Anthropic", "OpenAI"), accounts(models))
        assertEquals(listOf("Anthropic", "DeepSeek", "OpenAI"), accounts(models, inUse = setOf("deepseek")))
    }

    @Test
    fun theConnectionsReadLastAreKeptWhenTheyCannotBeReadAgain() = runTest {
        threeProviders()
        connect("deepseek")
        repository.models()
        routes["GET /api/app/models/credentials"] = HttpStatusCode.InternalServerError to "{}"
        assertEquals(listOf("DeepSeek"), accounts(repository.models()))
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
        val created = repository.create(NewBot("  Meal planner ", "#3EC5A8", avatarFamily = 3, instructions = " Plan meals for the week "))
        assertEquals("b9", (created as Nadi2Result.Success).value.id)
        val body = bodies.single()
        assertEquals("Meal planner", body["name"]!!.jsonPrimitive.content)
        assertEquals("Plan meals for the week", body["instructions"]!!.jsonPrimitive.content)
        assertEquals("#3EC5A8", body["color"]!!.jsonPrimitive.content)
        assertEquals(3, body["avatarFamily"]!!.jsonPrimitive.content.toInt())
        assertFalse("description" in body)
        assertEquals(HttpMethod.Post, requests.single().method)
        assertEquals("Bearer t", requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun createWithAModelSetsItAfterwards() = runTest {
        routes["POST /api/app/bots"] = HttpStatusCode.OK to bot("b9", "Meal planner")
        routes["POST /api/app/bots/b9"] = HttpStatusCode.OK to bot("b9", "Meal planner", modelProvider = "openai", modelId = "gpt-6")
        val created = repository.create(NewBot("Meal planner", "#3EC5A8", null, model = ModelChange.To("openai", "gpt-6"), thinkingLevel = "low"))
        assertEquals("gpt-6", (created as Nadi2Result.Success).value.modelId)
        assertEquals(listOf("/api/app/bots", "/api/app/bots/b9"), requests.map { it.url.encodedPath })
        assertEquals("low", bodies[1]["thinkingLevel"]!!.jsonPrimitive.content)
    }

    @Test
    fun aRefusedModelStillGivesTheCreatedBot() = runTest {
        routes["POST /api/app/bots"] = HttpStatusCode.OK to bot("b9", "Meal planner")
        routes["POST /api/app/bots/b9"] = HttpStatusCode.BadRequest to """{"code":"BAD_REQUEST","status":400,"message":"Unknown model"}"""
        val created = repository.create(NewBot("Meal planner", "#3EC5A8", null, model = ModelChange.To("x", "y")))
        val bot = (created as Nadi2Result.Success).value
        assertEquals("b9", bot.id)
        assertTrue(bot.followsDefaultModel)
    }

    @Test
    fun aRefusedPhotoComesBackAsTheServersError() = runTest {
        routes["POST /api/app/bots/b1"] = HttpStatusCode.BadRequest to """{"code":"BAD_REQUEST","status":400,"message":"Invalid bot avatar"}"""
        val result = repository.update("b1", BotChanges(color = "data:image/webp;base64,AAAA"))
        val error = assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(result).error)
        assertEquals(400, error.status)
        assertEquals("data:image/webp;base64,AAAA", bodies.single()["color"]!!.jsonPrimitive.content)
    }

    @Test
    fun archiveRestoreAndTheArchivedList() = runTest {
        routes["POST /api/app/bots/b1/archive"] = HttpStatusCode.OK to """{"ok":true}"""
        routes["POST /api/app/bots/b1/restore"] = HttpStatusCode.OK to """{"ok":true}"""
        routes["GET /api/app/bots/archived"] = HttpStatusCode.OK to "[${bot("b1", "Old research")}]"
        assertIs<Nadi2Result.Success<Unit>>(repository.archive("b1"))
        val archived = (repository.archived() as Nadi2Result.Success).value.single()
        assertEquals("Old research", archived.name)
        assertEquals("#A27952", archived.color)
        assertIs<Nadi2Result.Success<Unit>>(repository.restore("b1"))
        assertEquals(listOf("POST", "GET", "POST"), requests.map { it.method.value })
    }

    @Test
    fun deletingSaysWhetherMemoriesGoAndWhichGroupsWent() = runTest {
        routes["GET /api/app/bots/b1/remove-preview"] = HttpStatusCode.OK to """[{"id":"g1","name":"Family"}]"""
        routes["POST /api/app/bots/b1/remove"] = HttpStatusCode.OK to """{"ok":true,"removedGroupIds":["g1"]}"""
        assertEquals(Nadi2Result.Success(listOf("Family")), repository.removePreview("b1"))
        assertEquals(Nadi2Result.Success(setOf("g1")), repository.remove("b1", deleteMemories = true))
        assertEquals("""{"deleteMemories":true}""", bodies.last().toString())
    }

    @Test
    fun aBotThatIsAlreadyGoneCountsAsDeleted() = runTest {
        val gone = HttpStatusCode.NotFound to """{"code":"NOT_FOUND","status":404,"message":"Not found"}"""
        routes["GET /api/app/bots/b1/remove-preview"] = gone
        routes["POST /api/app/bots/b1/remove"] = gone
        assertEquals(Nadi2Result.Success(emptyList()), repository.removePreview("b1"))
        assertEquals(Nadi2Result.Success(emptySet()), repository.remove("b1", deleteMemories = false))
        routes["POST /api/app/bots/b1/remove"] = HttpStatusCode.Forbidden to """{"code":"FORBIDDEN","status":403,"message":"Only the owner can"}"""
        assertIs<Nadi2Result.Failure>(repository.remove("b1", deleteMemories = false))
    }

    @Test
    fun thinkingIsSentOrCleared() {
        assertEquals("high", AppApiBotRepository.updateBody("b1", BotChanges(thinking = ThinkingChange("high")))["thinkingLevel"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, AppApiBotRepository.updateBody("b1", BotChanges(thinking = ThinkingChange(null)))["thinkingLevel"])
        assertFalse("thinkingLevel" in AppApiBotRepository.updateBody("b1", BotChanges(name = "x")))
    }

    @Test
    fun photosAreReadOnlyFromTheBotPhotoPath() = runTest {
        val outside = repository.photo("/api/app/me")
        assertIs<Nadi2Result.Failure>(outside)
        assertTrue(requests.isEmpty())
        assertTrue(isBotPhoto("/api/v1/bot-avatars/s1/b1/0123"))
        assertTrue(isBotPhoto("data:image/png;base64,AA"))
        assertFalse(isBotPhoto("#A27952"))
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

    @Test
    fun aBotsAddressIsReadAndClaimed() = runTest {
        routes["GET /api/app/bots/b1/email"] = HttpStatusCode.OK to """{"domain":"example.test","address":null}"""
        routes["POST /api/app/bots/b1/email"] = HttpStatusCode.OK to """{"address":"writer@example.test"}"""
        assertEquals(BotEmail("example.test", null), assertIs<Nadi2Result.Success<BotEmail?>>(repository.email("b1")).value)
        assertEquals("writer@example.test", assertIs<Nadi2Result.Success<String>>(repository.claimEmail("b1", " Writer ")).value)
        assertEquals("writer", bodies.single()["name"]?.jsonPrimitive?.content)
    }

    @Test
    fun aBotThatCanHaveNoAddressSaysSo() = runTest {
        routes["GET /api/app/bots/b1/email"] = HttpStatusCode.OK to "null"
        assertNull(assertIs<Nadi2Result.Success<BotEmail?>>(repository.email("b1")).value)
    }

    @Test
    fun theSwitchesAreReadAndSentOneByOne() = runTest {
        val bot = bot("b1", "Writer").trimEnd().removeSuffix("}")
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to """$bot,"canEdit":false,"access":"selected","replyMode":"messages","dailyCheckIns":true,"conversationMode":"private"}"""
        routes["POST /api/app/bots/b1"] = HttpStatusCode.OK to """$bot,"fleetManagement":false}"""
        routes["POST /api/app/bots/b1/computer/mode"] = HttpStatusCode.OK to """$bot,"access":"space"}"""
        val settings = assertIs<Nadi2Result.Success<BotProfile>>(repository.profile("b1")).value.settings
        assertFalse(settings.canEdit)
        assertEquals("selected", settings.access)
        assertEquals(listOf<Boolean?>(true, true, null), listOf(settings.isOn(BotSwitch.SHORT_TEXTS), settings.isOn(BotSwitch.CHECK_INS), settings.isOn(BotSwitch.CROSS_SPACE)))
        assertTrue(settings.privateChats)

        val saved = assertIs<Nadi2Result.Success<BotProfile>>(repository.setSwitch("b1", SwitchChange(BotSwitch.OTHER_BOTS, false)))
        assertEquals(false, saved.value.settings.isOn(BotSwitch.OTHER_BOTS))
        repository.setSwitch("b1", SwitchChange(BotSwitch.SHORT_TEXTS, true))
        repository.setSwitch("b1", SwitchChange(BotSwitch.OWN_COMPUTER, true))
        repository.update("b1", BotChanges(privateChats = false))
        assertEquals(
            listOf("""{"botId":"b1","fleetManagement":false}""", """{"botId":"b1","replyMode":"messages"}""", """{"mode":"dedicated"}""", """{"botId":"b1","conversationMode":"shared"}"""),
            bodies.map { it.toString() },
        )
        assertEquals("/api/app/bots/b1/computer/mode", requests[requests.size - 2].url.encodedPath)
    }

    @Test
    fun theToolsThatAreOffAreSentWithWhatWasOffBefore() = runTest {
        val bot = bot("b1", "Writer").trimEnd().removeSuffix("}")
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to """$bot,"disabledBuiltinTools":["web_search","skill:s1","a_newer_tool"]}"""
        routes["POST /api/app/bots/b1"] = HttpStatusCode.OK to "$bot}"
        val settings = assertIs<Nadi2Result.Success<BotProfile>>(repository.profile("b1")).value.settings
        assertEquals(listOf("web_search"), settings.toolsOff)
        assertEquals("Web search", toolTitle("web_search"))
        val before = settings.disabledBuiltinTools.orEmpty()
        repository.update("b1", BotChanges(tools = ToolsChange(before - "web_search", expected = before)))
        assertEquals(
            """{"botId":"b1","disabledBuiltinTools":["skill:s1","a_newer_tool"],"expectedDisabledBuiltinTools":["web_search","skill:s1","a_newer_tool"]}""",
            bodies.single().toString(),
        )
    }

    @Test
    fun earlierInstructionsAreReadAndPutBack() = runTest {
        val bot = bot("b1", "Writer").trimEnd().removeSuffix("}")
        routes["GET /api/app/bots/b1"] = HttpStatusCode.OK to """$bot,"instructionHistory":[{"id":"v1","instructions":"Be brief.","reason":"Manual edit","createdAt":"2026-12-10T08:15:00Z"}]}"""
        routes["POST /api/app/bots/b1/instructions/restore"] = HttpStatusCode.OK to "$bot}"
        val version = assertIs<Nadi2Result.Success<BotProfile>>(repository.profile("b1")).value.settings.instructionHistory.single()
        assertEquals("Be brief.", version.instructions)
        assertIs<Nadi2Result.Success<BotProfile>>(repository.restoreInstructions("b1", version.id, expected = "Write in a warm, plain voice."))
        assertEquals("""{"versionId":"v1","expectedInstructions":"Write in a warm, plain voice."}""", bodies.single().toString())
    }
}
