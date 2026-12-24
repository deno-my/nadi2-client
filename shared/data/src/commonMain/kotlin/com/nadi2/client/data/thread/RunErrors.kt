package com.nadi2.client.data.thread

import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The one thing that fixes a failed reply. */
enum class RunErrorRecovery {
    /** Connect a model, or fix the connection of one. */
    CONNECTION,

    /** Pick another model. */
    MODEL,

    /** Add credit, as too little is left to start a computer. */
    CREDIT,

    /** Take the plan again. */
    SUBSCRIPTION,
}

enum class RunErrorKind { KEY, CREDIT, SPENDING, RATE, AUTH, ACCESS, MODEL, CONTEXT, OUTPUT }

enum class RunErrorPeriod { NONE, DAILY, WEEKLY, MONTHLY }

/** Whose limit or refusal it was, as far as the error says. */
enum class RunErrorProvider { OPENROUTER, OPENAI, ANTHROPIC, OTHER }

/** What became of the models a bot falls back on. */
enum class RunErrorBackups { FAILED, NOT_USABLE, SOME_FAILED }

/** What a failed reply says happened, as the server words it. The app shows each in its own language. */
enum class RunErrorSummary(internal val text: String) {
    REQUEST_LIMIT("This connection's request limit is too small. Choose another model."),
    IMAGES_UNKNOWN("Image input is not configured for this model."),
    IMAGES_UNREADABLE("This model cannot read images. Choose a model that supports images."),
    IMAGE_LIMIT("This model's image limit is {value}. Send fewer images or choose another model."),
    NO_MODEL("Connect a model in Settings before running bots."),
    SIGN_IN_EXPIRED("The sign-in token expired or was revoked. Connect that model provider again."),
    CREDITS_NOT_CHOSEN("Connect your own API key in Models or choose Nadi Bot credits in Billing."),
    CREDITS_EXHAUSTED("Not enough model credits. Add credits in Billing or connect your own API key."),
    UNPRICED("This model has no reliable price. Connect your own API key to use it."),
    NOT_ON_CREDITS("This model isn't offered on Nadi Bot credits. Choose another model in Settings › Models."),
    DROPPED_FROM_CREDITS("That model isn't available on Nadi Bot credits anymore. Pick another model or connect your own key."),
    MODEL_NOT_CONNECTED("{value} isn't connected. Connect it in Settings or pick another model."),
    PINNED_NOT_CONNECTED("That model isn't connected. Connect it in Settings or pick another model."),
    KEY_REJECTED("Your {value} key was rejected. Fix the connection in Settings or pick another model."),
    PROVIDER_ERROR("The model provider returned an error."),
    RATE_LIMITED("{provider} is rate limiting requests. Try again shortly."),
    API_KEY_REJECTED("{provider} rejected the API key. Check your connection settings."),
    CANNOT_RUN_MODEL("{provider} can't run this model."),
    ACCESS_DENIED("{provider} denied access to this model."),
    UNUSABLE_RESPONSE("The model returned an unusable response. Try again."),
    OUTPUT_CUT("The model hit its output limit before finishing its reply."),
    CONTEXT_TOO_SMALL("This model's context window is too small. Choose another model."),
    REQUEST_TOO_LARGE("This request is too large for the model. Send less content or choose a model with a larger context window."),
    PROVIDER_REQUEST_TOO_LARGE("The model provider rejected the request as too large. Send less content or choose another model."),
    CONVERSATION_TOO_LONG("This conversation is too long for the model. Retrying won't help. Start a new chat or shorten your message."),
    TOOL_RESULT_TOO_LARGE("This server's tool result does not fit the model. Turn off Keep tool results whole for that server, or choose another model."),
    ENDPOINT_PAUSED("The model endpoint is paused. Resume it with your provider or choose another model."),
    TOO_SLOW("{provider} took too long to respond. Try again."),
    UNREACHABLE("{provider} couldn't be reached. Check that it's running."),
    OVERLOADED("{provider} is overloaded right now. Try again in a moment."),
    KEY_LIMIT("{provider} key hit its {period}limit."),
    CREDIT_LIMIT("{provider} reached its {period}credit limit."),
    SPENDING_LIMIT("{provider} reached its {period}spending limit."),
    PLAN_ENDED("Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."),
    COMPUTER_CREDIT("Not enough credit to start the computer. You have {value}. Starting a computer needs at least {second}."),
    COMPUTER_UNAVAILABLE("Bot computer isn't available right now. Please try again in a few minutes."),
    SOMETHING_WRONG("Something went wrong. Try again."),

