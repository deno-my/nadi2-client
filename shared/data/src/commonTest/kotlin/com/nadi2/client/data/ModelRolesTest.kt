package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ConnectedAccount
import com.nadi2.client.data.bots.ConnectedProviders
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.AppApiModelRoles
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.forRole
import com.nadi2.client.data.models.withoutMain
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModelRolesTest {
    private val sent = mutableListOf<String>()

    private suspend fun TestScope.api(answer: String, ofSpace: Boolean = false): AppApiModelRoles {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "token")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer, headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        return AppApiModelRoles(SessionManager(tokens, { null }, config, engine).also { it.restore() }.appTransport { "work" }, ofSpace)
    }

    private val sonnet = BotModel("anthropic", "sonnet", creditOfferingId = "o1", thinking = "high")
    private val haiku = BotModel("openrouter", "haiku", credentialId = "c1")

    @Test
    fun readsARole() = runTest {
        val role = api(
            """{"primary":{"provider":"anthropic","modelId":"sonnet","thinkingLevel":"high","creditOfferingId":"o1"},
                "backups":[{"provider":"openrouter","modelId":"haiku","thinkingLevel":null,"credentialId":"c1"}],"deploymentPrimary":null,"seesImages":true,"later":1}""",
        ).role(ModelRole.MAIN).getOrNull()!!
        assertEquals(BotModels(sonnet, listOf(haiku), maxBackups = 10), role.chosen)
        assertEquals(true, role.seesImages)
        assertEquals(listOf("GET /models/roles/main?scope=account"), sent)
    }

    @Test
    fun savesOnlyWhatChanged() = runTest {
        val api = api("""{"primary":null,"backups":[]}""")
        val before = BotModels(sonnet, listOf(haiku))
        api.save(ModelRole.MAIN, before, before.copy(main = sonnet.copy(thinking = null)))
        api.save(ModelRole.MAIN, before, before.removeBackup(0))
        api.save(ModelRole.APPROVAL, before, before.copy(main = null))
        api.save(ModelRole.MAIN, before, before.withoutMain())
        assertEquals(
            listOf(
                """POST /models/roles/main {"scope":"account","primary":{"provider":"anthropic","modelId":"sonnet","thinkingLevel":null,"creditOfferingId":"o1"}}""",
                """POST /models/roles/main {"scope":"account","backups":[]}""",
                """POST /models/roles/approval {"scope":"account","primary":null}""",
                """POST /models/roles/main {"scope":"account","primary":{"provider":"openrouter","modelId":"haiku","thinkingLevel":null,"credentialId":"c1"},"backups":[]}""",
            ),
            sent,
        )
    }

    @Test
    fun onlyApprovalIsOfferedModelsThatOnlyDecide() = runTest {
        val api = api(
            """[{"provider":"nadi2","id":"judge","label":"Judge","billing":"b","protocol":"decisions","managed":true},
                {"provider":"anthropic","id":"sonnet","label":"Sonnet","billing":"b","creditOfferingId":"o1"}]""",
        )
        assertEquals(listOf("sonnet"), api.options(ModelRole.COMPUTER).getOrNull()!!.map { it.id })
        val approval = api.options(ModelRole.APPROVAL).getOrNull()!!
        assertEquals(setOf("judge", "sonnet"), approval.map { it.id }.toSet())
        assertEquals("o1", approval.first { it.id == "sonnet" }.creditOfferingId)
    }

    @Test
    fun choosesAMediaModel() = runTest {
        val api = api(
            """{"image":{"options":[{"credentialId":"c1","modelId":"img","label":"GPT Image 2","provider":"openrouter","connectionLabel":"OpenRouter (Work)"}],"selected":{"credentialId":"c1","modelId":"img"}},
                "video":{"options":[],"selected":null}}""",
        )
        val media = api.media().getOrNull()!!
        assertEquals("GPT Image 2", media[MediaKind.IMAGE].chosen?.label)
        assertNull(media[MediaKind.VIDEO].chosen)
        api.setMedia(MediaKind.IMAGE, media[MediaKind.IMAGE].options.first())
        assertEquals("""POST /models/media/image {"scope":"account","credentialId":"c1","modelId":"img"}""", sent.last())
        api.setMedia(MediaKind.IMAGE, null)
        assertEquals("""POST /models/media/image {"scope":"account","credentialId":null,"modelId":null}""", sent.last())
    }

    @Test
    fun aSpacesOwnModelsAreReadAndSavedThere() = runTest {
        val api = api("""{"primary":null,"backups":[],"mode":"auto","image":{"options":[],"selected":null},"video":{"options":[],"selected":null}}""", ofSpace = true)
        api.role(ModelRole.MAIN)
        api.save(ModelRole.MAIN, BotModels(sonnet), BotModels(null))
        api.media()
        api.setMedia(MediaKind.VIDEO, null)
        // It can still follow the account's approvals, so this asks for those that apply.
        assertEquals(true, api.approvesByModel().getOrNull())
        assertEquals(
            listOf(
                "GET /models/roles/main?scope=space", """POST /models/roles/main {"scope":"space","primary":null}""",
                "GET /models/media?scope=space", """POST /models/media/video {"scope":"space","credentialId":null,"modelId":null}""", "GET /approvals/mode",
            ),
            sent,
        )
    }

    private val connected = ConnectedProviders(setOf("openrouter"), known = true, connections = listOf(ConnectedAccount("c1", "openrouter", "Work")))

    @Test
    fun aComputerNeedsCreditItCanNameOrAConnection() {
        val credit = ModelChoice("anthropic", "sonnet", "Sonnet", true, credit = true, creditOfferingId = "o1")
        val included = ModelChoice("openai", "gpt", "GPT", true, credit = true)
        val own = ModelChoice("openrouter", "haiku", "Haiku", true)
        val catalog = ModelCatalog(emptyList(), "openai", "gpt", connected)
        val choices = listOf(credit, included, own)
        assertEquals(listOf(credit, own), catalog.forRole(ModelRole.COMPUTER, choices, null).models)
        val approval = catalog.forRole(ModelRole.APPROVAL, choices, BotModel("anthropic", "sonnet"))
        assertEquals(choices, approval.models)
        assertEquals(credit, approval.default)
    }

    @Test
    fun namesWhatRunsAModel() {
        val catalog = ModelCatalog(listOf(ModelChoice("anthropic", "sonnet", "Sonnet", true, credit = true, creditOfferingId = "o1")), null, null, connected)
        assertEquals("Nadi Bot Credit", catalog.sourceOf(sonnet).name)
        val own = catalog.sourceOf(haiku)
        assertEquals(listOf("openrouter", "OpenRouter", "c1", "Work"), listOf(own.id, own.name, own.credentialId, own.label))
    }

    @Test
    fun payingAnotherWayNeverNamesTwoPayers() {
        val onKey = BotModels(haiku, listOf(BotModel("anthropic", "sonnet", credentialId = "c2")))
        assertEquals(BotModel("anthropic", "sonnet", creditOfferingId = "o1"), onKey.withMain(sonnet).main)
        assertEquals(sonnet.copy(creditOfferingId = null, credentialId = "c2"), BotModels(sonnet).withMain(BotModel("anthropic", "sonnet", "c2")).main)
    }
}
