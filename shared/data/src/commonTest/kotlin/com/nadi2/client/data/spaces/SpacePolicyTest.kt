package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class SpacePolicyTest {
    private val sent = mutableListOf<String>()
    private var answer = """{"ok":true}"""

    private val api = AppApiSpaces { space ->
        AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { space },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.headers["x-nadi2-space-id"]}: ${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        )
    }

    private val mail = SpacePolicy.Tool("app:mail", "app", "Mail")
    private val shell = SpacePolicy.Tool("capability:shell", "capability", "Shell")

    @Test
    fun peopleAreTakenOutAndLeave() = runTest {
        api.removeMember("s2", "u3")
        answer = """{"ok":true,"activeSpaceId":"s1"}"""
        assertEquals("s1", api.leave("s2").getOrNull())
        api.setEnrollment("s2", "Shop", true)
        assertEquals(listOf("s2: POST /spaces/s2/members/u3/remove {}", "s2: POST /spaces/s2/leave {}", """s2: POST /spaces/s2/enrollment {"spaceName":"Shop","enabled":true}"""), sent)
    }

    @Test
    fun aSaveSaysEveryRuleAndNothingElse() = runTest {
        answer = """{"model":null,"membersCreateBots":true,"allowedTools":null,"canEdit":true,"tools":[{"key":"app:mail","kind":"app","name":"Mail"},{"key":"capability:shell","kind":"capability","name":"Shell"}]}"""
        val policy = api.policy("s2").getOrNull()!!
        assertFalse(policy.limits)
        api.savePolicy("s2", policy.copy(model = SpacePolicy.Model("anthropic", "claude")).limitingTools(true).allowing(shell, false))
        api.savePolicy("s2", policy.copy(membersCreateBots = false))
        assertEquals(
            listOf(
                "s2: GET /space-policy", """s2: POST /space-policy {"model":{"provider":"anthropic","modelId":"claude"},"membersCreateBots":true,"allowedTools":["app:mail"]}""",
                """s2: POST /space-policy {"model":null,"membersCreateBots":false,"allowedTools":null}""",
            ),
            sent,
        )
    }

    @Test
    fun limitingToolsStartsWithAllOfThemAllowed() {
        val free = SpacePolicy(tools = listOf(mail, shell))
        assertEquals(free, free.allowing(mail, false), "without a limit there is nothing to take a tool from")
        val limited = free.limitingTools(true)
        assertEquals(0, limited.toolsOff)
        val less = limited.allowing(mail, false)
        assertEquals(1, less.toolsOff)
        assertTrue(less.allows(shell))
        assertEquals(less, less.limitingTools(true))
        assertEquals(limited.allowedTools!!.toSet(), less.allowing(mail, true).allowing(mail, true).allowedTools!!.toSet())
        assertNull(less.limitingTools(false).allowedTools)
    }

    @Test
    fun theSizeOfASpacesComputers() = runTest {
        answer = """{"savedSize":null,"size":null,"available":["standard","large"],"canManage":true}"""
        assertEquals(SpaceComputerSize(null, listOf("standard", "large"), true), api.computerSize("s2").getOrNull())
        api.setComputerSize("s2", "large")
        api.setComputerSize("s2", null)
        assertEquals(listOf("s2: GET /computer-size?scope=space", """s2: POST /computer-size {"scope":"space","size":"large"}""", """s2: POST /computer-size {"scope":"space","size":null}"""), sent)
    }
}