    /** The server's own advice, which stays in its words: [RunError.details]. */
    AS_SAID(""),
}

/** What went wrong with a reply, read from the error the server saved, and what would fix it. */
data class RunError(
    val summary: RunErrorSummary,
    /** The provider's or server's own words, for Details. */
    val details: String,
    val recovery: RunErrorRecovery? = null,
    val kind: RunErrorKind? = null,
    val provider: RunErrorProvider = RunErrorProvider.OTHER,
    val period: RunErrorPeriod = RunErrorPeriod.NONE,
    /** The model, connection, number or amounts [summary] names. */
    val values: List<String> = emptyList(),
    /** When the limit ends. */
    val resetAt: Instant? = null,
    /** The same model may work on another try, even when something else would fix it too. */
    val retryMayHelp: Boolean = false,
    val backups: RunErrorBackups? = null,
) {
    /** With a fix to offer, trying again would only fail the same way. */
    val offersRetry: Boolean get() = recovery == null || retryMayHelp
}

/** Reads the [text] a failed run saved: which kind of failure it is, and the one thing that fixes it. */
fun runErrorOf(text: String, now: Instant = Clock.System.now()): RunError {
    val trimmed = text.trim()
    val app = trimmed.replace("Nadi2 credits", "Nadi Bot credits") // Older runs stored the product's former name.
    APP_ERRORS[app]?.let { (summary, recovery, kind) -> return RunError(summary, text, recovery, kind) }
    if (trimmed in OWN_WORDS) return RunError(RunErrorSummary.AS_SAID, text, kind = if (trimmed in OUTPUT_WORDS) RunErrorKind.OUTPUT else null)
    IMAGE_LIMIT.matchEntire(trimmed)?.let {
        return RunError(RunErrorSummary.IMAGE_LIMIT, text, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT, values = listOf(it.groupValues[1]))
    }
    NOT_CONNECTED.matchEntire(trimmed)?.let {
        return RunError(RunErrorSummary.MODEL_NOT_CONNECTED, text, RunErrorRecovery.CONNECTION, values = listOf(it.groupValues[1]))
    }
    COMPUTER_CREDIT.matchEntire(trimmed)?.let {
        return RunError(RunErrorSummary.COMPUTER_CREDIT, text, RunErrorRecovery.CREDIT, values = it.groupValues.drop(1))
    }
    connectionFailure(trimmed)?.let { (connection, error) ->
        val inner = runErrorOf(error, now)
        return if (inner.kind == RunErrorKind.AUTH) inner.copy(summary = RunErrorSummary.KEY_REJECTED, values = listOf(connection)) else inner
    }
    backupFailure(trimmed)?.let { (primary, backups, lines) ->
        return runErrorOf(primary, now).copy(backups = backups, details = (listOf(primary) + lines).joinToString("\n"))
    }
    if (MALFORMED_KEY.matches(trimmed)) return RunError(RunErrorSummary.API_KEY_REJECTED, text, RunErrorRecovery.CONNECTION, RunErrorKind.AUTH)
    return providerErrorOf(trimmed, text, now)
}

