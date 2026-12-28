package com.nadi2.client.computer.apps

import com.nadi2.client.data.computer.AppQuestion
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What the bot is answered in place of what it asked for, in the server's words. */
internal class Refusal(val status: String) : Exception(status) {
    override fun fillInStackTrace(): Throwable = this
}

internal const val DENIED = "denied"
internal const val CANCELLED = "cancelled"
internal const val UNAVAILABLE = "unavailable"
internal const val UNSUPPORTED = "unsupported"

/** Whether it was done is not known. The server says so, and does not try again. */
internal const val UNCERTAIN = "uncertain"

internal fun refuse(status: String = UNAVAILABLE): Nothing = throw Refusal(status)

/** What is done once the server gave this Mac the request; its answer is the result. */
internal typealias Perform = suspend () -> JsonObject

/**
 * One thing a bot can ask. [prepare] checks the request again, has macOS let the app in, asks the person, and
 * gives the work that follows. What it cannot do, or may not, it says with a [Refusal].
 *
 * @property writes whether it changes or sends something, so that it is never started twice or cut off.
 */
internal class AppAction(val app: String, val writes: Boolean = false, val prepare: suspend AppWork.() -> Perform)

/** One request: its [input], the app it is about and the person who is asked. */
internal class AppWork(private val app: String, val input: JsonObject, private val helper: AppHelper, private val question: suspend (AppQuestion) -> Boolean) {
    /** macOS asks the person here the first time. */
    suspend fun access() {
        tell("access")
    }

    suspend fun ask(question: AppQuestion) {
        if (!question(question)) refuse(CANCELLED)
    }

    /** Has the app do something that changes nothing. */
    suspend fun tell(command: String, input: JsonObject = NOTHING): JsonElement = when (val reply = helper.run(app, command, input)) {
        is AppReply.Ok -> reply.value
        is AppReply.Failed -> refuse(if (reply.code == DENIED) DENIED else UNAVAILABLE)
    }

    /** Has the app change something. After a failure that has no name it may have been done all the same. */
    suspend fun change(command: String, input: JsonObject): JsonElement = when (val reply = helper.run(app, command, input)) {
        is AppReply.Ok -> reply.value
        is AppReply.Failed -> refuse(if (reply.code == DENIED) DENIED else if (reply.code == "failed") UNCERTAIN else UNAVAILABLE)
    }

    private companion object {
        val NOTHING = JsonObject(emptyMap())
    }
}

/** What the server takes as a name or a title. */
internal const val MOST_LABEL = 512

/** Refuses fields the request does not have, so that nothing of it goes unseen. */
internal fun JsonObject.only(vararg names: String): JsonObject = also { if (!names.toSet().containsAll(it.keys)) refuse() }

internal fun JsonObject.optional(name: String, most: Int = MOST_LABEL): String? {
    val value = this[name] ?: return null
    return (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.length <= most } ?: refuse()
}

/** One that cannot be empty, as an id. */
internal fun JsonObject.key(name: String, most: Int = MOST_LABEL): String = optional(name, most)?.takeIf { it.isNotEmpty() } ?: refuse()

/** Words, without the space around them. */
internal fun JsonObject.words(name: String, most: Int): String = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.length in 1..most } ?: refuse()

internal fun JsonObject.number(name: String, most: Int, otherwise: Int): Int {
    val value = this[name] ?: return otherwise
    return (value as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 1..most } ?: refuse()
}

internal fun JsonObject.part(name: String): JsonObject = this[name] as? JsonObject ?: refuse()

/** Every field has to be one the request can have. */
internal fun <T> JsonElement.strictly(what: DeserializationStrategy<T>): T = try {
    Json.decodeFromJsonElement(what, this)
} catch (_: IllegalArgumentException) {
    refuse()
}

/** Its text always has seconds, which a request can leave out, and no more of them than the helper reads. */
internal fun instant(text: String): Instant = try {
    OffsetDateTime.parse(text).toInstant().truncatedTo(ChronoUnit.MILLIS)
} catch (_: DateTimeException) {
    refuse()
}

internal fun checkZone(name: String) {
    if (name !in ZoneId.getAvailableZoneIds()) refuse()
}

// What an app answered. Something that is not there makes the entry one that is left out, or the whole refused.

internal fun JsonElement?.fields(): JsonObject? = this as? JsonObject

internal fun JsonElement?.entries(): List<JsonElement> = (this as? JsonArray).orEmpty()

internal fun JsonObject.said(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

/** With the fields [names] of [this] that are there, names and titles cut to what the server takes. */
internal fun JsonObject.kept(vararg names: String): Map<String, JsonElement> = names.mapNotNull { name ->
    val value = this[name]?.takeIf { it != JsonNull } ?: return@mapNotNull null
    name to if (value is JsonPrimitive && value.isString) JsonPrimitive(value.content.shortened(MOST_LABEL)) else value
}.toMap()

/** Without half a character at the end. */
internal fun String.shortened(most: Int): String = if (length <= most) this else take(if (this[most - 1].isHighSurrogate()) most - 1 else most)

private val BREAKS = Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+")

/** A name from outside cannot add lines to the question, or turn its words around. */
internal fun String.oneLine(): String = replace(BREAKS, " ").trim()

internal fun page(name: String, found: List<JsonElement>, most: Int, all: Int = found.size) =
    JsonObject(mapOf(name to JsonArray(found.take(most)), "truncated" to JsonPrimitive(all > most)))

internal fun fields(vararg all: Pair<String, Any?>) = JsonObject(
    all.mapNotNull { (name, value) ->
        when (value) {
            null -> null
            is JsonElement -> name to value
            is Boolean -> name to JsonPrimitive(value)
            is Number -> name to JsonPrimitive(value)
            is List<*> -> name to JsonArray(value.map { JsonPrimitive(it.toString()) })
            else -> name to JsonPrimitive(value.toString())
        }
    }.toMap(),
)
