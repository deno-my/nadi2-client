package com.nadi2.client.data.appcards

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PageMessageReader
import kotlin.math.ceil
import kotlin.math.max
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** A message of a card. [gesture] numbers the person's tap or key press it came right after; null without one. */
class HeardFromCard internal constructor(val message: JsonObject, val gesture: Long?)

/**
 * Reads what one shown card says. [pass] is known to the app's own frame around the card and not
 * to the card, so words that reach the app any other way are dropped.
 */
class AppCardReader(private val pass: String) {
    /** The message in [raw]; null for one that is too long, malformed or not of the protocol. */
    fun read(raw: String): HeardFromCard? {
        if (raw.length > MAX_MESSAGE + ENVELOPE || PageMessageReader.tooDeep(raw, MAX_DEPTH)) return null
        val data = runCatching { Nadi2Json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null
        if (pass.isEmpty() || data.text("pass") != pass || data.text("type") != "nadi2-card:view") return null
        val message = data["message"] as? JsonObject ?: return null
        if (message.text("jsonrpc") != "2.0") return null
        return HeardFromCard(message, (data["gesture"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull)
    }

    companion object {
        /** The longest message a card may send, in characters. */
        const val MAX_MESSAGE = 64_000

        /** The room for what the app's own frame puts around it. */
        private const val ENVELOPE = 500
        private const val MAX_DEPTH = 64
    }
}

/** What a card may ask the app for. What is null is not offered to it, and is refused. */
class AppCardActions(
    /** Opens a link the way the chat's own links open. */
    val openLink: (url: String) -> Unit,
    /** Puts words in the message box, where the person can send them. */
    val offerWords: ((text: String) -> Unit)? = null,
    /** Runs a tool of the card's own app through the server, which decides what a card may run. */
    val callTool: (suspend (name: String, arguments: JsonObject) -> Nadi2Result<JsonObject>)? = null,
)

/**
 * The app's side of one shown card, in the MCP Apps protocol: it answers the card, and tells it
 * what the tool was asked and what came of it once the card says it is ready. A link or words for
 * the message box need a tap or a key press on the card, and each allows one of them.
 */
class AppCardHost(
    private val input: JsonObject,
    private var result: JsonObject,
    /** The theme, the language and the room the card has. */
    private var context: JsonObject,
    /** The tool's own description, when the card was stored with it. */
    private val toolInfo: JsonObject?,
    private val domains: AppCardDomains,
    private val actions: AppCardActions,
    private val scope: CoroutineScope,
    private val now: () -> Instant = Clock.System::now,
    /** The card asked how to start, so it works. */
    private val onStarted: () -> Unit = {},
    /** The height the card says its content has. */
    private val onHeight: (Double) -> Unit = {},
    private val send: (JsonObject) -> Unit,
) {
    private var toldContext: JsonObject? = null
    private var ready = false
    private var closed = false
    private var lastGesture = 0L
    private val offered = ArrayDeque<Instant>()

    fun receive(heard: HeardFromCard) {
        if (closed) return
        val method = (heard.message["method"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return
        val params = heard.message["params"] as? JsonObject
        val id = heard.message["id"]
        when {
            id == null -> told(method, params)
            id is JsonPrimitive && (id.isString || id.doubleOrNull != null) -> asked(id, method, params, heard.gesture)
        }
    }

    /** Tells a running card what changed around it, such as the theme. */
    fun updateContext(changed: JsonObject) {
        if (changed.all { (key, value) -> context[key] == value }) return
        context = JsonObject(context + changed)
        if (ready) notify("ui/notifications/host-context-changed", changed)
    }

    /** What came of the tool changed since, such as its work being done. */
    fun updateResult(next: JsonObject) {
        if (next == result) return
        result = next
        if (ready) notify("ui/notifications/tool-result", next)
    }

    /** Tells the card that it goes. Nothing it says after is heard. */
    fun close() {
        if (closed) return
        if (ready) send(message("id" to JsonPrimitive("nadi2-teardown"), "method" to JsonPrimitive("ui/resource-teardown"), "params" to EMPTY))
        closed = true
    }

    private fun asked(id: JsonPrimitive, method: String, params: JsonObject?, gesture: Long?) {
        when (method) {
            "ui/initialize" -> {
                toldContext = context
                onStarted()
                reply(id, start())
            }
            "ping" -> reply(id, EMPTY)
            "ui/request-display-mode" -> reply(id, JsonObject(mapOf("mode" to JsonPrimitive("inline"))))
            "ui/open-link" -> {
                val url = params?.text("url")?.let(PageMessageReader::pageLink)
                when {
                    url == null -> refuse(id, DENIED, "Invalid URL")
                    !allowed(gesture) -> refuse(id, DENIED, "Link opening denied")
                    else -> {
                        actions.openLink(url)
                        reply(id, EMPTY)
                    }
                }
            }
            "ui/message" -> {
                val words = cardWords(params)
                val offer = actions.offerWords
                when {
                    offer == null -> refuse(id, METHOD_NOT_FOUND, "Method not found")
                    words == null -> refuse(id, DENIED, "Invalid message format")
                    !allowed(gesture) -> refuse(id, DENIED, "Message sending denied")
                    !roomForWords() -> refuse(id, DENIED, "Too many messages")
                    else -> {
                        offer(words)
                        reply(id, EMPTY)
                    }
                }
            }
            "tools/call" -> {
                val name = params?.text("name")?.takeIf { it.length in 1..MAX_NAME }
                val given = params?.get("arguments")
                val arguments = if (given == null) EMPTY else given as? JsonObject
                val call = actions.callTool
                if (call == null || name == null || arguments == null) return refuse(id, METHOD_NOT_FOUND, "Method not found")
                scope.launch {
                    when (val answer = call(name, arguments)) {
                        is Nadi2Result.Success -> reply(id, answer.value)
                        is Nadi2Result.Failure -> refuse(id, DENIED, answer.error.message)
                    }
                }
            }
            // Reading its app's files, adding to what the bot knows, asking a model and anything newer.
            else -> refuse(id, METHOD_NOT_FOUND, "Method not found")
        }
    }

    private fun told(method: String, params: JsonObject?) {
        when (method) {
            "ui/notifications/initialized" -> {
                if (ready || toldContext == null) return
                ready = true
                notify("ui/notifications/tool-input", JsonObject(mapOf("arguments" to input)))
                notify("ui/notifications/tool-result", result)
                if (toldContext != context) notify("ui/notifications/host-context-changed", context)
            }
            "ui/notifications/size-changed" -> {
                val height = (params?.get("height") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                if (height != null && height.isFinite() && height >= 0) onHeight(height)
            }
        }
    }

    private fun start(): JsonObject = JsonObject(
        mapOf(
            "protocolVersion" to JsonPrimitive(PROTOCOL),
            "hostInfo" to JsonObject(mapOf("name" to JsonPrimitive("Nadi Bot"), "version" to JsonPrimitive("1.0.0"))),
            "hostCapabilities" to JsonObject(
                buildMap {
                    put("openLinks", EMPTY)
                    if (actions.offerWords != null) {
                        put("message", JsonObject(mapOf("text" to EMPTY)))
                        // Says that such a message only fills the message box, which apps ask before they offer one.
                        put("experimental", JsonObject(mapOf("openai/message" to EMPTY)))
                    }
                    if (actions.callTool != null) put("serverTools", EMPTY)
                    put("sandbox", JsonObject(mapOf("csp" to domains.granted)))
                },
            ),
            "hostContext" to if (toolInfo == null) context else JsonObject(context + ("toolInfo" to toolInfo)),
        ),
    )

    private fun allowed(gesture: Long?): Boolean {
        if (gesture == null || gesture <= lastGesture) return false
        lastGesture = gesture
        return true
    }

    private fun roomForWords(): Boolean {
        val at = now()
        while (offered.isNotEmpty() && at - offered.first() > 1.minutes) offered.removeFirst()
        if (offered.size >= WORDS_PER_MINUTE) return false
        offered += at
        return true
    }

    private fun reply(id: JsonPrimitive, result: JsonObject) = say(message("id" to id, "result" to result))

    private fun refuse(id: JsonPrimitive, code: Int, why: String) =
        say(message("id" to id, "error" to JsonObject(mapOf("code" to JsonPrimitive(code), "message" to JsonPrimitive(why)))))

    private fun notify(method: String, params: JsonObject) = say(message("method" to JsonPrimitive(method), "params" to params))

    /** A tool's answer can come after the card has gone. */
    private fun say(message: JsonObject) {
        if (!closed) send(message)
    }

    private fun message(vararg fields: Pair<String, JsonElement>) = JsonObject(mapOf<String, JsonElement>("jsonrpc" to JsonPrimitive("2.0")) + fields)

    companion object {
        const val PROTOCOL = "2026-01-26"
        private const val DENIED = -32000
        private const val METHOD_NOT_FOUND = -32601
        private const val MAX_NAME = 200
        private const val MAX_WORDS = 2_000
        private const val WORDS_PER_MINUTE = 10
        private val EMPTY = JsonObject(emptyMap())
        private val SPACES = Regex("\\s+")

        /** The words a card asks to put in the message box, on one line. */
        private fun cardWords(params: JsonObject?): String? {
            if (params?.text("role") != "user") return null
            val content = params["content"]
            val blocks = content as? JsonArray ?: listOfNotNull(content)
            return blocks.mapNotNull { block -> (block as? JsonObject)?.takeIf { it.text("type") == "text" }?.text("text") }
                .joinToString(" ").replace(SPACES, " ").trim().takeIf { it.length in 1..MAX_WORDS }
        }
    }
}

/** The room a card gets for content [height] high: never so little that it cannot be found, and at most [most], within which it scrolls. */
fun appCardHeight(height: Double, least: Int, most: Int): Int = max(least, ceil(height.coerceAtMost(most.toDouble())).toInt())

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