private fun providerErrorOf(trimmed: String, text: String, now: Instant): RunError {
    val parsed = readProviderError(trimmed)
    val (record, payload, message, status) = parsed
    requestLimitOf(parsed)?.let { return RunError(it, text, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT) }

    val malformedCall = isMalformedCall(message) || isMalformedCall(trimmed)
    val filtered = payload.text("code") == "data_inspection_failed"
    // Output errors can quote generated text that mentions a timeout or a quota.
    if (trimmed == "The model hit its output limit before writing a response." || UNUSABLE_OUTPUT.containsMatchIn(trimmed) ||
        UNUSABLE_OUTPUT.containsMatchIn(message) || malformedCall || filtered
    ) {
        val mayHelp = (malformedCall || GARBLED_OUTPUT.containsMatchIn(message)) && !filtered && !OUTPUT_LIMIT_REACHED.containsMatchIn(message)
        return RunError(RunErrorSummary.UNUSABLE_RESPONSE, text, RunErrorRecovery.MODEL, RunErrorKind.OUTPUT, retryMayHelp = mayHelp)
    }

    val metadata = payload["metadata"].orNull() ?: record["metadata"]
    val meta = metadata as? JsonObject ?: JsonObject(emptyMap())
    val signals = (listOf(message, meta.toString(), payload["details"]?.toString().orEmpty()) + listOf("type", "code", "status", "param").mapNotNull { payload.scalar(it) }).joinToString(" ")
    val provider = when {
        OPENROUTER.containsMatchIn(signals) -> RunErrorProvider.OPENROUTER
        OPENAI.containsMatchIn(signals) -> RunErrorProvider.OPENAI
        ANTHROPIC.containsMatchIn(signals) -> RunErrorProvider.ANTHROPIC
        else -> RunErrorProvider.OTHER
    }
    fun error(summary: RunErrorSummary, recovery: RunErrorRecovery? = null, kind: RunErrorKind? = null, retryMayHelp: Boolean = false) =
        RunError(summary, text, recovery, kind, provider, retryMayHelp = retryMayHelp)

    val serverFault = status != null && status >= 500
    // A 429 that ends hours from now is a quota to wait out, not a short rate window.
    val quotaResetAt = if (status == 429) rateLimitResetAt(trimmed, now)?.takeIf { it - now > 1.hours } else null
    return when {
        status == 409 && PAUSED.containsMatchIn(message) -> error(RunErrorSummary.ENDPOINT_PAUSED, RunErrorRecovery.MODEL, RunErrorKind.MODEL)
        quotaResetAt == null && (status == 429 || RATE_LIMIT.containsMatchIn(signals)) &&
            // Per-minute limits link to billing as a way to raise them.
            (!MONEY.containsMatchIn(signals) || PER_MINUTE.containsMatchIn(signals)) -> error(RunErrorSummary.RATE_LIMITED, kind = RunErrorKind.RATE)
        status == 402 || quotaResetAt != null || USAGE_LIMIT.containsMatchIn(signals) -> usageLimit(message, signals, payload, meta, now).let { (kind, period, resetAt) ->
            // A capped key is fixed by connecting another; an account out of money is not, but another model keeps the person going.
            RunError(
                when (kind) {
                    RunErrorKind.KEY -> RunErrorSummary.KEY_LIMIT
                    RunErrorKind.CREDIT -> RunErrorSummary.CREDIT_LIMIT
                    else -> RunErrorSummary.SPENDING_LIMIT
                },
                text, if (kind == RunErrorKind.KEY) RunErrorRecovery.CONNECTION else RunErrorRecovery.MODEL, kind, provider, period, resetAt = resetAt ?: quotaResetAt,
            )
        }
        OUTPUT_PARAM.matches(payload.text("param").orEmpty()) -> error(RunErrorSummary.CONTEXT_TOO_SMALL, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT)
        CONTEXT_OVERFLOW.containsMatchIn(signals) -> error(RunErrorSummary.CONVERSATION_TOO_LONG, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT)
        status == 429 -> error(RunErrorSummary.RATE_LIMITED, kind = RunErrorKind.RATE)
        status == 401 || (!serverFault && PERSONAL_TOKEN.containsMatchIn(signals)) ||
            ((status == 403 || BAD_KEY.containsMatchIn(signals)) && AUTH_WORDS.containsMatchIn(signals)) ->
            error(RunErrorSummary.API_KEY_REJECTED, RunErrorRecovery.CONNECTION, RunErrorKind.AUTH)
        // The key works, but the provider refuses this model to the account or plan.
        status == 403 || payload.text("code") == "model_terms_required" || (status == 400 && NOT_INCLUDED.containsMatchIn(message)) || (!serverFault && TRAINS_ON_DATA.containsMatchIn(message)) ->
            error(RunErrorSummary.ACCESS_DENIED, RunErrorRecovery.MODEL, RunErrorKind.ACCESS)
        status == 404 || status == 410 || payload.text("param") == "model" || MODEL_NOT_FOUND.containsMatchIn(signals) || (!serverFault && MODEL_UNAVAILABLE.containsMatchIn(message)) ->
            error(RunErrorSummary.CANNOT_RUN_MODEL, RunErrorRecovery.MODEL, RunErrorKind.MODEL)
        status == 502 || status == 503 || status == 529 || (status == null && DRAINING.containsMatchIn(signals)) || OVERLOADED.containsMatchIn(signals) ->
            error(RunErrorSummary.OVERLOADED, RunErrorRecovery.MODEL, retryMayHelp = true)
        // The provider's kit reports a refused or unknown host as a bare "Connection error.".
        CONNECTION_ERROR.matches(message.trim()) || UNREACHABLE.containsMatchIn(signals) || (status == null && CONNECT_TIMEOUT.containsMatchIn(signals)) -> error(RunErrorSummary.UNREACHABLE)
        status == 408 || status == 504 || TIMED_OUT.containsMatchIn(signals) -> error(RunErrorSummary.TOO_SLOW)
        // The organization caps the thinking effort below the one chosen for this model.
        status == 400 && payload.text("type") == "invalid_request_error" && EFFORT.containsMatchIn(message) -> error(RunErrorSummary.PROVIDER_ERROR, RunErrorRecovery.MODEL)
        // A gateway's named upstream refused it; another model avoids that upstream.
        status == 400 && message == "Provider returned error" && !meta.text("provider_name").isNullOrBlank() -> error(RunErrorSummary.PROVIDER_ERROR, RunErrorRecovery.MODEL)
        OUTPUT_LIMIT_REACHED.containsMatchIn(message) -> error(RunErrorSummary.UNUSABLE_RESPONSE, RunErrorRecovery.MODEL, RunErrorKind.OUTPUT)
        else -> error(RunErrorSummary.PROVIDER_ERROR)
    }
}

