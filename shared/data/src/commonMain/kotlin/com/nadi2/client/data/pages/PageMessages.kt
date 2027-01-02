package com.nadi2.client.data.pages

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** A heading of a page. [occurrence] tells headings with the same words apart, from 0. */
data class PageSection(val name: String, val occurrence: Int? = null)

/** Words the person selected in a page, and the heading they stand under. */
data class PagePassage(val text: String, val section: PageSection)

/**
 * What a shown page may ask of the app. A page is not trusted: [PageMessageReader] is the only
 * way to one of these, and checks every field.
 */
sealed interface PageMessage {
    /** Needs a tap or key press of the person's in the page, each of which allows one. */
    sealed interface Act : PageMessage

    /** The headings, to choose what a comment is about. Only ever shown. */
    data class Sections(val sections: List<PageSection>) : PageMessage

    /** Values the page keeps for its reader, such as ticks. */
    data class State(val values: JsonObject) : PageMessage

    /** A reading of one of its live sources, by the name the saved page gives it. */
    data class Source(val id: String) : PageMessage

    /** Asks for one of its boards, by the name the saved page gives it. Which board that is, only the server knows. */
    data class Records(val id: String, val source: String, val ask: RecordsAsk) : PageMessage

    /** A question for its bot. It waits for an answer to [id], also when it may not ask. */
    data class Ask(val id: String, val text: String) : Act

    data class Quote(val passage: PagePassage) : Act

    data class Comment(val passage: PagePassage) : Act

    /** A routine of its bot, by id. The page names nothing else of it. */
    data class RunRoutine(val id: String) : Act

    /** Words for the clipboard, which no page reads. */
    data class Copy(val id: String, val text: String) : Act

    data class OpenLink(val url: String) : Act

    /** Words to put in the message box, for the person to send. */
    data class Reply(val text: String) : Act
}

/** What a page wants of a board. */
sealed interface RecordsAsk {
    /** Its records, from the start or from where [cursor] says. */
    data class Read(val cursor: String?) : RecordsAsk

    /** One record added, changed, deleted or brought back, as the server takes it. */
    data class Change(val change: JsonObject) : RecordsAsk
}

/** A [message], and whether the person's tap or key press allows it. */
class HeardFromPage(val message: PageMessage, val allowed: Boolean)

/**
 * Reads the messages of one shown document. [pass] is known to the app's own frame around the page
 * and not to the page, so words that reach the app any other way are dropped.
 */
class PageMessageReader(private val pass: String) {
    private var lastGesture = 0L

    /** The person tapped or typed in the document, and a request for a board came with that. */
    private var used = false

