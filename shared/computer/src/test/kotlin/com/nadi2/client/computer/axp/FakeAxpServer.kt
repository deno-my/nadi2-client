package com.nadi2.client.computer.axp

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Answers as axp-cu-server 0.20.0 does, over real HTTP, with a made-up screen. Like the server it keeps
 * its picture and its controls until a job makes it look again.
 */
internal class FakeAxpServer(private val bootstrapToken: String) : AutoCloseable {
    class Job(val name: String, val params: JsonObject, val key: String?)

    private val http = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    private val workers = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    private val sessions = ConcurrentHashMap<String, String>()
    private val jobIds = ConcurrentHashMap<String, String>()
    private val sessionCount = AtomicInteger()

    val port: Int get() = http.address.port
    val opened = CopyOnWriteArrayList<JsonObject>()
    val jobs = CopyOnWriteArrayList<Job>()
    val cancelled = CopyOnWriteArrayList<String>()
    val closedSessions = AtomicInteger()

    /** What is really on the screen; [seen] is what the server last looked at. */
    @Volatile var screen = 1L
    @Volatile private var seen = 1L

    /** Answers for `state.read`, by address. */
    val states = ConcurrentHashMap<String, String>()

    /** Jobs that never end by themselves. */
    val hanging: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Jobs that fail, and why. */
    val failing = ConcurrentHashMap<String, String>()

    init {
        http.executor = workers
        http.createContext("/media/screen.jpg") { it.answer { screenshot(it) } }
        http.createContext("/") { it.answer { rpc(it) } }
        http.start()
    }

    fun jobNames() = jobs.map { it.name }

    override fun close() {
        http.stop(0)
        workers.shutdownNow()
    }

    private fun HttpExchange.answer(block: () -> Unit) = use {
        try {
            block()
        } catch (e: Exception) {
            sendResponseHeaders(500, -1)
        }
    }

    private fun screenshot(exchange: HttpExchange) {
        val tag = "\"$seen\""
        exchange.responseHeaders["ETag"] = tag
        exchange.responseHeaders["X-Frame-Seq"] = seen.toString()
        if (exchange.requestHeaders.getFirst("If-None-Match") == tag) return exchange.sendResponseHeaders(304, -1)
        exchange.responseHeaders["X-Image-Width"] = "1280"
        exchange.responseHeaders["X-Image-Height"] = "720"
        val body = "picture $seen".toByteArray()
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.write(body)
    }

    private fun rpc(exchange: HttpExchange) {
        val request = axpJson.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
        val params = request.getValue("params").jsonObject
        val method = request.text("method")
        val answer = when {
            method == "session.open" ->
                if (exchange.requestHeaders.getFirst("Authorization") == "Bearer $bootstrapToken") open(params) else error(-32004, "unauthorized")
            sessions[params.text("session_id")] != params.text("cap_token") -> error(-32004, "unauthorized")
            method == "session.close" -> {
                sessions.remove(params.text("session_id"))
                closedSessions.incrementAndGet()
                result("""{"ok":true}""")
            }
            method == "state.read" -> states[params.text("uri")]
                ?.let { result("""{"uri":"x","content_type":"application/json","revision":1,"value":$it}""") }
                ?: error(-32001, "state not found")
            method == "job.start" -> start(params)
            method == "job.cancel" -> {
                cancelled += params.text("job_id")
                result("""{"ok":true}""")
            }
            else -> error(-32601, "method not found")
        }
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", request.getValue("id"))
            put(answer.first, answer.second)
        }.toString().toByteArray()
        exchange.responseHeaders["Content-Type"] = "application/json"
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.write(body)
    }

    private fun open(params: JsonObject): Pair<String, JsonElement> {
        opened += params
        val id = "s-${sessionCount.incrementAndGet()}"
        sessions[id] = "token-of-$id"
        return result("""{"session_id":"$id","granted_tier":"dev-none","cap_token":"token-of-$id","protocol_version":"1.0.0"}""")
    }

    private fun start(params: JsonObject): Pair<String, JsonElement> {
        val name = params.text("name")
        val asked = opened.last().getValue("capabilities").jsonArray.map { it.jsonPrimitive.content }
        if ("tool:$name" !in asked) return error(-32002, "capability denied")
        val key = params["idempotency_key"]?.jsonPrimitive?.content
        val body = params.getValue("params").jsonObject
        var isNew = false
        val id = jobIds.computeIfAbsent(key ?: "none-${jobs.size}") {
            isNew = true
            "j-${jobIds.size + 1}"
        }
        if (isNew) jobs += Job(name, body, key)
        if (id in cancelled) return result("""{"job_id":"$id","status":{"status":"killed"}}""")
        if (name in hanging) {
            Thread.sleep(params["wait_ms"]?.jsonPrimitive?.longOrNull ?: 0)
            return result("""{"job_id":"$id"}""")
        }
        failing[name]?.let { return failed(id, it) }
        val frame = body["frame_seq"]?.jsonPrimitive?.longOrNull
        if (frame != null) {
            if (body["verify_visual"]?.jsonPrimitive?.content == "true") seen = screen
            if (frame != seen) return failed(id, "stale_target: screen region around (1, 1) changed since frame_seq $frame")
        }
        seen = screen
        return result("""{"job_id":"$id","status":{"status":"exited","code":0},"result":{"status":"ok","output":"","error":"","returncode":0}}""")
    }

    private fun failed(id: String, reason: String) =
        result("""{"job_id":"$id","status":{"status":"failed","reason":${JsonPrimitive(reason)}}}""")

    private fun result(json: String) = "result" to axpJson.parseToJsonElement(json)

    private fun error(code: Int, message: String) = "error" to axpJson.parseToJsonElement("""{"code":$code,"message":"$message"}""")

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
}

/** A stand-in for the server's program. Its first argument says how it behaves. */
internal object FakeAxpServerMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val token = System.getenv("AXP_BOOTSTRAP_TOKEN")
        when (args.first()) {
            "crash" -> {
                System.err.println("no display, token $token")
                exitProcess(3)
            }
            "silent" -> Thread.sleep(60_000)
            "stubborn" -> Runtime.getRuntime().addShutdownHook(Thread { Thread.sleep(60_000) })
        }
        if (args.first() == "show") System.err.println("args=${args.drop(1).joinToString(" ")} env=${System.getenv().keys.sorted()}")
        val server = FakeAxpServer(token)
        System.err.println("axp-cu-server listening on 127.0.0.1:${server.port} (backend: fake)")
        Thread.sleep(60_000)
    }
}