private fun usageLimit(message: String, signals: String, payload: JsonObject, metadata: JsonObject, now: Instant): Triple<RunErrorKind, RunErrorPeriod, Instant?> {
    val named = LIMIT_PERIOD.find(message)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        ?: (payload.text("limit") ?: metadata.text("limit").takeIf { payload["limit"].orNull() == null })?.takeIf { PERIOD.matches(it) }
    val period = when (named?.lowercase()) {
        "daily", "day" -> RunErrorPeriod.DAILY
        "weekly" -> RunErrorPeriod.WEEKLY
        "monthly" -> RunErrorPeriod.MONTHLY
        else -> RunErrorPeriod.NONE
    }
    // Some gateways name the limit that tripped.
    val source = metadata.text("limit_source").orEmpty()
    val kind = when {
        if (source.isNotEmpty()) "key_limit" in source else KEY_LIMIT.containsMatchIn(signals) -> RunErrorKind.KEY
        CREDIT_WORDS.containsMatchIn(signals) -> RunErrorKind.CREDIT
        else -> RunErrorKind.SPENDING
    }
    val reset = RESETS.find(message)?.groupValues?.get(1)
        ?: (metadata["reset_at"].orNull() ?: metadata["reset"].orNull() ?: payload["reset_at"].orNull() ?: payload["reset"].orNull())?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    val resetAt = reset?.takeIf { RESET_DATE.matches(it) }?.let { if ('T' in it) Instant.parseOrNull(it) else runCatching { LocalDate.parse(it).atStartOfDayIn(TimeZone.UTC) }.getOrNull() }
    return Triple(kind, period, resetAt?.takeIf { it > now })
}

/** A provider's error taken apart: its JSON, the part that says what went wrong, the message in it, and the HTTP status. */
private data class ProviderError(val record: JsonObject, val payload: JsonObject, val message: String, val status: Int?)