    /** The message in [raw], or null for one that is not of the kinds a page may send, or is malformed. */
    fun read(raw: String): HeardFromPage? {
        if (raw.length > MAX_RAW || tooDeep(raw)) return null
        val data = runCatching { Nadi2Json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null
        if (pass.isEmpty() || data.text("pass") != pass) return null
        val message = messageOf(data) ?: return null
        // Each tap or key press has a number, and allows the one act that comes with it first.
        val gesture = (data["gesture"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
        val fresh = gesture != null && gesture > lastGesture
        if (message is PageMessage.Records) {
            // One tap can change several records, some of them later. So it opens the boards for as long as the document shows.
            if (fresh) used = true
            return HeardFromPage(message, used)
        }
        if (message !is PageMessage.Act) return HeardFromPage(message, allowed = true)
        if (fresh) lastGesture = gesture
        return HeardFromPage(message, fresh)
    }

    private fun messageOf(data: JsonObject): PageMessage? = when (data.text("type")) {
        "nadi2-page:sections" -> sections(data)?.let(PageMessage::Sections)
        "nadi2-page:state" -> state(data["values"])?.let(PageMessage::State)
        "nadi2-page:source-fetch" -> data.id()?.let(PageMessage::Source)
        "nadi2-page:list" -> records(data)
        "nadi2-page:ask" -> data.id()?.let { id -> data.text("text")?.trim()?.takeIf { it.length in 1..MAX_ASK }?.let { PageMessage.Ask(id, it) } }
        "nadi2-page:quote" -> passage(data)?.let(PageMessage::Quote)
        "nadi2-page:comment" -> passage(data)?.let(PageMessage::Comment)
        "nadi2-page:run-routine" -> data.text("id")?.takeIf(ROUTINE_ID::matches)?.let(PageMessage::RunRoutine)
        "nadi2-page:copy" -> data.id()?.let { id -> data.text("text")?.takeIf { it.length in 1..MAX_COPY }?.let { PageMessage.Copy(id, it) } }
        "nadi2-page:open-link" -> data.text("url")?.let(::pageLink)?.let(PageMessage::OpenLink)
        "nadi2-page:reply" -> data.text("text")?.let(::oneLine)?.takeIf { it.length in 1..MAX_REPLY }?.let(PageMessage::Reply)
        else -> null
    }

    private fun records(data: JsonObject): PageMessage.Records? {
        val id = data.id() ?: return null
        val source = data.text("source")?.takeIf { it.length in 1..MAX_ID } ?: return null
        val read = data["read"] as? JsonObject
        val ask = if (read != null) readOf(read) else (data["change"] as? JsonObject)?.takeIf(::isChange)?.let(RecordsAsk::Change)
        return ask?.let { PageMessage.Records(id, source, it) }
    }

    private fun readOf(read: JsonObject): RecordsAsk.Read? = when (read.keys) {
        emptySet<String>() -> RecordsAsk.Read(null)
        setOf("cursor") -> read.text("cursor")?.takeIf { it.length in 1..MAX_CURSOR }?.let(RecordsAsk::Read)
        else -> null
    }

    /** Whether [change] is one the server knows, with all it needs and nothing else. */
    private fun isChange(change: JsonObject): Boolean {
        val record = !change.text("recordId").isNullOrEmpty()
        val values = (change["values"] as? JsonObject)?.let { it.size <= MAX_VALUES && it.keys.all { key -> key.length <= MAX_VALUE_KEY } } == true
        return when (change.text("kind")) {
            "create" -> change.keys == setOf("kind", "clientNonce", "values") && change.text("clientNonce")?.length in NONCE && values
            "update" -> change.keys == setOf("kind", "recordId", "values") && record && values
            "delete", "restore" -> change.keys == setOf("kind", "recordId") && record
            else -> false
        }
    }

    private fun passage(data: JsonObject): PagePassage? {
        val text = data.text("text")?.takeIf { it.length <= MAX_PASSAGE }?.trim()?.ifEmpty { null } ?: return null
        val name = data.text("section")?.trim()?.takeIf { it.length in 1..MAX_SECTION } ?: return null
        return when (val occurrence = data["sectionOccurrence"]) {
            null, JsonNull -> PagePassage(text, PageSection(name))
            else -> occurrence.occurrence()?.let { PagePassage(text, PageSection(name, it)) }
        }
    }

    private fun sections(data: JsonObject): List<PageSection>? {
        val anchors = data["anchors"] as? JsonArray ?: return null
        return anchors.take(MAX_SECTIONS).mapNotNull { anchor ->
            val name = (anchor as? JsonObject)?.text("section")?.take(MAX_SECTION)?.let(::oneLine)?.ifEmpty { null }
            val occurrence = (anchor as? JsonObject)?.get("sectionOccurrence")?.occurrence()
            if (name == null || occurrence == null) null else PageSection(name, occurrence)
        }.distinct()
    }

    /** The values that can be kept; null when none can, or together they are more than one save holds. */
    private fun state(values: JsonElement?): JsonObject? {
        val all = values as? JsonObject ?: return null
        if (all.size > MAX_STATE_KEYS) return null
        val kept = JsonObject(all.filter { (key, value) -> key != "__proto__" && STATE_KEY.matches(key) && value.depth() <= MAX_STATE_DEPTH })
        return kept.takeIf { it.isNotEmpty() && it.toString().encodeToByteArray().size <= MAX_STATE_BYTES }
    }

    /** How many lists and objects lie in each other. A value of its own counts none. */
    private fun JsonElement.depth(): Int = when (this) {
        is JsonPrimitive -> 0
        is JsonArray -> 1 + (maxOfOrNull { it.depth() } ?: 0)
        is JsonObject -> 1 + (values.maxOfOrNull { it.depth() } ?: 0)
    }

    private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.id(): String? = text("id")?.takeIf { it.length in 1..MAX_ID }

    private fun JsonElement.occurrence(): Int? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 0 until MAX_SECTIONS }

    companion object {
        const val MAX_PASSAGE = 1_000
        const val MAX_SECTION = 200
        private const val MAX_SECTIONS = 80
        private const val MAX_ASK = 2_000
        private const val MAX_COPY = 20_000
        private const val MAX_REPLY = 300
        private const val MAX_ID = 64
        private const val MAX_LINK = 4_096
        private const val MAX_CURSOR = 200
        private const val MAX_VALUES = 60
        private const val MAX_VALUE_KEY = 80
        private val NONCE = 8..100
        private const val MAX_STATE_KEYS = 100
        private const val MAX_STATE_DEPTH = 6
        private const val MAX_STATE_BYTES = 64 * 1024

        /** No message a page may send is longer: saved values are the longest, escaped at worst. */
        private const val MAX_RAW = 512 * 1024

        /** A saved value lies in its message's own two objects. */
        private const val MAX_DEPTH = MAX_STATE_DEPTH + 4
        private val STATE_KEY = Regex("[A-Za-z0-9_.:-]{1,64}")
        private val ROUTINE_ID = Regex("[a-zA-Z0-9_-]{1,128}")
        private val SPACES = Regex("""\s+""")
        private val WEB_LINK = Regex("""https?://[^\s/?#\\]+([/?#]\S*)?""", RegexOption.IGNORE_CASE)
        private val MAIL_LINK = Regex("""mailto:\S+""", RegexOption.IGNORE_CASE)

        private fun oneLine(text: String): String = text.replace(SPACES, " ").trim()

        /** [url] when it is a web or mail address; nothing else leaves the page. */
        internal fun pageLink(url: String): String? =
            url.takeIf { it.length <= MAX_LINK && it.none { c -> c.isISOControl() } && (WEB_LINK.matches(it) || MAIL_LINK.matches(it)) }

        /** Whether lists and objects lie deeper in each other than any message needs. Found before parsing, which would recurse. */
        internal fun tooDeep(raw: String, most: Int = MAX_DEPTH): Boolean {
            var depth = 0
            var quoted = false
            var escaped = false
            for (c in raw) when {
                escaped -> escaped = false
                quoted -> if (c == '\\') escaped = true else if (c == '"') quoted = false
                c == '"' -> quoted = true
                c == '{' || c == '[' -> if (++depth > most) return true
                c == '}' || c == ']' -> depth--
            }
            return false
        }
    }
}

/** What the app says back to a page. Each names the page's own request and only what it asked for. */
object PageAnswers {
    private const val MAX_ANSWER = 20_000
    private const val MAX_READING_BYTES = 256 * 1024
    private const val MAX_PROBLEM = 500

    /** As the web app tells a message for people from one for its makers. */
    private val TECHNICAL = listOf(
        Regex("""\[(body|query|params|headers)(\.[^\]]*)?\]"""),
        Regex("""\w+Exception\b|^\w*Error:"""),
        Regex("""\(at \S+:\d+|\bat \S+ \(\S+:\d+(:\d+)?\)|\.(swift|kt|java|mm?|[cm]?[jt]sx?):\d+"""),
        Regex("""^\s*[\[{]"""),
        Regex("""^rpc \S+ failed|\(\d{3}\)|\bstatus( code)? \d{3}\b""", RegexOption.IGNORE_CASE),
        Regex("""\bE(CONN[A-Z]+|TIMEDOUT|NOTFOUND|AI_AGAIN|PIPE|HOSTUNREACH|NETUNREACH)\b"""),
        Regex("""^[A-Z][A-Z0-9]*(_[A-Z0-9]+)+$"""),
        Regex("""\d+ bytes\b"""),
        Regex("unexpected token|is not a function|cannot read propert|undefined is not|null is not an object|json parse error", RegexOption.IGNORE_CASE),
        Regex("""^input validation failed\b""", RegexOption.IGNORE_CASE),
    )
    private val INSTANT = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?(Z|[+-]\d{2}:\d{2})""")

    /** Has the page read its boards again. */
    val recordsChanged: JsonObject = JsonObject(mapOf("type" to JsonPrimitive("nadi2-page:lists-changed")))

    fun copied(id: String, ok: Boolean): JsonObject = answer("copied", id, ok)

    /** The bot's answer to a question; null when there is none to give. */
    fun asked(id: String, text: String?): JsonObject =
        if (text == null) answer("answer", id, false) else JsonObject(answer("answer", id, true) + ("text" to JsonPrimitive(text.take(MAX_ANSWER))))

    fun source(id: String, reading: SourceReading): JsonObject = when {
        reading is SourceReading.Value && reading.value.toString().encodeToByteArray().size > MAX_READING_BYTES -> source(id, SourceReading.Problem(SourceProblem.TOO_LARGE))
        reading is SourceReading.Value -> JsonObject(
            answer("source", id, true) + ("value" to reading.value) + listOfNotNull(reading.asOf?.takeIf(INSTANT::matches)?.let { "asOf" to JsonPrimitive(it) }),
        )
        else -> JsonObject(answer("source", id, false) + ("error" to JsonPrimitive((reading as SourceReading.Problem).why.code)))
    }

    fun records(id: String, result: JsonObject): JsonObject = JsonObject(answer("list-answer", id, true) + ("result" to result))

    /** Why a board was not read or changed; [error] is null where the app refused it. The page has words of its own for `failed`. */
    fun recordsFailed(id: String, error: Nadi2Error? = null): JsonObject =
        JsonObject(answer("list-answer", id, false) + ("error" to JsonPrimitive(error?.forPeople()?.take(MAX_PROBLEM) ?: "failed")))

    /** What the server wrote for a person to read; null for a lost connection and for anything technical. */
    private fun Nadi2Error.forPeople(): String? {
        if (this is Nadi2Error.Network || this is Nadi2Error.Unexpected) return null
        val status = (this as? Nadi2Error.Http)?.status
        // A bare status, or a proxy that speaks for a server that is down.
        if (status != null && (status in 502..504 || message.equals(HttpStatusCode.fromValue(status).description, ignoreCase = true))) return null
        return message.trim().takeIf { said -> said.isNotEmpty() && TECHNICAL.none { it.containsMatchIn(said) } }
    }

    private fun answer(kind: String, id: String, ok: Boolean) =
        JsonObject(mapOf("type" to JsonPrimitive("nadi2-page:$kind"), "id" to JsonPrimitive(id), "ok" to JsonPrimitive(ok)))
}

/** Why a live source has no reading. The page gets [code] and nothing more. */
enum class SourceProblem(val code: String) {
    NOT_CONNECTED("not_connected"),
    FORBIDDEN("forbidden"),
    TOO_LARGE("too_large"),
    RATE_LIMITED("rate_limited"),
    FAILED("failed"),
    ;

    /** Trying again does not help; only the person can. */
    val final: Boolean get() = this == NOT_CONNECTED || this == FORBIDDEN

    companion object {
        /** From the code of the server's error, `PAGE_SOURCE_FORBIDDEN`. */
        fun of(code: String?): SourceProblem = entries.firstOrNull { "PAGE_SOURCE_${it.name}" == code } ?: FAILED
    }
}

sealed interface SourceReading {
    data class Value(val value: JsonElement, val asOf: String?) : SourceReading

    data class Problem(val why: SourceProblem) : SourceReading
}
