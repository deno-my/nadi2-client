package com.nadi2.client.ui.calls

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketExtension
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import io.ktor.utils.io.InternalAPI
import java.net.ProtocolException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** The server's end of live calls, written from its description. It understands nothing: a test says what it hears and answers. */
internal class FakeLines {
    /** Each connection, the newest last. */
    val opened = CopyOnWriteArrayList<FakeLine>()

    /** The status that answers instead of a connection. */
    @Volatile
    var refusal: Int? = null

    @Volatile
    var reachable = true

    /** What a new call is told first. */
    @Volatile
    var greeting = READY

    /** The numbers of the pieces of sound that arrived, and how many of them arrived again. */
    val numbers = CopyOnWriteArrayList<Long>()

    @Volatile
    var twice = 0
    val sound = CopyOnWriteArrayList<Byte>()

    fun MockRequestHandleScope.connect(request: HttpRequestData): HttpResponseData {
        check(reachable) { "connection refused" }
        // As the network library of a Mac says it.
        refusal?.let { throw ProtocolException("Expected HTTP 101 response but was '$it Refused'") }
        val line = FakeLine(this@FakeLines, request.url.parameters.entries().associate { it.key to it.value.first() }, request.headers[HttpHeaders.Authorization])
        opened += line
        val plain = respond("", HttpStatusCode.SwitchingProtocols)
        return HttpResponseData(plain.statusCode, plain.requestTime, plain.headers, plain.version, line, plain.callContext)
    }

    companion object {
        const val READY = """{"type":"ready","callId":"c","provider":"openai","resume":{"token":"come-back","holdMs":30000}}"""
    }
}

/** One connection. What the app sends is answered at once. */
@OptIn(InternalAPI::class)
internal class FakeLine(private val lines: FakeLines, val query: Map<String, String>, val signIn: String?) : DefaultWebSocketSession {
    override val coroutineContext: CoroutineContext = Job() + Dispatchers.Unconfined
    override val incoming = Channel<Frame>(Channel.UNLIMITED)
    override val outgoing = Channel<Frame>(Channel.UNLIMITED)
    private val over = CompletableDeferred<CloseReason?>()
    override val closeReason: Deferred<CloseReason?> get() = over
    override val extensions: List<WebSocketExtension<*>> = emptyList()
    override var masking = false
    override var maxFrameSize = Long.MAX_VALUE
    override var pingIntervalMillis = 0L
    override var timeoutMillis = 0L

    /** The kinds of what arrived, in order. */
    val got = CopyOnWriteArrayList<String>()

    /** The code the app closed it with. */
    @Volatile
    var code: Short? = null
        private set

    init {
        if (query["resume"] == "offer") say(lines.greeting)
        launch {
            for (frame in outgoing) when (frame) {
                is Frame.Text -> heard(Json.parseToJsonElement(frame.readText()).jsonObject)
                is Frame.Close -> {
                    code = frame.readReason()?.code
                    incoming.close()
                }
                else -> Unit
            }
        }
    }

    private fun heard(message: JsonObject) {
        val type = message.getValue("type").jsonPrimitive.content
        got += type
        when (type) {
            "return" -> say("""{"type":"returned","received":${lines.numbers.lastOrNull() ?: 0}}""")
            "alive" -> say("""{"type":"alive","received":${lines.numbers.lastOrNull() ?: 0}}""")
            "audio" -> {
                val number = message.getValue("seq").jsonPrimitive.long
                if (number <= (lines.numbers.lastOrNull() ?: 0)) {
                    lines.twice++
                } else {
                    lines.numbers += number
                    lines.sound += Base64.decode(message.getValue("payload").jsonPrimitive.content).asList()
                }
            }
        }
    }

    fun say(message: String) {
        incoming.trySend(Frame.Text(message))
    }

    /** The bot speaks [words], as sound whose letters they are. */
    fun speak(words: String) = say("""{"type":"audio","payload":"${Base64.encode(words.encodeToByteArray())}"}""")

    fun writes(words: String, byPerson: Boolean) = say("""{"type":"transcript","speaker":"${if (byPerson) "user" else "bot"}","text":${JsonPrimitive(words)}}""")

    fun phase(phase: String) = say("""{"type":"phase","phase":"$phase"}""")

    fun closes(error: String) = say("""{"type":"closed","error":${JsonPrimitive(error)}}""")

    /** The network is gone. */
    fun drop() {
        incoming.close()
        outgoing.close()
    }

    override fun start(negotiatedExtensions: List<WebSocketExtension<*>>) = Unit

    override suspend fun flush() = Unit

    @Deprecated("Use cancel() instead.", ReplaceWith("cancel()", "kotlinx.coroutines.cancel"))
    override fun terminate() = coroutineContext.cancel()
}
