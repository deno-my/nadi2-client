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
    fun aRouteWithoutTheFieldItIsNeededForDoesNotCount() = runTest {
        fun spec(fields: String) = """{"paths":{"/thread/send":{"post":{"requestBody":{"content":{"application/json":{"schema":{"properties":{$fields}}}}}}}}}"""
        assertEquals(emptySet(), serverRoutes(transport(spec(""""text":{}"""))))
        assertEquals(emptySet(), serverRoutes(transport("""{"paths":{"/thread/send":{"post":{}}}}""")))
        assertEquals(setOf(ServerRoute.SEND_TRANSCRIPT), serverRoutes(transport(spec(""""text":{},"expectedThreadId":{"type":"string"}"""))))
        assertEquals(setOf(ServerRoute.POINT_AND_ASK), serverRoutes(transport(spec(""""text":{},"pointSources":{"type":"array"}"""))))
    }

    @Test
    fun aServerThatOnlyTakesTheScreenHasNoCalls() = runTest {
        fun spec(vararg paths: String) = """{"paths":{${paths.joinToString(",") { "\"$it\":{\"post\":{}}" }}}}"""
        assertEquals(emptySet(), serverRoutes(transport(spec("/voice/live/ticket", "/notifications/calls"))))
        assertEquals(setOf(ServerRoute.CALL_BOT), serverRoutes(transport(spec("/voice/live/ticket", "/calls/ticket", "/calls/end", "/calls/follow-up"))))
        assertEquals(setOf(ServerRoute.CALL_PUSH), serverRoutes(transport(spec("/calls/devices"))))
    }

    @Test
    fun aServerThatOnlyReadsGroupsCannotChangeThem() = runTest {
        val read = """"/groups":{"get":{}%s},"/groups/{groupId}":{"get":{}%s}"""
        assertEquals(emptySet(), serverRoutes(transport("""{"paths":{${read.replace("%s", "")}}}""")))
        assertEquals(
            setOf(ServerRoute.CREATE_GROUP, ServerRoute.CHANGE_GROUP, ServerRoute.REMOVE_GROUP),
            serverRoutes(transport("""{"paths":{${read.replace("%s", ",\"post\":{}")},"/groups/{groupId}/remove":{"post":{}}}}""")),
        )
    }

    @Test
    fun everyRouteIsOneOfItsOwn() {
        val routes = ServerRoute.entries.map { "${it.method} ${it.path}" }
        assertEquals(emptyList(), ServerRoute.entries.groupBy { Triple(it.method, it.path, it.field) }.filterValues { it.size > 1 }.keys.toList())
        assertEquals(emptyList(), routes.filterNot { Regex("(GET|POST) (/([a-z0-9-]+|\\{[a-zA-Z]+\\}))+").matches(it) })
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
