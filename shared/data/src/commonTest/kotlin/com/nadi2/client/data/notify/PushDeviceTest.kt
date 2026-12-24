package com.nadi2.client.data.notify

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class PushDeviceTest {
    private val sent = mutableListOf<String>()

    private fun TestScope.api(session: String = "one", answer: MockRequestHandleScope.() -> HttpResponseData = { ok() }): Nadi2AppApi {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                sent += "${request.headers[HttpHeaders.Authorization]} ${request.url.encodedPath} ${(request.body as TextContent).text}"
                answer()
            }
        }
        return Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { session }, engine = engine))
    }

    private fun MockRequestHandleScope.ok() = respond("""{"ok":true}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun device(stopped: () -> Unit = {}) = PushDevice("apns", stopped)

    @Test
    fun registersTheTokenOnceThereIsOneAndAgainWhenItChanges() = runTest {
        val device = device()
        backgroundScope.launch { device.register(api()) }
        runCurrent()
        assertEquals(emptyList(), sent)
        device.received("aabbccdd")
        runCurrent()
        assertEquals(listOf("""Bearer one /api/app/notifications/push {"token":"aabbccdd","transport":"apns"}"""), sent)
        assertTrue(device.delivers)
        device.received("eeff0011")
        runCurrent()
        assertEquals(2, sent.size)
    }

    @Test
    fun anotherSessionRegistersTheSameDeviceForItself() = runTest {
        val device = device()
        device.received("aabbccdd")
        val first = backgroundScope.launch { device.register(api("one")) }
        runCurrent()
        first.cancel()
        backgroundScope.launch { device.register(api("two")) }
        runCurrent()
        assertEquals(listOf("Bearer one", "Bearer two"), sent.map { it.substringBefore(" /") })
    }

    @Test
    fun aRefusalLeavesTheAppWithItsOwnNews() = runTest {
        val device = device()
        device.received("aabbccdd")
        backgroundScope.launch { device.register(api { respond("""{"code":"NOT_FOUND","status":404,"message":"No"}""", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json")) }) }
        advanceTimeBy(600_000)
        assertEquals(1, sent.size)
        assertFalse(device.delivers)
    }

    @Test
    fun aServerOutOfReachIsTriedAgain() = runTest {
        val device = device()
        device.received("aabbccdd")
        backgroundScope.launch { device.register(api { if (sent.size < 3) throw kotlinx.io.IOException("offline") else ok() }) }
        advanceTimeBy(600_000)
        assertEquals(3, sent.size)
        assertTrue(device.delivers)
    }

    @Test
    fun signingOutStopsTheDeviceAndClearsWhatWasPosted() = runTest {
        var stopped = 0
        var cleared = 0
        val device = device { stopped++ }
        device.received("aabbccdd")
        val signedIn = backgroundScope.launch { device.register(api()) }
        runCurrent()
        val notifier = object : SystemNotifier {
            override fun show(alert: ChatAlert, sound: Boolean) = Unit
            override fun clear() { cleared++ }
        }
        signedIn.cancel()
        AppNotifications(MutableStateFlow(true), notifier, push = device).signedOut()
        assertEquals(1, stopped)
        assertEquals(1, cleared)
        assertFalse(device.delivers)
        assertNull(device.token.value)
    }

    @Test
    fun newsTheServerSendsItselfIsNotPostedTwice() = runTest {
        val shown = mutableListOf<String>()
        val alerts = MutableSharedFlow<ChatAlert>()
        val device = device()
        backgroundScope.launch { AppNotifications(MutableStateFlow(false), { alert, _ -> shown += alert.body }, push = device).deliver(alerts) }
        runCurrent()
        alerts.emit(ChatAlert(ChatAlert.Kind.REPLY, "Writer", "Before", "b1"))
        device.received("aabbccdd")
        backgroundScope.launch { device.register(api()) }
        runCurrent()
        alerts.emit(ChatAlert(ChatAlert.Kind.REPLY, "Writer", "After", "b1"))
        runCurrent()
        assertEquals(listOf("Before"), shown)
    }
}
