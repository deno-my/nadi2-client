package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotVoice
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.data.voice.VoiceConnection
import com.nadi2.client.data.voice.VoiceRecording
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class VoiceApiTest {
    private val sent = mutableListOf<String>()
    private var answer = "{}"
    private var hangs = false

    /** What the space keeps of its own, as `/space-settings` answers it. */
    private var kept = 200 to "[]"

    /** What the space's own copy answers; [answer] is the account's. */
    private var ofSpace = "{}"

    private fun TestScope.api(space: Boolean = false) = VoiceApi(
        AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" },
            engine = MockEngine.create {
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler { request ->
                    val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                    sent += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                    if (hangs) awaitCancellation()
                    val (status, said) = when {
                        request.url.encodedPath.endsWith("/space-settings") -> kept
                        request.url.parameters["scope"] == "space" -> 200 to ofSpace
                        else -> 200 to answer
                    }
                    respond(said, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            },
        ),
        ofSpace = space,
    )

    @Test
    fun aRecordingComesBackAsWords() = runTest {
        answer = """{"text":" Hello there. "}"""
        assertEquals("Hello there.", api().transcribe(VoiceRecording("hi".encodeToByteArray(), "audio/m4a"), "ms").getOrNull())
        assertEquals("""POST /voice/transcribe {"audioBase64":"aGk=","mimeType":"audio/m4a","language":"ms"}""", sent.single())
        api().transcribe(VoiceRecording("hi".encodeToByteArray(), "audio/wav"), null, "call-0001")
        assertEquals("""POST /voice/transcribe {"audioBase64":"aGk=","mimeType":"audio/wav","callId":"call-0001"}""", sent.last())
    }

    @Test
    fun aServerThatNeverAnswersIsLeft() = runTest {
        hangs = true
        val error = assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(api().transcribe(VoiceRecording(ByteArray(1), "audio/wav"), null)).error)
        assertEquals(VoiceApi.TIMED_OUT, error.code)
    }

    @Test
    fun theSettingsAreReadAndChanged() = runTest {
        answer = """{"included":true,"transcribe":true,"provider":"openai","voiceId":"alloy","providers":[{"id":"openai","name":"OpenAI","connected":true,"voiceId":"alloy","minKeyLength":8,"later":1}]}"""
        ofSpace = answer
        for ((space, scope) in listOf(false to "account", true to "space")) {
            sent.clear()
            val api = api(space)
            val read = api.settings().getOrNull()!!
            assertEquals("OpenAI", read.providers.single().name)
            changesAll(api, scope)
        }
    }

    @Test
    fun theServersOwnVoiceIsAvailableOnlyWhenTheServerSaysSo() = runTest {
        for ((field, available) in listOf("" to null, ""","includedAvailable":false""" to false, ""","includedAvailable":true""" to true)) {
            answer = """{"included":false$field,"provider":"openai","providers":[{"id":"openai","name":"OpenAI","connected":true}]}"""
            val read = api().settings().getOrNull()!!
            assertEquals(false to available, read.included to read.includedAvailable)
            assertEquals(available, api().disconnect("openai").getOrNull()!!.includedAvailable)
        }
    }

    private suspend fun changesAll(api: VoiceApi, scope: String) {
        api.connect("google", " key12345 ")
        api.connectWith("google", VoiceConnection("c1", "Gemini"))
        api.use("openai")
        api.use(null)
        api.setVoice("openai", "echo")
        api.setSpeechModel("openai", "")
        api.disconnect("openai")
        api.voices("openai")
        api.speechModels("openai")
        api.lookup("xai", " v1 ")
        assertEquals(
            listOf(
                "GET /voice/settings?scope=$scope",
                """POST /voice/connect {"provider":"google","apiKey":"key12345","scope":"$scope"}""",
                """POST /voice/connect {"provider":"google","modelConnectionId":"c1","scope":"$scope"}""",
                """POST /voice/use {"provider":"openai","scope":"$scope"}""",
                """POST /voice/use {"provider":null,"scope":"$scope"}""",
                """POST /voice/voice {"provider":"openai","voiceId":"echo","scope":"$scope"}""",
                """POST /voice/speech-model {"provider":"openai","speechModel":"","scope":"$scope"}""",
                """POST /voice/disconnect {"provider":"openai","scope":"$scope"}""",
                "GET /voice/voices?provider=openai&scope=$scope",
                "GET /voice/speech-models?provider=openai&scope=$scope",
                "GET /voice/lookup?provider=xai&voiceId=v1&scope=$scope",
            ),
            sent,
        )
    }

    @Test
    fun theVoiceInUseIsTheAccountsUnlessTheSpaceHasItsOwn() = runTest {
        answer = """{"included":true,"transcribe":true}"""
        ofSpace = """{"transcribe":true,"realtime":true,"provider":"openai"}"""
        // What the space does not keep, its own copy does not know.
        for ((keeps, provider) in listOf("[]" to null, """["models","credentials"]""" to null, """["models","voice"]""" to "openai")) {
            kept = 200 to keeps
            assertEquals(provider, api().settingsInUse().getOrNull()!!.provider, keeps)
        }
        assertEquals(listOf("GET /space-settings", "GET /voice/settings?scope=space"), sent.takeLast(2))
        api().voicesInUse()
        assertEquals(listOf("GET /space-settings", "GET /voice/voices?scope=space"), sent.takeLast(2))
        kept = 200 to "[]"
        api().voicesInUse()
        assertEquals("GET /voice/voices?scope=account", sent.last())
        // An older server, where a space has no voice of its own.
        kept = 404 to """{"code":"NOT_FOUND","status":404,"message":"Not found"}"""
        assertEquals(true, api().settingsInUse().getOrNull()!!.included)
    }

    @Test
    fun withoutKnowingWhoseVoiceItIsNoneIsRead() = runTest {
        kept = 503 to """{"code":"X","status":503,"message":"Try later"}"""
        assertEquals(503, assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(api().settingsInUse()).error).status)
        assertEquals(listOf("GET /space-settings"), sent)
    }

    @Test
    fun onlyAVoiceOfThePersonsOwnThatCanDoItIsLive() = runTest {
        for ((settings, live) in listOf(
            """{"transcribe":true,"realtime":true,"provider":"openai"}""" to true,
            """{"transcribe":false,"realtime":true,"provider":"google"}""" to true,
            """{"transcribe":true,"realtime":true,"provider":"xai"}""" to true,
            """{"transcribe":true,"realtime":false,"provider":"openai"}""" to false,
            // A server that does not say.
            """{"transcribe":true,"provider":"openai"}""" to false,
            // The included voice, whatever the server says of it.
            """{"included":true,"transcribe":true,"realtime":true,"provider":null}""" to false,
            """{"transcribe":true,"realtime":true,"provider":"another"}""" to false,
        )) {
            answer = settings
            assertEquals(live, api().settings().getOrNull()!!.live, settings)
        }
    }

    @Test
    fun aBotGoesBackToTheAccountsVoice() {
        assertEquals("""{"botId":"b1","voiceId":"echo"}""", AppApiBotRepository.updateBody("b1", BotChanges(voice = BotVoice("echo"))).toString())
        assertEquals("""{"botId":"b1","voiceId":null}""", AppApiBotRepository.updateBody("b1", BotChanges(voice = BotVoice(null))).toString())
    }
}
