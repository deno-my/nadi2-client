package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerRoutesTest {
    private fun transport(answer: String, status: HttpStatusCode = HttpStatusCode.OK) =
        AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = MockEngine { respond(answer, status) })

    @Test
    fun onlyRoutesWithTheRightMethodCount() = runTest {
        val spec = """{"openapi":"3.1.0","paths":{"/bot-sections":{"get":{}},"/bots/{botId}/remove":{"post":{}},"/spaces":{"get":{},"post":{}}}}"""
        assertEquals(setOf(ServerRoute.REMOVE_BOT, ServerRoute.CREATE_SPACE), serverRoutes(transport(spec)))
    }

    @Test
    fun aServerWithoutADescriptionHasNoneOfThem() = runTest {
        assertEquals(emptySet(), serverRoutes(transport("", HttpStatusCode.NotFound)))
    }

    @Test
    fun anUnreachableServerIsNotAnAnswer() = runTest {
        assertNull(serverRoutes(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = MockEngine { error("down") })))
    }
}
