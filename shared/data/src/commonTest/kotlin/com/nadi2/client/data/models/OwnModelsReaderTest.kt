package com.nadi2.client.data.models

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.AppApiBotRepositoryTest.Companion.bot
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OwnModelsReaderTest {
    /** Answers by Space and path; anything else is a 500. */
    private val answers = mutableMapOf<String, String>()
    private val catalog = ModelCatalog(listOf(ModelChoice("anthropic", "opus", "Claude Opus", recommended = false)), null, null)

    private fun reader(vararg spaces: String) = OwnModelsReader(
        { spaces.map { it to it.uppercase() } },
        { space ->
            Nadi2AppApi(
                AppApiTransport(
                    Nadi2Config("https://example.test"), { "t" }, { space },
                    engine = MockEngine { request ->
                        val answer = answers["${request.headers["x-nadi2-space-id"]} ${request.url.encodedPath.removePrefix("/api/app")}"]
                        respond(answer.orEmpty(), if (answer == null) HttpStatusCode.InternalServerError else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                ),
            )
        },
        { Nadi2Result.Success(catalog) },
    )

    private fun routine(id: String, name: String, provider: String?, model: String?) =
        """{"id":"$id","botId":"b","name":"$name","prompt":"Do it.","crons":[],"timezone":"UTC","active":true,"notify":true,"webhookEnabled":false,"githubEnabled":false,"createdAt":"2026-12-01T00:00:00.000Z",
            "modelProvider":${provider?.let { "\"$it\"" }},"modelId":${model?.let { "\"$it\"" }}}"""

    @Test
    fun everySpacesBotsAndRoutinesWithAModelOfTheirOwnAreListed() = runTest {
        answers["s1 /bots"] = "[${bot("b2", "Writer", "anthropic", "opus")},${bot("b1", "Ledger")},${bot("b3", "Old", "anthropic", "opus").replace("\"archivedAt\":null", "\"archivedAt\":\"2026-12-01T08:15:00Z\"")}]"
        answers["s1 /routines"] = """[{"botId":"b1","routines":[${routine("r1", "Invoices", "openai", "gone-model")},${routine("r2", "Plain", null, null)},${routine("r3", "Half", "openai", null)}]}]"""
        answers["s2 /bots"] = "[${bot("b4", "Plain")}]"
        answers["s2 /routines"] = "[]"
        val read = reader("s1", "s2").read()
        assertNull(read.error)
        assertEquals(
            listOf(SpaceOwnModels("s1", "S1", listOf(OwnModel("b1", "Ledger", "gone-model", "r1", "Invoices"), OwnModel("b2", "Writer", "Claude Opus")))),
            read.spaces,
        )
        assertEquals(2, read.count)
    }

    @Test
    fun aSpaceThatCannotBeReadDoesNotHideTheOthers() = runTest {
        answers["s2 /bots"] = "[${bot("b2", "Writer", "anthropic", "opus")}]"
        answers["s2 /routines"] = "[]"
        val read = reader("s1", "s2").read()
        assertEquals(listOf("s2"), read.spaces.map { it.spaceId })
        assertNotNull(read.error)
    }
}