private fun readProviderError(trimmed: String): ProviderError {
    val prefix = STATUS_PREFIX.find(trimmed)
    val body = trimmed.drop(prefix?.value?.length ?: 0)
    val record = parse(body)
    val error = record["error"] as? JsonObject ?: JsonObject(emptyMap())
    var payload = if (error.isNotEmpty()) error else record
    // Some gateways pass the provider's own error on as JSON in a text.
    (payload.text("message")?.let(::parse)?.get("error") as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { payload = it }
    val status = (listOfNotNull(prefix?.groupValues?.get(1), prefix?.groupValues?.get(2)) + listOfNotNull(record.scalar("status"), record.scalar("code"), error.scalar("status"), payload.scalar("status"), payload.scalar("code"), payload.scalar("httpCode")))
        .firstNotNullOfOrNull { value -> value.trim().toDoubleOrNull()?.takeIf { it in 100.0..599.0 && it % 1.0 == 0.0 }?.toInt() }
        ?: if (trimmed.startsWith("AccessDeniedException")) 403 else null
    return ProviderError(record, payload, payload.text("message") ?: body, status)
}

/** The request itself was too large, for the provider, the model's context or its output. */
private fun requestLimitOf(error: ProviderError): RunErrorSummary? {
    val (record, payload, message, status) = error
    if (status == 413) return RunErrorSummary.PROVIDER_REQUEST_TOO_LARGE
    if (status != null && status != 400 && status != 422) return null
    val metadata = (payload["metadata"].orNull() ?: record["metadata"]) as? JsonObject
    val upstream = metadata?.get("raw") as? JsonObject
    val parts = listOfNotNull(payload, upstream, upstream?.get("error") as? JsonObject)
    if (parts.any { OUTPUT_PARAM.matches(it.text("param").orEmpty()) }) return RunErrorSummary.CONTEXT_TOO_SMALL
    val codes = parts.flatMap { listOfNotNull(it.text("code"), it.text("type")) }
    if (codes.any { SIZE_REFUSED.matches(it) }) return RunErrorSummary.CONVERSATION_TOO_LONG
    val messages = listOf(message) + listOfNotNull(metadata?.text("raw")) + parts.mapNotNull { it.text("message") }
    if (messages.any { MALFORMED_CALL.containsMatchIn(it) } || (codes + messages).any { RATE_LIMIT.containsMatchIn(it) || QUOTA.containsMatchIn(it) }) return null
    val pattern = if (status == null) PROMPT_TOO_LONG else CONTEXT_OVERFLOW
    return RunErrorSummary.CONVERSATION_TOO_LONG.takeIf { messages.any { pattern.containsMatchIn(it) } }
}

/** The provider refused the model's own half-written tool call, so nothing reached the app. */
private fun isMalformedCall(text: String): Boolean {
    val body = text.trim().replaceFirst(ERROR_PREFIX, "")
    if (MALFORMED_CALL.containsMatchIn(body)) return true
    val record = parse(body)
    val message = (record["error"] as? JsonObject)?.get("message") ?: record["message"]
    return ((message as? JsonPrimitive)?.takeIf { it.isString }?.content)?.let { MALFORMED_CALL.containsMatchIn(it) } == true
}

/** When a rate limit ends, from the headers gateways copy into an error. */
private fun rateLimitResetAt(text: String, now: Instant): Instant? {
    val epoch = RESET_EPOCH.find(text)?.groupValues?.get(1)
    val at = if (epoch != null) {
        Instant.fromEpochMilliseconds(epoch.toLong() * if (epoch.length > 10) 1 else 1000)
    } else {
        RESET_DELAY.find(text)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it < 1_000_000_000_000 }?.let { now + it.seconds }
    }
    return at?.takeIf { it > now }
}

/** A failure on a connection of the person's own, with the name it goes by. */
private fun connectionFailure(text: String): Pair<String, String>? {
    val record = parse(text)
    if (record.scalar("modelConnectionVersion") != "1") return null
    val name = record.text("connection")?.trim()?.ifEmpty { null } ?: return null
    return record.text("error")?.let { name to it }
}

/** A failure after the backup models were tried too: the first error, what became of the backups, and a line for each. */
private fun backupFailure(text: String): Triple<String, RunErrorBackups, List<String>>? {
    val record = parse(text)
    if (record.scalar("modelFallbackVersion") != "1") return null
    val primary = record.text("primaryError") ?: return null
    val backups = (record["backups"] as? JsonArray)?.map { it as? JsonObject ?: return null }?.ifEmpty { null } ?: return null
    val states = backups.map { it.text("status") }
    if (states.any { it != "failed" && it != "skipped" }) return null
    val lines = backups.map { "${it.text("provider") ?: return null} ${it.text("modelId") ?: return null}: ${it.text("reason") ?: return null}" }
    val outcome = when {
        "failed" !in states -> RunErrorBackups.NOT_USABLE
        "skipped" in states -> RunErrorBackups.SOME_FAILED
        else -> RunErrorBackups.FAILED
    }
    return Triple(primary, outcome, lines)
}

