package com.nadi2.client.desktop.memory

import com.nadi2.client.desktop.fake.FakeBotProfile
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.parseQueryString
import io.ktor.utils.io.readAvailable
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking

/**
 * The made-up server for the memory runs, on 127.0.0.1 in a process of its own, so that what it uses is not
 * counted as the app's. It adds bots with photos and chats full of pictures to [FakeNadi2Server].
 *
 * MEM_PORT, MEM_BOTS (40), MEM_AVATAR (side of a bot's photo, 0 for none), MEM_PICS (pictures in each chat),
 * MEM_PIC (their size, as 2400x1600), MEM_WORKING (how many bots are always at work).
 * MEM_MEDIA is a folder with v720.mp4, v1080.mp4, v2160.mp4 (4K) and a.m4a: a third of the pictures are then videos and a third sounds.
 * `/mem?ask=words&bot=mem-1` has a bot stream a reply, `/mem?working=2` changes how many work, and `/mem` prints what was asked.
 */
fun main() {
    fun env(name: String, otherwise: Int) = System.getenv(name)?.toIntOrNull() ?: otherwise
    val avatar = env("MEM_AVATAR", 512)
    val pictures = env("MEM_PICS", 12)
    val (wide, high) = (System.getenv("MEM_PIC") ?: "2400x1600").split('x').map { it.toInt() }
    val fake = FakeNadi2Server(showcase = System.getenv("MEM_SHOWCASE") == "true")
    fake.heartbeats = true
    fake.workPace = 300
    fake.computers.shown = System.getenv("MEM_COMPUTERS") == "true"
    fake.computers.picture = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg(9, 1920, 1080))
    val media = File(System.getenv("MEM_MEDIA") ?: ".")
    val mixed = System.getenv("MEM_MEDIA") != null
    val ids = List(env("MEM_BOTS", 40)) { "mem-$it" }
    ids.forEachIndexed { n, id ->
        fake.bots[id] = FakeBotProfile(id, "Bot $n", "Helps with $n", "", if (avatar > 0) "/api/v1/bot-avatars/$id" else "#3EC5A8", createdAt = Clock.System.now() - n.minutes, preview = "Line $n")
    }
    fake.working = ids.take(env("MEM_WORKING", 0)).toSet()
    val made = ConcurrentHashMap<String, ByteArray>()
    val asked = ConcurrentHashMap<String, AtomicInteger>()
    val client = HttpClient(fake.engine()) { expectSuccess = false }
    val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), env("MEM_PORT", 3299)), 0)
    http.executor = Executors.newCachedThreadPool()
    http.createContext("/") { exchange ->
        runCatching {
            exchange.use {
                val path = it.requestURI.path
                val query = parseQueryString(it.requestURI.rawQuery.orEmpty())
                asked.getOrPut(path.replace(Regex("\\d+"), "N")) { AtomicInteger() }.incrementAndGet()
                val bot = query["botId"]
                when {
                    path == "/mem" -> {
                        query["ask"]?.let { words -> fake.ask(words, query["bot"].orEmpty()) }
                        query["computer"]?.let { n -> fake.computers.picture = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg(n.toInt(), 1920, 1080)) }
                        query["working"]?.toIntOrNull()?.let { n ->
                            fake.working = ids.take(n).toSet()
                            runBlocking { fake.rosterChanged() }
                        }
                        it.answer("text/plain", asked.entries.sortedByDescending { e -> e.value.get() }.joinToString("\n") { (k, v) -> "$v $k" }.encodeToByteArray())
                    }
                    path.startsWith("/api/v1/bot-avatars/") -> it.answer("image/jpeg", made.getOrPut(path) { jpeg(path.hashCode(), avatar, avatar) })
                    path.startsWith("/api/app/files/pic-") -> it.answer("image/jpeg", made.getOrPut(path) { jpeg(path.hashCode(), wide, high) })
                    path.startsWith("/api/app/files/vid-") -> it.answer("video/mp4", File(media, if ("-a-" in path) "v2160.mp4" else if ("-b-" in path) "v1080.mp4" else "v720.mp4").readBytes())
                    path.startsWith("/api/app/files/aud-") -> it.answer("audio/mp4", File(media, "a.m4a").readBytes())
                    path == "/api/app/thread" && bot != null && bot.startsWith("mem-") && pictures > 0 && query["sideThreadId"] == null -> it.answer("application/json", chat(bot, pictures, mixed).encodeToByteArray())
                    else -> runBlocking { pass(client, it) }
                }
            }
        }
    }
    http.start()
    println("READY")
}

