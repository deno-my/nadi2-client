package com.nadi2.client.desktop.fake

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.InternalAPI
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketExtension
import io.ktor.websocket.readText
import java.net.ProtocolException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** The server's end of a live call for pictures. It says only what it is told to [say], and that it is there. */
@OptIn(InternalAPI::class)
class FakeCallLine private constructor(first: String) : DefaultWebSocketSession {
    override val coroutineContext: CoroutineContext = Job() + Dispatchers.Default
    override val incoming = Channel<Frame>(Channel.UNLIMITED)
    override val outgoing = Channel<Frame>(Channel.UNLIMITED)
    override val closeReason: Deferred<CloseReason?> = CompletableDeferred()
    override val extensions: List<WebSocketExtension<*>> = emptyList()
    override var masking = false
    override var maxFrameSize = Long.MAX_VALUE
    override var pingIntervalMillis = 0L
    override var timeoutMillis = 0L

    init {
        say(first)
        launch {
            for (frame in outgoing) when (frame) {
                is Frame.Text -> if ("\"alive\"" in frame.readText()) say("""{"type":"alive","received":0}""")
                is Frame.Close -> incoming.close()
                else -> Unit
            }
        }
    }

    fun say(message: String) {
        incoming.trySend(Frame.Text(message))
    }

    fun writes(words: String, byPerson: Boolean) = say("""{"type":"transcript","speaker":"${if (byPerson) "user" else "bot"}","text":"$words"}""")

    fun drop() {
        incoming.close()
        outgoing.close()
    }

    override fun start(negotiatedExtensions: List<WebSocketExtension<*>>) = Unit

    override suspend fun flush() = Unit

    @Deprecated("Use cancel() instead.", ReplaceWith("cancel()", "kotlinx.coroutines.cancel"))
    override fun terminate() = coroutineContext.cancel()

    companion object {
        private const val READY = """{"type":"ready","callId":"c","provider":"openai","resume":{"token":"t","holdMs":30000}}"""

        /** Opens one, unless [voice] refuses it. */
        fun MockRequestHandleScope.connect(voice: FakeVoice): HttpResponseData {
            voice.lineRefusal?.let { throw ProtocolException("Expected HTTP 101 response but was '$it Refused'") }
            val line = FakeCallLine(voice.lineEnds?.let { """{"type":"closed","error":"$it"}""" } ?: READY)
            voice.line = line
            val plain = respond("", HttpStatusCode.SwitchingProtocols)
            return HttpResponseData(plain.statusCode, plain.requestTime, plain.headers, plain.version, line, plain.callContext)
        }
    }
}
