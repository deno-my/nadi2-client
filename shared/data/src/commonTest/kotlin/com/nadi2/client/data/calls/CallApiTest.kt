package com.nadi2.client.data.calls

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class CallApiTest {
    private val sent = mutableListOf<String>()
    private var answer = """{"ticket":"made-up-ticket","expiresAt":"2026-12-30T00:01:00.000Z"}"""
    private var status = HttpStatusCode.OK

    private fun TestScope.transport() = AppApiTransport(
        Nadi2Config("https://example.test"), token = { "t" },
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                sent += "${request.method.value} ${request.url.encodedPath} ${(request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString()}"
                respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        },
    )

    private fun TestScope.api() = CallApi(transport())

    @Test
    fun anIdHasEightToSixtyFourPlainCharacters() {
        for (good in listOf("12345678", "a-B_9-xyz", "x".repeat(64), CallApi.newCallId())) assertTrue(CallApi.isCallId(good), good)
        for (bad in listOf("", "1234567", "x".repeat(65), "with space", "call:12345", "dot.dot.dot", "ümlaut-1234", "12345678\n", "a/b/c/d/e")) assertFalse(CallApi.isCallId(bad), bad)
        assertNotEquals(CallApi.newCallId(), CallApi.newCallId())
    }

    @Test
    fun aTicketIsAskedForOneCall() = runTest {
        val ticket = assertIs<Nadi2Result.Success<LineTicket>>(api().ticket("bot", "home", "call-0001")).value
        assertEquals("made-up-ticket", ticket.secret)
        assertEquals("""POST /api/app/calls/ticket {"botId":"bot","spaceId":"home","callId":"call-0001"}""", sent.single())
    }

    @Test
    fun aBadIdIsNotSent() = runTest {
        assertIs<Nadi2Result.Failure>(api().ticket("bot", "home", "call 1"))
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aRefusalKeepsItsReason() = runTest {
        status = HttpStatusCode.PaymentRequired
        answer = """{"message":"Calls need a plan.","code":"SUBSCRIPTION_REQUIRED"}"""
        val error = assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(api().door("bot", "home", "call-0001").open(false)).error)
        assertEquals(402 to "SUBSCRIPTION_REQUIRED", error.status to error.code)
    }

    @Test
    fun anAnswerThatCannotBeReadDoesNotRepeatIt() = runTest {
        answer = """{"tickets":"made-up-ticket"}"""
        val error = assertIs<Nadi2Result.Failure>(api().ticket("bot", "home", "call-0001")).error
        assertFalse("made-up" in error.toString(), error.toString())
    }
}
