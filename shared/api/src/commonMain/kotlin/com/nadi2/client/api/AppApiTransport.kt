package com.nadi2.client.api

import com.nadi2.client.api.app.ApiError
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.ClientBuild
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSocketException
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.isSecure
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readLine
import io.ktor.utils.io.readRemaining
import io.ktor.utils.io.writeFully
import io.ktor.websocket.ChannelOverflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.io.readByteArray
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The bytes of one file to upload: its length, and a reader opened once per attempt. */
interface UploadBody {
    val length: Long

    /** Opens the bytes from the start. The caller closes the reader. */
    fun open(): UploadReader
}

/** Reads a file's bytes in order, as a stream does. */
interface UploadReader : AutoCloseable {
    /** Fills [buffer] from its start and returns how many bytes it read, or -1 at the end. */
    fun read(buffer: ByteArray): Int
}

/** An [UploadBody] held in memory, for small files such as a pasted picture. */
class BytesUploadBody(private val bytes: ByteArray) : UploadBody {
    override val length: Long get() = bytes.size.toLong()

    override fun open(): UploadReader = object : UploadReader {
        private var at = 0

        override fun read(buffer: ByteArray): Int {
            if (at >= bytes.size) return -1
            val n = minOf(buffer.size, bytes.size - at)
            bytes.copyInto(buffer, 0, at, at + n)
            at += n
            return n
        }

        override fun close() = Unit
    }
}

/** [body] as a request body of raw bytes, sent in chunks as it is read. */
private class StreamedBody(private val body: UploadBody, override val contentType: ContentType, private val onProgress: (Long) -> Unit) : OutgoingContent.WriteChannelContent() {
    override val contentLength: Long = body.length

    override suspend fun writeTo(channel: ByteWriteChannel) {
        val buffer = ByteArray(UPLOAD_CHUNK)
        var sent = 0L
        body.open().use { reader ->
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                channel.writeFully(buffer, 0, n)
                sent += n
                onProgress(sent)
            }
        }
        channel.flush()
    }

    private companion object {
        const val UPLOAD_CHUNK = 64 * 1024
    }
}

/** [text] as a JSON body that can be read only once, so no HTTP client sends it a second time after a connection drops. */
private class OnceBody(text: String) : OutgoingContent.WriteChannelContent() {
    private val bytes = text.encodeToByteArray()
    override val contentType: ContentType = ContentType.Application.Json
    override val contentLength: Long = bytes.size.toLong()

    override suspend fun writeTo(channel: ByteWriteChannel) {
        channel.writeFully(bytes)
        channel.flush()
    }
}

/** A GET answer that may be unchanged since the tag the client sent. */
sealed interface Tagged<out T> {
    data class Fresh<out T>(val value: T, val etag: String?) : Tagged<T>

    data object NotModified : Tagged<Nothing>
}

/** A failure inside a [Flow] from the App API, carrying the error to show. */
class AppApiException(val error: Nadi2Error) : Exception(error.message)

/** One item of a single event-stream connection: [Open] once the server accepts it, then each event. */
sealed interface SseItem<out T> {
    data object Open : SseItem<Nothing>

    data class Event<out T>(val value: T) : SseItem<T>
}

/**
 * Sends App API requests for the generated [com.nadi2.client.api.app.Nadi2AppApi].
 *
 * Every request carries the session token as `Authorization: Bearer`, the client build in
 * `x-nadi2-client-build` and, when [spaceId] gives one, the space in `x-nadi2-space-id`.
 *
 * @param token Read on every request, so signing in or out takes effect at once. Never logged.
 * @param idleTimeoutMillis An event stream that sends nothing for this long counts as dropped. The
 * server sends a heartbeat every 20 seconds.
 */
