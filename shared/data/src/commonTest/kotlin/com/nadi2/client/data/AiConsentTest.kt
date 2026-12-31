package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.calls.CallApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class AiConsentTest {
    private var now = Instant.parse("2026-12-23T02:00:00Z")
    private val consent = AiConsent { now }
    private val sent = mutableListOf<String>()
    private var recipients = """{"key":"m1","name":"Example AI","use":"model","allowed":false}"""
    private var status = HttpStatusCode.OK
    private var allowing = HttpStatusCode.OK

    private fun TestScope.transport() = AppApiTransport(
        Nadi2Config("https://example.test"), token = { "t" },
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                sent += "$path ${(request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()}"
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                if (path == "/ai-consent") respond("""{"scope":"s1","version":"v1","recipients":[$recipients]}""", status, json)
                else if (path == "/ai-consent/allow" && allowing != HttpStatusCode.OK) respond("""{"code":"CONFLICT","status":409,"message":"AI data sharing changed. Review it again."}""", allowing, json)
                else if (path.startsWith("/ai-consent")) respond("""{"ok":true,"scope":"s1","version":"v1","recipients":[]}""", HttpStatusCode.OK, json)
                else respond("""{"ok":true}""", HttpStatusCode.OK, json)
            }
        },
        before = { method, path, body -> consent.check(this, "sp1", method, path, body) },
    )

    private suspend fun AppApiTransport.post(path: String, vararg body: Pair<String, String>) =
        send("POST", path, emptyList(), JsonObject(body.associate { (k, v) -> k to JsonPrimitive(v) }), JsonObject.serializer(), JsonObject.serializer())

    private fun answer(allow: Boolean) = consent.questions.value.first().answer(allow)

    @Test
    fun aMessageWaitsForTheAnswerAndThenGoes() = runTest {
        consent.shown(true)
        val sending = async { transport().post("/thread/send", "botId" to "b1", "text" to "Hello") }
        runCurrent()
        assertEquals("Example AI", consent.questions.value.single().recipient.name)
        assertEquals(listOf("""/ai-consent {"uses":["model","memory"],"botId":"b1"}"""), sent)
        answer(true)
        assertIs<Nadi2Result.Success<*>>(sending.await())
        assertEquals("""/ai-consent/allow {"scope":"s1","version":"v1","keys":["m1"]}""", sent[1])
        assertTrue(sent[2].startsWith("/thread/send"))
        assertTrue(consent.questions.value.isEmpty())
    }

    @Test
    fun notNowKeepsTheMessageHere() = runTest {
        consent.shown(true)
        val sending = async { transport().post("/thread/send", "botId" to "b1") }
        runCurrent()
        answer(false)
        assertEquals(AiConsent.CODE, ((sending.await() as Nadi2Result.Failure).error as Nadi2Error.Http).code)
        assertEquals(1, sent.size)
    }

    @Test
    fun notNowToAnOptionalOneGoesOnWithoutIt() = runTest {
        recipients = """{"key":"h1","name":"Helper AI","use":"model","allowed":false,"optional":true}"""
        consent.shown(true)
        val sending = async { transport().post("/thread/send", "botId" to "b1") }
        runCurrent()
        answer(false)
        assertIs<Nadi2Result.Success<*>>(sending.await())
        assertEquals("""/ai-consent/decline {"scope":"s1","version":"v1","keys":["h1"],"botId":"b1"}""", sent[1])
        // Said once, it is not asked again.
        recipients = """{"key":"h1","name":"Helper AI","use":"model","allowed":false,"optional":true,"declined":true}"""
        assertIs<Nadi2Result.Success<*>>(transport().post("/thread/send", "botId" to "b1"))
    }

    @Test
    fun aRuleSavedFromACardSetsTheBotGoingAndSoAsks() = runTest {
        consent.shown(true)
        val saving = async { transport().post("/approvals/rules/save-and-allow", "botId" to "b1", "sentence" to "Always allow x") }
        runCurrent()
        assertEquals(1, consent.questions.value.size)
        answer(true)
        assertIs<Nadi2Result.Success<*>>(saving.await())
        assertTrue(sent.last().startsWith("/approvals/rules/save-and-allow"))
        // Drafting one sets nothing going.
        transport().post("/approvals/rules/draft", "toolName" to "bash")
        assertTrue(sent.last().startsWith("/approvals/rules/draft"))
    }

    @Test
    fun twoRequestsAskOnce() = runTest {
        consent.shown(true)
        val both = listOf("/thread/send", "/thread/react").map { async { transport().post(it, "botId" to "b1") } }
        runCurrent()
        assertEquals(1, consent.questions.value.size)
        answer(true)
        both.forEach { assertIs<Nadi2Result.Success<*>>(it.await()) }
    }

    @Test
    fun withNobodyToAskNothingIsSent() = runTest {
        assertIs<Nadi2Result.Failure>(transport().post("/thread/send", "botId" to "b1"))
        assertEquals(1, sent.size)
    }

    @Test
    fun speechAsksTheServerOnceInAWhileAndAgainAfterAWithdrawal() = runTest {
        recipients = """{"key":"v1","name":"Example Voice","use":"voice","allowed":true}"""
        val transport = transport()
        repeat(3) { transport.post("/voice/speak") }
        assertEquals(1, sent.count { it.startsWith("/ai-consent") })
        now += 31.seconds
        transport.post("/voice/speak")
        assertEquals(2, sent.count { it.startsWith("/ai-consent") })
        consent.forget()
        transport.post("/voice/speak")
        assertEquals(3, sent.count { it.startsWith("/ai-consent") })
    }

    @Test
    fun anOlderServerIsNotAskedButAnUnreadableAnswerStopsTheRequest() = runTest {
        status = HttpStatusCode.NotFound
        assertIs<Nadi2Result.Success<*>>(transport().post("/thread/send", "botId" to "b1"))
        status = HttpStatusCode.InternalServerError
        assertIs<Nadi2Result.Failure>(transport().post("/thread/send", "botId" to "b1"))
    }

    @Test
    fun onlyWhatReachesAServiceIsAskedAbout() {
        fun uses(path: String, vararg body: Pair<String, JsonPrimitive>) = AiConsent.needOf("POST", path, JsonObject(body.toMap()))
        assertEquals(mapOf("botId" to "b1"), uses("/bots/b1/routines")?.target)
        assertEquals(mapOf("routineId" to "r1"), uses("/routines/r1/run")?.target)
        assertNull(uses("/routines/r1", "active" to JsonPrimitive(false)))
        assertNull(uses("/routines/r1/stop"))
        assertNull(uses("/thread/read"))
        assertNull(uses("/voice/prepare"))
    }

    @Test
    fun aCallAsksBeforeItsLineOpens() = runTest {
        recipients = """{"key":"v1","name":"Example Voice","use":"voice","allowed":false}"""
        consent.shown(true)
        val door = CallApi(transport()).door("b1", "sp1", "call-0001")
        val opening = async { door.open(returning = false) }
        runCurrent()
        assertEquals(listOf("""/ai-consent {"uses":["voice"]}"""), sent)
        answer(false)
        assertEquals("AI_CONSENT_REQUIRED", assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(opening.await()).error).code)
        // Without a yes there is no ticket, and without a ticket no line.
        assertTrue(sent.none { it.startsWith("/calls") })

        val asked = async { CallApi(transport()).ticket("b1", "sp1", "call-0001") }
        runCurrent()
        answer(true)
        asked.await()
        assertEquals("/calls/ticket", sent.last().substringBefore(' '))
        assertEquals(mapOf("botId" to "b1"), AiConsent.needOf("POST", "/calls/follow-up", JsonObject(mapOf("botId" to JsonPrimitive("b1"))))?.target)
        assertNull(AiConsent.needOf("POST", "/calls/end", JsonObject(emptyMap())))
    }

    @Test
    fun aPageAsksBeforeItsWordsReachABot() = runTest {
        consent.shown(true)
        for ((path, need) in listOf(
            "/pages/p1/ask" to """{"uses":["model","memory"]}""",
            "/pages/p1/routine-action/run" to """{"uses":["model","memory"],"routineId":"rt"}""",
            "/page-reviews/p1/comments/c1/ask-revision" to """{"pageId":"p1"}""",
        )) {
            sent.clear()
            val sending = async { transport().post(path, "routineId" to "rt") }
            runCurrent()
            assertEquals(listOf("/ai-consent $need"), sent)
            answer(false)
            assertIs<Nadi2Result.Failure>(sending.await())
            assertEquals(1, sent.size, "not sent without a yes")
        }
    }

    private val revise = "/page-reviews/p1/comments/c1/ask-revision"

    @Test
    fun aChangeToAPageAsksForThatPageAloneAndThenGoesOnce() = runTest {
        consent.shown(true)
        val asking = async { transport().post(revise, "retryOf" to "r1") }
        runCurrent()
        assertTrue(consent.questions.value.single().forPage)
        answer(true)
        assertIs<Nadi2Result.Success<*>>(asking.await())
        assertEquals(
            listOf(
                """/ai-consent {"pageId":"p1"}""", """/ai-consent/allow {"scope":"s1","version":"v1","keys":["m1"],"pageId":"p1"}""",
                """$revise {"retryOf":"r1"}""",
            ),
            sent,
        )
    }

    @Test
    fun aPageThatMayGoAsksNothing() = runTest {
        recipients = """{"key":"m1","name":"Example AI","use":"model","allowed":true}"""
        consent.shown(true)
        assertIs<Nadi2Result.Success<*>>(transport().post(revise))
        assertEquals(listOf("""/ai-consent {"pageId":"p1"}""", "$revise {}"), sent)
    }

    @Test
    fun notNowForAPageStopsItAndTellsTheServerNothing() = runTest {
        consent.shown(true)
        val asking = async { transport().post(revise) }
        runCurrent()
        answer(false)
        assertEquals(Nadi2Error.Http(403, AiConsent.NEEDED, AiConsent.CODE), assertIs<Nadi2Result.Failure>(asking.await()).error)
        assertEquals(listOf("""/ai-consent {"pageId":"p1"}"""), sent)
    }

    @Test
    fun notNowToAnOptionalOneForAPageNamesNoPage() = runTest {
        recipients = """{"key":"h1","name":"Helper AI","use":"model","allowed":false,"optional":true}"""
        consent.shown(true)
        val asking = async { transport().post(revise) }
        runCurrent()
        answer(false)
        assertIs<Nadi2Result.Success<*>>(asking.await())
        assertEquals(listOf("""/ai-consent/decline {"scope":"s1","version":"v1","keys":["h1"]}""", "$revise {}"), sent.drop(1))
    }

    @Test
    fun aListThatChangedMeanwhileStopsAPageAsItStopsAMessage() = runTest {
        allowing = HttpStatusCode.Conflict
        consent.shown(true)
        val errors = listOf(revise, "/thread/send").map { path ->
            val sending = async { transport().post(path, "botId" to "b1") }
            runCurrent()
            answer(true)
            assertIs<Nadi2Result.Failure>(sending.await()).error
        }
        assertEquals(409, assertIs<Nadi2Error.Http>(errors.first()).status)
        assertEquals(errors.first(), errors.last())
        assertTrue(sent.all { it.startsWith("/ai-consent") })
        // The next try reads the list anew.
        allowing = HttpStatusCode.OK
        val again = async { transport().post(revise) }
        runCurrent()
        answer(true)
        assertIs<Nadi2Result.Success<*>>(again.await())
    }

    @Test
    fun aYesForAPageIsNotOneForAChatOrAnotherPage() = runTest {
        consent.shown(true)
        val paths = listOf(revise, "/page-reviews/p2/comments/c1/ask-revision", "/thread/send", "/voice/speak")
        recipients = """{"key":"m1","name":"Example AI","use":"model","allowed":false},{"key":"v1","name":"Example Voice","use":"voice","allowed":false}"""
        val sending = paths.map { path -> async { transport().post(path, "botId" to "b1") } }
        runCurrent()
        // The same service and scope, and still a question for each.
        assertEquals(listOf(true, true, false, false), consent.questions.value.map { it.forPage })
        assertEquals(listOf("""{"pageId":"p1"}""", """{"pageId":"p2"}""", """{"uses":["model","memory"],"botId":"b1"}""", """{"uses":["voice"]}""").map { "/ai-consent $it" }, sent)
        consent.questions.value.first().answer(true)
        runCurrent()
        assertEquals(3, consent.questions.value.size)
        assertTrue(sent.none { it.startsWith("/thread/send") || it.startsWith("/page-reviews/p2") })
        consent.shown(false)
        assertEquals(1, sending.map { it.await() }.count { it is Nadi2Result.Success })
        // Nor is it kept: the server is asked again each time.
        recipients = """{"key":"m1","name":"Example AI","use":"model","allowed":true}"""
        sent.clear()
        repeat(2) { transport().post(revise) }
        assertEquals(2, sent.count { it.startsWith("/ai-consent") })
    }

    @Test
    fun thePagesIdIsReadAsItWasBeforeItWentIntoThePath() {
        fun page(part: String) = AiConsent.needOf("POST", "/page-reviews/$part/comments/c1/ask-revision", JsonObject(emptyMap()))?.pageId
        assertEquals("a/b c+d", page("a%2Fb%20c+d"))
        assertEquals("50%", page("50%"))
    }

    @Test
    fun aQuestionOnAPageIsNotStreamedWithoutAYes() = runTest {
        consent.shown(true)
        val asking = async { com.nadi2.client.data.pages.PagesApi(transport()).ask("p1", "How far?", "n") }
        runCurrent()
        answer(false)
        assertNull(asking.await())
        assertEquals(1, sent.size)
    }

    @Test
    fun whatOnlyThePersonSeesOfAPageAsksNothing() = runTest {
        consent.shown(true)
        for (path in listOf("/pages/p1/routine-action", "/pages/p1/source", "/pages/p1/visibility", "/page-reviews/p1/comments", "/page-reviews/p1/state")) assertIs<Nadi2Result.Success<*>>(transport().post(path))
        assertTrue(sent.none { it.startsWith("/ai-consent") })
    }
}