private fun JsonElement?.orNull(): JsonElement? = this?.takeUnless { it is JsonPrimitive && !it.isString && it.contentOrNull == null }
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.scalar(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeUnless { it == "true" || it == "false" }

/** The JSON object [text] is, or an empty one. Text nested deep enough to exhaust the stack is not read. */
private fun parse(text: String): JsonObject {
    val start = text.trimStart()
    if (!start.startsWith("{")) return JsonObject(emptyMap())
    var depth = 0
    var quoted = false
    var escaped = false
    for (c in start) {
        when {
            escaped -> escaped = false
            quoted && c == '\\' -> escaped = true
            c == '"' -> quoted = !quoted
            quoted -> Unit
            c == '{' || c == '[' -> if (++depth > 100) return JsonObject(emptyMap())
            c == '}' || c == ']' -> depth--
        }
    }
    return runCatching { Json.parseToJsonElement(start) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
}

/** Failures the server words itself, with what fixes each. */
private val APP_ERRORS: Map<String, Triple<RunErrorSummary, RunErrorRecovery?, RunErrorKind?>> = buildMap {
    fun add(summary: RunErrorSummary, recovery: RunErrorRecovery?, kind: RunErrorKind? = null, text: String = summary.text) = put(text, Triple(summary, recovery, kind))
    add(RunErrorSummary.IMAGES_UNREADABLE, RunErrorRecovery.MODEL, RunErrorKind.MODEL)
    add(RunErrorSummary.IMAGES_UNKNOWN, RunErrorRecovery.MODEL, RunErrorKind.MODEL)
    add(RunErrorSummary.PINNED_NOT_CONNECTED, RunErrorRecovery.CONNECTION, text = "Connect that model provider first")
    for (summary in listOf(RunErrorSummary.NO_MODEL, RunErrorSummary.SIGN_IN_EXPIRED, RunErrorSummary.CREDITS_NOT_CHOSEN, RunErrorSummary.CREDITS_EXHAUSTED, RunErrorSummary.UNPRICED, RunErrorSummary.NOT_ON_CREDITS, RunErrorSummary.DROPPED_FROM_CREDITS)) {
        add(summary, RunErrorRecovery.CONNECTION)
    }
    add(RunErrorSummary.PLAN_ENDED, RunErrorRecovery.SUBSCRIPTION)
    add(RunErrorSummary.COMPUTER_UNAVAILABLE, null)
    add(RunErrorSummary.SOMETHING_WRONG, null, text = "Internal server error")
    add(RunErrorSummary.OUTPUT_CUT, RunErrorRecovery.MODEL, RunErrorKind.OUTPUT)
    for (summary in listOf(RunErrorSummary.CONTEXT_TOO_SMALL, RunErrorSummary.REQUEST_LIMIT, RunErrorSummary.TOOL_RESULT_TOO_LARGE, RunErrorSummary.REQUEST_TOO_LARGE)) {
        add(summary, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT)
    }
    add(RunErrorSummary.REQUEST_TOO_LARGE, RunErrorRecovery.MODEL, RunErrorKind.CONTEXT, text = "Required context exceeds the model context budget")
}

private val OUTPUT_WORDS = setOf(
    "The tools finished, but the model did not write a final answer. Rephrase the request and try again.",
    "The model did not run the approved action. Try again.",
)

/** Advice the server gives in words of its own, shown as it is. */
private val OWN_WORDS = OUTPUT_WORDS + setOf(
    "Usage limit reached. Contact support to continue.",
    "Too many computer requests. Try again later.",
    "Computers are unavailable right now. Try again later.",
    "The computer stopped responding. Try again.",
    "The computer did not start. Try again.",
    "The computer is still starting up. Try again in a few minutes.",
    "This computer's system is damaged. Recover the computer to rebuild it.",
    "This computer's files are too large for it to start. Recover the computer to start again from its last save.",
    "This computer stopped working. Recover the computer to rebuild it.",
    "The originating conversation no longer authorizes this task.",
    "Stopped. This stayed queued without starting.",
    "Stopped. This was still waiting for an answer.",
    "Stopped. This was still waiting for you on the screen.",
    ThreadStore.FAILED_REPLY,
)

private fun any(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

private val IMAGE_LIMIT = Regex("""This model's image limit is (\d+)\. Send fewer images or choose another model\.""")
private val NOT_CONNECTED = Regex("""([^\n]{1,80}) isn't connected\. Connect it in Settings or pick another model\.""")
private val COMPUTER_CREDIT = Regex("""Not enough credit to start the computer\. You have (\$\d+\.\d\d)\. Starting a computer needs at least (\$\d+\.\d\d)\.""")
private val STATUS_PREFIX = any("""^(?:[^\n():]{1,60} API error \((\d{3})\):\s*|(?:HTTP\s+)?(\d{3})(?:\s*:\s*|\s+|$))""")
private val ERROR_PREFIX = any("""^(?:[^\n():]{1,60} (?:API )?error \(\d{3}\):\s*|\d{3}(?:\s*:\s*|\s+))""")
private val MALFORMED_KEY = Regex("""(?:TypeError: )?(?:Headers\.append: "[\s\S]*" is an invalid header value\.|Cannot convert argument to a ByteString because the character at index \d+ has a value of \d+ which is greater than 255\.)""")
private val UNUSABLE_OUTPUT = Regex(
    """^(?:Provider (?:finish_reason|stopped with): |Unhandled stop reason: |Provider returned an empty response\b|[Tt]ool call validation failed\b|Parsing failed\. The model generated output that could not be parsed\b|""" +
        """Upstream request failed: \[api_error] Upstream response was not valid JSON\b|The model refused to complete the request\b|(?:Codex error: )?This content was flagged for possible cybersecurity risk\b|""" +
        """Cyber safeguards flagged this message\b|This request triggered cyber-related safeguards\b|(?:SAFETY|BLOCKLIST|PROHIBITED_CONTENT|SPII|RECITATION|IMAGE_(?:SAFETY|PROHIBITED_CONTENT|RECITATION))$|""" +
        """This request (?:triggered restrictions on [^\n.]{1,80} and )?was blocked (?:under|as it seems to violate) Anthropic's |(?:[\w.]+Error: )?unexpected tokens remaining in message header:|""" +
        """(?:Input|Output)(?: text| image)? data may contain inappropriate content\b)""",
)
private val GARBLED_OUTPUT = Regex(
    """^(?:(?:Provider (?:finish_reason|stopped with)|Unhandled stop reason): (?:MALFORMED_(?:RESPONSE|FUNCTION_CALL)|(?:network_)?error)$|Provider returned an empty response\b|[Tt]ool call validation failed\b|""" +
        """Parsing failed\. The model generated output that could not be parsed\b|Upstream request failed: \[api_error] Upstream response was not valid JSON\b|(?:[\w.]+Error: )?unexpected tokens remaining in message header:)""",
)
private val MALFORMED_CALL = any("""^(?:Model returned invalid JSON arguments for (?:function|tool)\b|Invalid JSON arguments for function call\b|invalid function arguments json string\b|Failed to parse (?:tool|function) call arguments\b|Failed to parse function arguments\b)""")
private val OUTPUT_LIMIT_REACHED = any("""\bcut ?off by max_(?:completion_|output_)?tokens\b""")
private val OUTPUT_PARAM = Regex("""max_(?:completion_|output_)?tokens""")
private val SIZE_REFUSED = any("""(?:context_(?:length|size|window)_(?:exceeded|overflow)|exceed_context_size_error|(?:input|prompt)_too_long|request_too_large|too_many_images)""")
private val PROMPT_TOO_LONG = any("""^(?:the )?prompt is too long\b""")
private val CONTEXT_OVERFLOW = any("""context[_ -](?:length|size|window)|maximum context|exceeds the model context|prompt is too long|too many (?:tokens|images)|request too large""")
private val RATE_LIMIT = any("""rate[_ -]limit|too many requests|tokens? per (?:minute|second)|resource[_ ]?exhausted|request limit reached""")
private val QUOTA = any("""\b(?:quota|credits?|billing)\b|insufficient[_ ](?:quota|balance)""")
private val OPENROUTER = any("""\bopenrouter\b|openrouter_""")
private val OPENAI = any("""\bopenai\b|openai_""")
private val ANTHROPIC = any("""\banthropic\b|anthropic_""")
private val PAUSED = any("""\bendpoint is paused\b""")
private val MONEY = any("""insufficient[_ ](?:quota|balance)|(?<![a-z])current[_ ]quota|credits?|funds|spend|budget|billing|openrouter_key_limit""")
private val PER_MINUTE = any("""\b(?:rpm|tpm)\b""")
private val USAGE_LIMIT = any(
    """\b(?:daily|weekly|monthly|usage)[\s\S]{0,30}limit|(?<![a-z])current[_ ]quota|\b(?:quota|insufficient[_ ](?:quota|credits?|funds|balance)|credit[_ ]balance|(?:no|out of|more|any) credits?)\b|""" +
        """(?:key|credit|spend|spending|budget|billing)[\s\S]{0,40}(?:limit|exceed|exhaust|insufficient)|(?:limit|insufficient)[\s\S]{0,30}(?:credit|spend|budget)|\blimit exceeded\b[\s\S]{0,120}\bupgrade to a paid account\b""",
)
private val LIMIT_PERIOD = any("""\b(daily|weekly|monthly)\b(?:\s+\w+){0,2}\s+(?:limit|quota|cap|budget)|\b(?:limit|quota)\b[^.]{0,20}?\b(daily|weekly|monthly)\b|\bper[ -](day)\b""")
private val PERIOD = any("""daily|weekly|monthly""")
private val KEY_LIMIT = any("""key[_ ]limit|\bkey\b[^.]{0,30}\blimit\b""")
private val CREDIT_WORDS = any("""credit|insufficient_quota|free[_ -]tier""")
private val RESETS = any("""\bresets?(?:\s+(?:at|on))?\s*(?:[:=]\s*)?(\d{4}-\d{2}-\d{2}(?:T[\d:.]+Z)?)""")
private val RESET_DATE = Regex("""\d{4}-\d{2}-\d{2}(?:T[\d:.]+Z)?""")
private val RESET_EPOCH = any("""\b(?:x-ratelimit-reset|resets?_at)\\?"?\s*[:=]\s*\\?"?(\d{10,13})(?!\d)""")
private val RESET_DELAY = any("""\b(?:retry-after|resets_in_seconds|reset_after_seconds)\\?"?\s*[:=]\s*\\?"?(\d+)(?![\d.])""")
private val PERSONAL_TOKEN = any("""\bpersonal access tokens are not supported\b""")
private val BAD_KEY = any("""(?:invalid|incorrect)[_ -](?:api[_ -])?key|api[_ -]?key[_ -](?:invalid|expired)|authentication_error|\bauthentication token (?:has|is) expired\b|\binvalidated oauth token\b|\bapi key is not scoped to a workspace\b""")
private val AUTH_WORDS = any("""auth|unauthorized|invalid|key""")
private val NOT_INCLUDED = any("""^Model \S+ (?:is not|isn['’]t) included in """)
private val TRAINS_ON_DATA = any("""\b(?:trains?|training) on (?:request|prompt|user|your) data\b""")
private val MODEL_NOT_FOUND = any("""model[_ -]not[_ -](?:found|supported)""")
private val MODEL_UNAVAILABLE = any(
    """^(?:unsupported|unknown|unrecognized)[ _-]model\b(?![ :]+(?:parameters?|fields?|options?|settings?)\b)|\bmodel\b(?:(?!\.\s)[\s\S]){0,80}?\b(?:not found|does not exist|unavailable|not available|not supported|isn['’]t supported|""" +
        """(?:is|has been) deprecated|does(?: not|n['’]t) support|requires the use of|requires [\w -]{1,30}\bregions?|is hosted outside\b|is not a chat model|only supports (?:the )?(?:/|[\w ./-]{1,40}\b(?:endpoint|API)\b))|""" +
        """\bnot supported (?:with|by|for) (?:this|the) model\b|^feature 'tool calls' is not (?:currently )?supported\b|^Invalid inference request\. Check the model's supported parameters\b|\bDEGRADED function cannot be invoked\b""",
)
private val DRAINING = any("""instance is draining[;,.:]? retry against the next instance""")
private val OVERLOADED = any("""overload|over capacity|temporarily unavailable|service unavailable""")
private val CONNECTION_ERROR = any("""connection error\.?""")
private val UNREACHABLE = any("""ECONNREFUSED|connection refused|ENOTFOUND|getaddrinfo|EHOSTUNREACH|ENETUNREACH|EAI_AGAIN""")
private val CONNECT_TIMEOUT = Regex("""\bUND_ERR_CONNECT_TIMEOUT\b""")
private val TIMED_OUT = any("""timed?[_ -]?out|timeout|ETIMEDOUT|stream ended|\bterminated\b|socket hang up|ECONNRESET|connection reset|fetch failed|network error""")
private val EFFORT = any("""^Invalid effort level\b""")