/** A chat of [count] pictures with words between them. */
private fun chat(bot: String, count: Int, mixed: Boolean): String {
    val now = Clock.System.now()
    val messages = (1..count * 2).map { n ->
        val at = now - (count * 2 - n + 1).minutes
        val block = if (n % 2 == 1) """{"kind":"text","text":"Show me picture $n, please, with **some** bold words and a list:\n\n- one\n- two"}"""
        else if (mixed && n % 6 == 2) """{"kind":"file","artifactId":"vid-${"abc"[n / 6 % 3]}-$bot-$n","name":"Clip $n.mp4","mimeType":"video/mp4","size":8000000}"""
        else if (mixed && n % 6 == 4) """{"kind":"file","artifactId":"aud-$bot-$n","name":"Voice $n.m4a","mimeType":"audio/mp4","size":700000}"""
        else """{"kind":"image","artifactId":"pic-$bot-$n","name":"Picture $n.jpg","mimeType":"image/jpeg"}"""
        """{"id":"$bot-m$n","threadId":"t-$bot","seq":$n,"role":"${if (n % 2 == 1) "user" else "bot"}","botId":"$bot","blocks":[$block],"createdAt":"$at"}"""
    }
    return """{"threadId":"t-$bot","botId":"$bot","cursor":${count * 2},"olderCursor":null,"messages":[${messages.joinToString(",")}],"run":null,"runs":[]}"""
}

/** A picture of coloured patches, which a JPEG of a photo's size holds. */
private fun jpeg(seed: Int, width: Int, height: Int): ByteArray {
    val random = Random(seed)
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply {
        fun color() = Color(random.nextInt(256), random.nextInt(256), random.nextInt(256))
        paint = GradientPaint(0f, 0f, color(), width.toFloat(), height.toFloat(), color())
        fillRect(0, 0, width, height)
        repeat(120) {
            color = color()
            fillOval(random.nextInt(width), random.nextInt(height), random.nextInt(width / 6 + 1), random.nextInt(height / 6 + 1))
        }
        dispose()
    }
    return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
}

private fun HttpExchange.answer(type: String, bytes: ByteArray) {
    requestBody.readBytes()
    responseHeaders.add(HttpHeaders.ContentType, type)
    sendResponseHeaders(200, bytes.size.toLong())
    responseBody.write(bytes)
}

private suspend fun pass(client: HttpClient, exchange: HttpExchange) {
    val body = exchange.requestBody.readBytes()
    client.prepareRequest("https://example.test${exchange.requestURI}") {
        method = HttpMethod.parse(exchange.requestMethod)
        for ((name, values) in exchange.requestHeaders) if (name.lowercase() !in NOT_PASSED) values.forEach { headers.append(name, it) }
        if (body.isNotEmpty()) {
            exchange.requestHeaders.getFirst(HttpHeaders.ContentType)?.let { contentType(ContentType.parse(it)) }
            setBody(body)
        }
    }.execute { answer ->
        answer.headers[HttpHeaders.ContentType]?.let { exchange.responseHeaders.add(HttpHeaders.ContentType, it) }
        exchange.sendResponseHeaders(answer.status.value, 0)
        val channel = answer.bodyAsChannel()
        val piece = ByteArray(16 * 1024)
        while (true) {
            val read = channel.readAvailable(piece)
            if (read < 0) break
            exchange.responseBody.write(piece, 0, read)
            exchange.responseBody.flush()
        }
    }
}

/** What the HTTP client writes by itself. */
private val NOT_PASSED = setOf("content-type", "content-length", "host", "connection", "accept-encoding", "transfer-encoding")
