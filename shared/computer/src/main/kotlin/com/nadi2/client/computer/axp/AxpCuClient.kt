package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.Screenshot
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.io.IOException
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Talks to one `axp-cu-server` on this computer: a session, its jobs, its state and its screenshots. */
internal class AxpCuClient(
    port: Int,
    private val bootstrapToken: String,
    private val capabilities: List<String> = AXP_CAPABILITIES,
    private val jobTimeoutMillis: Long = 15_000,
) : AutoCloseable {
    private val base = "http://127.0.0.1:$port"
    private val nextId = AtomicLong(1)
    private val opening = Mutex()
    private var session: AxpSession? = null
    private var jobsInSession = 0

    private val http = HttpClient(OkHttp) {
        expectSuccess = false
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 10_000 }
        engine {
            config {
                // The system's proxy must never see the screen, and a click must never be sent twice.
                proxy(Proxy.NO_PROXY)
                retryOnConnectionFailure(false)
            }
        }
    }

    /** Opens the session, or a new one once the server would remember no more jobs in this one. */
    suspend fun open(): AxpSession = opening.withLock {
        val current = session
        if (current != null && jobsInSession < MAX_JOBS_IN_SESSION) return current
        val params = axpJson.encodeToJsonElement(OpenSessionParams(capabilities)).jsonObject
        val opened: AxpSession = rpc("session.open", params, bootstrapToken)
        session = opened
        jobsInSession = 0
        if (current != null) ignoringFailure { closeSession(current) }
        opened
    }

    suspend fun readState(uri: String): StateEntry {
        val entry: StateEntry = call("state.read") { put("uri", uri) }
        // The server reports a failed read as a state with an error in it.
        entry.value["error"]?.let {
            throw ComputerUseException.Failed("The driver could not read the controls: ${it.jsonPrimitive.content}")
        }
        return entry
    }

    /**
     * Runs one capability to its end. Cancelling stops it on the server too, and returns once it has
     * ended there. The server knows a job only by the id its first answer brings, so that is waited for.
     */
    suspend fun run(capability: String, params: JsonObject = JsonObject(emptyMap())): JsonObject {
        val open = open()
        opening.withLock { jobsInSession++ }
        // The same key again asks for the same job, so this waits for a job and never starts a second one.
        val key = UUID.randomUUID().toString()
        val deadline = System.nanoTime() + jobTimeoutMillis * 1_000_000
        suspend fun startOrWait(waitMillis: Long): JobResponse = call("job.start", open) {
            put("kind", "capability")
            put("name", capability)
            put("params", params)
            put("idempotency_key", key)
            put("wait_ms", waitMillis)
        }
        var jobId: String? = null
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val answer = withContext(NonCancellable) { startOrWait(SLICE_MILLIS) }
                jobId = answer.jobId
                if (answer.status != null) {
                    jobId = null
                    return finished(capability, answer.status, answer.result)
                }
                if (System.nanoTime() > deadline) throw ComputerUseException.Failed("$capability took too long and was stopped")
            }
        } finally {
            jobId?.let { id ->
                withContext(NonCancellable) {
                    ignoringFailure {
                        call<JsonObject>("job.cancel", open) { put("job_id", id) }
                        // A cancelled job goes on for a moment, and could still press something.
                        startOrWait(END_MILLIS)
                    }
                }
            }
        }
    }

    /**
     * The main screen. The server keeps a picture until something it did itself changes the screen, so
     * call it after a job that makes it look again, or an old picture and a false "unchanged" come back.
     */
    suspend fun screenshot(maxWidth: Int, quality: Int, since: Long?): Screenshot {
        val response = send {
            http.get("$base/media/screen.jpg") {
                parameter("q", quality)
                parameter("max_w", maxWidth)
                since?.let { header(HttpHeaders.IfNoneMatch, "\"$it\"") }
            }
        }
        val status = response.status
        if (status != HttpStatusCode.OK && status != HttpStatusCode.NotModified) {
            val reason = response.bodyAsText().take(300)
            throw ComputerUseException.Failed("The driver could not capture the screen (HTTP ${status.value}): $reason")
        }
        val frame = response.number("X-Frame-Seq")
        if (status == HttpStatusCode.NotModified) return Screenshot.Unchanged(frame)
        return Screenshot.Image(
            frame = frame,
            width = response.number("X-Image-Width").toInt(),
            height = response.number("X-Image-Height").toInt(),
            jpeg = send { response.bodyAsBytes() },
        )
    }

    suspend fun closeSession() {
        val open = opening.withLock { session.also { session = null } } ?: return
        closeSession(open)
    }

    override fun close() = http.close()

    private suspend fun closeSession(open: AxpSession) {
        call<JsonObject>("session.close", open) {}
    }

    private suspend inline fun <reified T> call(method: String, open: AxpSession? = null, params: JsonObjectBuilder.() -> Unit): T {
        val used = open ?: open()
        val body = buildJsonObject {
            put("session_id", used.id)
            put("cap_token", used.token)
            params()
        }
        return rpc(method, body, bearer = null)
    }

    private suspend inline fun <reified T> rpc(method: String, params: JsonObject, bearer: String?): T {
        val request = RpcRequest(nextId.getAndIncrement(), method, params)
        val response = send {
            http.post("$base/") {
                contentType(ContentType.Application.Json)
                bearer?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                setBody(axpJson.encodeToString(request))
            }
        }
        if (response.status != HttpStatusCode.OK) {
            throw ComputerUseException.Refused("The driver refused $method (HTTP ${response.status.value})")
        }
        return try {
            val answer = axpJson.decodeFromString<RpcResponse>(send { response.bodyAsText() })
            answer.error?.let { throw failure(method, it.message, refused = it.code in REFUSALS) }
            axpJson.decodeFromJsonElement<T>(answer.result ?: throw SerializationException("no result"))
        } catch (e: IllegalArgumentException) {
            // Without the cause: its message quotes the answer, which can hold a token or what is on the screen.
            throw ComputerUseException.Failed("The driver's answer to $method was not understood (${e::class.simpleName})")
        }
    }

    private fun finished(capability: String, status: JobStatus, result: JsonElement?): JsonObject {
        when (status.status) {
            "exited" -> if (status.code != 0) throw ComputerUseException.Failed("$capability ended with code ${status.code}")
            "awaiting_approval" -> throw ComputerUseException.Refused("$capability waits for an approval in the driver")
            else -> throw failure(capability, status.reason ?: status.status, refused = false)
        }
        val value = result as? JsonObject ?: JsonObject(emptyMap())
        // A helper program can fail inside a job that ends well.
        val code = value["returncode"]?.jsonPrimitive?.intOrNull ?: 0
        if (code != 0) {
            val reason = value["error"]?.jsonPrimitive?.content?.take(300)
            throw ComputerUseException.Failed("$capability failed with code $code: $reason")
        }
        return value
    }

    private fun failure(what: String, reason: String, refused: Boolean): ComputerUseException = when {
        "stale_target" in reason -> ComputerUseException.StaleTarget("The screen changed there since it was looked at")
        refused -> ComputerUseException.Refused("The driver refused $what: $reason")
        else -> ComputerUseException.Failed("$what failed: $reason")
    }

    private inline fun <T> send(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw ComputerUseException.NotRunning("The driver does not answer", e)
    }

    private fun HttpResponse.number(name: String): Long =
        headers[name]?.toLongOrNull() ?: throw ComputerUseException.Failed("The driver's screenshot has no $name")

    private companion object {
        const val SLICE_MILLIS = 250L
        const val END_MILLIS = 1_000L

        /** The server remembers 1024 job keys a session and then takes no more. */
        const val MAX_JOBS_IN_SESSION = 1_000

        /** Denied, and unknown session or token. */
        val REFUSALS = setOf(-32002L, -32004L)
    }
}