class AppApiTransport(
    val config: Nadi2Config,
    private val token: () -> String?,
    private val spaceId: () -> String? = { null },
    private val clientBuild: String = ClientBuild.headerValue(),
    engine: HttpClientEngine? = null,
    private val idleTimeoutMillis: Long = DEFAULT_IDLE_TIMEOUT_MILLIS,
    /** Where paths start. The sign-in routes lie beside the App API. */
    private val baseUrl: String = config.appApiUrl,
    /** Sent with every request: in the address of a GET and in a JSON body. */
    private val always: List<Pair<String, String>> = emptyList(),
    /** Sent in the JSON body of a request to the path named, besides [always]. Read on every request. */
    private val alsoTo: (path: String) -> List<Pair<String, String>> = { emptyList() },
    /** Runs before a request with a JSON body is sent. What it answers is the request's error, and nothing is sent. */
    private val before: (suspend AppApiTransport.(method: String, path: String, body: JsonObject) -> Nadi2Error?)? = null,
) {
    private val client: HttpClient = HttpClient(engine ?: defaultHttpClientEngine()) {
        expectSuccess = false
    }

    /** Sends a GET request and decodes the JSON answer. */
    suspend fun <T> get(
        path: String,
        query: List<Pair<String, String?>>,
        deserializer: DeserializationStrategy<T>,
    ): Nadi2Result<T> = call(deserializer) {
        method = HttpMethod.Get
        target(path, query + always)
    }

    /**
     * Sends a request with a JSON body and decodes the JSON answer. [once] is for a change that must not
     * happen twice and can take minutes: the HTTP client never sends it again by itself, and waits
     * [ONCE_WAIT_MILLIS] for the answer.
     */
    suspend fun <B, T> send(
        method: String,
        path: String,
        query: List<Pair<String, String?>>,
        body: B,
        bodySerializer: SerializationStrategy<B>,
        deserializer: DeserializationStrategy<T>,
        once: Boolean = false,
    ): Nadi2Result<T> = stopped(method, path, body, bodySerializer)?.let { Nadi2Result.Failure(it) } ?: call(deserializer) {
        this.method = HttpMethod.parse(method)
        target(path, query)
        val added = always + alsoTo(path)
        val text = if (added.isEmpty()) Nadi2Json.encodeToString(bodySerializer, body)
        else JsonObject((Nadi2Json.encodeToJsonElement(bodySerializer, body) as JsonObject) + added.map { (name, value) -> name to JsonPrimitive(value) }).toString()
        if (once) {
            setBody(OnceBody(text))
            timeout { socketTimeoutMillis = ONCE_WAIT_MILLIS }
        } else {
            contentType(ContentType.Application.Json)
            setBody(text)
        }
    }

    /**
     * Sends a GET request that the server may answer 304 when [etag] still matches, and decodes a
     * fresh answer with the tag it came with.
     */
    suspend fun <T> getTagged(
        path: String,
        query: List<Pair<String, String?>>,
        etag: String?,
        deserializer: DeserializationStrategy<T>,
    ): Nadi2Result<Tagged<T>> = try {
        val response = client.request {
            method = HttpMethod.Get
            target(path, query)
            etag?.let { header(HttpHeaders.IfNoneMatch, it) }
        }
        when {
            response.status == HttpStatusCode.NotModified -> Nadi2Result.Success(Tagged.NotModified)
            response.status.isSuccess() -> Nadi2Result.Success(Tagged.Fresh(decode(deserializer, response.bodyAsText()), response.headers[HttpHeaders.ETag]))
            else -> Nadi2Result.Failure(errorFor(response))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AppApiException) {
        Nadi2Result.Failure(e.error)
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }

    /**
     * Opens one event-stream connection and decodes the `data` of each `message` event. The flow
     * ends when the server sends `done` or closes the stream, and fails with [AppApiException] on
     * a refused request, an `error` event or a silent connection.
     */
    fun <T> events(
        path: String,
        query: List<Pair<String, String?>>,
        deserializer: DeserializationStrategy<T>,
    ): Flow<SseItem<T>> = events(deserializer) {
        method = HttpMethod.Get
        target(path, query + always)
    }

    /** Sends a POST with a JSON body whose answer is an event stream, read as [events] reads one. Nothing sends it again. */
    fun <B, T> sendForEvents(path: String, body: B, bodySerializer: SerializationStrategy<B>, deserializer: DeserializationStrategy<T>): Flow<SseItem<T>> = flow {
        stopped("POST", path, body, bodySerializer)?.let { throw AppApiException(it) }
        emitAll(
            events(deserializer) {
                method = HttpMethod.Post
                target(path, emptyList())
                contentType(ContentType.Application.Json)
                setBody(Nadi2Json.encodeToString(bodySerializer, body))
            },
        )
    }

    private fun <T> events(deserializer: DeserializationStrategy<T>, describe: HttpRequestBuilder.() -> Unit): Flow<SseItem<T>> = channelFlow {
        try {
            client.prepareRequest {
                describe()
                header(HttpHeaders.Accept, "text/event-stream")
                header(HttpHeaders.CacheControl, "no-cache")
            }.execute { response ->
                if (!response.status.isSuccess()) throw AppApiException(errorFor(response))
                send(SseItem.Open)
                val channel = response.bodyAsChannel()
                val parser = SseParser()
                while (true) {
                    val line = try {
                        withTimeout(idleTimeoutMillis) { channel.readLine() }
                    } catch (e: TimeoutCancellationException) {
                        throw AppApiException(Nadi2Error.Network("The live connection went quiet."))
                    } ?: break
                    val event = parser.feed(line) ?: continue
                    when (event.event) {
                        "message" -> send(SseItem.Event(decode(deserializer, event.data)))
                        "done" -> break
                        "error" -> throw AppApiException(streamError(event.data))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppApiException) {
            throw e
        } catch (e: Exception) {
            throw AppApiException(Nadi2Error.Network(e.message ?: "Network error"))
        }
    }

    /**
     * Reads a file the server serves outside the App API with the same token, such as a bot photo
     * at `/api/v1/bot-avatars/...`. Only paths under [FILE_PATHS] are read, so the token goes
     * nowhere else; any other path fails without a request.
     */
    suspend fun bytes(path: String): Nadi2Result<ByteArray> {
        if (FILE_PATHS.none { path.startsWith(it) } || ".." in path || "//" in path) {
            return Nadi2Result.Failure(Nadi2Error.Unexpected("This app does not read files from there."))
        }
        return try {
            val response = client.request {
                method = HttpMethod.Get
                url { takeFrom(config.baseUrl.trimEnd('/') + path) }
                identify()
            }
            if (response.status.isSuccess()) Nadi2Result.Success(response.bodyAsBytes()) else Nadi2Result.Failure(errorFor(response))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
        }
    }

    /**
     * Streams [body] as the raw bytes of a POST to [path], with [headers], and decodes the JSON
     * answer. The bytes are read in chunks as they are sent, so a large file never sits in memory;
     * [onProgress] gets the bytes sent so far.
     */
    suspend fun <T> upload(
        path: String,
        query: List<Pair<String, String?>>,
        headers: List<Pair<String, String>>,
        body: UploadBody,
        deserializer: DeserializationStrategy<T>,
        contentType: ContentType = ContentType.Application.OctetStream,
        onProgress: (Long) -> Unit = {},
    ): Nadi2Result<T> = call(deserializer) {
        method = HttpMethod.Post
        target(path, query)
        for ((name, value) in headers) header(name, value)
        setBody(StreamedBody(body, contentType, onProgress))
    }

    /**
     * Streams the raw bytes a GET to [path] answers into [onChunk], a buffer at a time, so a large
     * file never sits in memory. [onChunk] gets the buffer and how many of its bytes are new.
     * Answers the response's content type. Stops with an error past [maxBytes].
     */
    suspend fun download(
        path: String,
        query: List<Pair<String, String?>>,
        maxBytes: Long,
        onChunk: suspend (ByteArray, Int) -> Unit,
    ): Nadi2Result<String?> = try {
        client.prepareRequest {
            method = HttpMethod.Get
            target(path, query)
        }.execute { response ->
            if (!response.status.isSuccess()) return@execute Nadi2Result.Failure(errorFor(response))
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(DOWNLOAD_CHUNK)
            var total = 0L
            while (true) {
                val n = channel.readAvailable(buffer, 0, buffer.size)
                if (n < 0) break
                if (n == 0) continue
                total += n
                if (total > maxBytes) return@execute Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_TOO_LARGE))
                onChunk(buffer, n)
            }
            Nadi2Result.Success(response.headers[HttpHeaders.ContentType])
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }

    /** Sends a request with a JSON body and reads the raw bytes it answers, at most [maxBytes], with their content type. */
    suspend fun <B> sendForBytes(path: String, body: B, bodySerializer: SerializationStrategy<B>, maxBytes: Long): Nadi2Result<Pair<ByteArray, String?>> = stopped("POST", path, body, bodySerializer)?.let { Nadi2Result.Failure(it) } ?: try {
        client.prepareRequest {
            method = HttpMethod.Post
            target(path, emptyList())
            contentType(ContentType.Application.Json)
            setBody(Nadi2Json.encodeToString(bodySerializer, body))
        }.execute { response ->
            if (!response.status.isSuccess()) return@execute Nadi2Result.Failure(errorFor(response))
            val bytes = response.bodyAsChannel().readRemaining(maxBytes + 1).readByteArray()
            if (bytes.size > maxBytes) Nadi2Result.Failure(Nadi2Error.Unexpected("The answer is too large."))
            else Nadi2Result.Success(bytes to response.headers[HttpHeaders.ContentType])
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }

    /**
     * The status a GET of [url] answers, or null when it could not be asked. It is for an address that
     * carries its own permission, such as a live screen's: nothing of the session goes with it, no
     * redirect is followed, and no error tells of the address.
     */
    suspend fun statusOf(url: String): Int? {
        val asks = client.config { followRedirects = false }
        return try {
            asks.prepareRequest(url) { method = HttpMethod.Get }.execute { it.status.value }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            // The engine is the transport's own and stays.
            asks.close()
        }
    }

    private val sockets = lazy {
        client.config {
            install(WebSockets) {
                // A slow network holds up whoever sends, so that they see it.
                channels { outgoing = bounded(WAITING_FRAMES, ChannelOverflow.SUSPEND) }
            }
            followRedirects = false
        }
    }

    /**
     * Opens the WebSocket at [path] of the server, beside the App API. The one-time [ticket] is its sign-in:
     * the session's own token and space do not go with it. No redirect is followed, so the ticket reaches
     * no other server, and nothing it answers repeats the ticket. A browser cannot send it this way.
     */
    suspend fun openSocket(path: String, query: List<Pair<String, String?>>, ticket: String): SocketAnswer = try {
        val session = sockets.value.webSocketSession {
            url {
                takeFrom(config.baseUrl.trimEnd('/') + path)
                protocol = if (protocol.isSecure()) URLProtocol.WSS else URLProtocol.WS
                for ((name, value) in query) if (value != null) parameters.append(name, value)
            }
            header(ClientBuild.HEADER, clientBuild)
            header(HttpHeaders.Authorization, "Bearer $ticket")
        }
        SocketAnswer.Open(KtorLiveSocket(session))
    } catch (_: WebSocketException) {
        SocketAnswer.Refused
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
        SocketAnswer.Unreached
    } catch (e: Exception) {
        val said = e.message.orEmpty()
        val status = NOT_SWITCHED.find(said)?.groupValues?.get(1)?.toIntOrNull()
        if (status != null || BAD_ANSWER in said) SocketAnswer.Declined(status) else SocketAnswer.Unreached
    }

    fun close() {
        if (sockets.isInitialized()) sockets.value.close()
        client.close()
    }

    private suspend fun <B> stopped(method: String, path: String, body: B, serializer: SerializationStrategy<B>): Nadi2Error? =
        before?.invoke(this, method, path, Nadi2Json.encodeToJsonElement(serializer, body) as? JsonObject ?: JsonObject(emptyMap()))

    private fun HttpRequestBuilder.target(path: String, query: List<Pair<String, String?>>) {
        url {
            takeFrom(baseUrl.trimEnd('/') + path)
            for ((name, value) in query) if (value != null) parameters.append(name, value)
        }
        identify()
    }

    /** The client build, the token and the space, on every request. */
    private fun HttpRequestBuilder.identify() {
        header(ClientBuild.HEADER, clientBuild)
        token()?.takeIf { it.isNotBlank() }?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        spaceId()?.takeIf { it.isNotBlank() }?.let { header(SPACE_HEADER, it) }
    }

    private suspend fun <T> call(
        deserializer: DeserializationStrategy<T>,
        build: HttpRequestBuilder.() -> Unit,
    ): Nadi2Result<T> = try {
        val response = client.request(build)
        if (response.status.isSuccess()) {
            Nadi2Result.Success(decode(deserializer, response.bodyAsText()))
        } else {
            Nadi2Result.Failure(errorFor(response))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AppApiException) {
        Nadi2Result.Failure(e.error)
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }

    private fun <T> decode(deserializer: DeserializationStrategy<T>, text: String): T = try {
        Nadi2Json.decodeFromString(deserializer, text)
    } catch (e: SerializationException) {
        throw AppApiException(Nadi2Error.Unexpected(AppMessages.UNREADABLE_ANSWER))
    } catch (e: IllegalArgumentException) {
        throw AppApiException(Nadi2Error.Unexpected(AppMessages.UNREADABLE_ANSWER))
    }

    companion object {
        const val SPACE_HEADER: String = "x-nadi2-space-id"
        const val DEFAULT_IDLE_TIMEOUT_MILLIS: Long = 45_000
        private const val DOWNLOAD_CHUNK = 64 * 1024
        private const val WAITING_FRAMES = 8
        private const val ONCE_WAIT_MILLIS = 5L * 60 * 1000

        // How the systems word that a server answered a WebSocket with something else: OkHttp with the status, and Apple's without it (NSURLErrorBadServerResponse).
        private val NOT_SWITCHED = Regex("HTTP 101 response but was '(\\d{3})")
        private const val BAD_ANSWER = "NSURLErrorDomain Code=-1011"

        /** Where [bytes] may read: the bot photos the roster links to, and the logos of the apps catalog. */
        val FILE_PATHS: List<String> = listOf("/api/v1/bot-avatars/", "/api/app/apps/logos/", "/api/app/apps/more/logos/")

        internal suspend fun errorFor(response: HttpResponse): Nadi2Error {
            val body = runCatching { response.bodyAsText() }.getOrNull()
            // The sign-in routes (`/api/auth`) give a code and a message, and leave the status to the response.
            val apiError = body?.let {
                runCatching {
                    val said = Nadi2Json.parseToJsonElement(it) as JsonObject
                    Nadi2Json.decodeFromJsonElement(ApiError.serializer(), JsonObject(mapOf("status" to JsonPrimitive(response.status.value)) + said))
                }.getOrNull()
            }
            // A proxy says these for a server that is down; the server itself would give a reason.
            if (apiError == null && response.status.value in 502..504) return Nadi2Error.Network(response.status.description)
            return when (response.status) {
                // Only a 401 ends the session. A 403 refuses one thing (a group or bot the person
                // cannot use) and is shown as such, not as a sign-out.
                HttpStatusCode.Unauthorized ->
                    apiError?.let { Nadi2Error.Unauthorized(it.message) } ?: Nadi2Error.Unauthorized()
                else -> Nadi2Error.Http(
                    status = response.status.value,
                    message = apiError?.message ?: response.status.description,
                    code = apiError?.code,
                    reason = ((apiError?.data as? JsonObject)?.get("reason") as? JsonPrimitive)?.contentOrNull,
                )
            }
        }

        private fun streamError(data: String): Nadi2Error {
            val apiError = runCatching { Nadi2Json.decodeFromString(ApiError.serializer(), data) }.getOrNull()
                ?: return Nadi2Error.Unexpected("The live connection failed.")
            return if (apiError.status == 401L) {
                Nadi2Error.Unauthorized(apiError.message)
            } else {
                Nadi2Error.Http(apiError.status.toInt(), apiError.message, apiError.code)
            }
        }
    }
}
