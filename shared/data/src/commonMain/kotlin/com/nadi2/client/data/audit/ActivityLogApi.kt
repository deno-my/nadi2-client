package com.nadi2.client.data.audit

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Instant

@Serializable
enum class AuditActorType {
    @SerialName("user") USER,
    @SerialName("bot") BOT,
    @SerialName("system") SYSTEM,
}

@Serializable
enum class AuditOutcome {
    @SerialName("success") SUCCESS,
    @SerialName("failure") FAILURE,
    @SerialName("denied") DENIED,
}

/** One thing a person, a bot or the system did. */
@Serializable
data class AuditEvent(
    val id: String,
    val createdAt: String,
    val spaceId: String? = null,
    val spaceName: String? = null,
    val actorType: AuditActorType,
    val actorId: String? = null,
    /** The name it was recorded with. */
    val actorLabel: String? = null,
    /** The name now. */
    val actorName: String? = null,
    val targetName: String? = null,
    /** A dotted name such as `tool.call`. */
    val action: String,
    val targetType: String? = null,
    val targetId: String? = null,
    val targetLabel: String? = null,
    val outcome: AuditOutcome = AuditOutcome.SUCCESS,
    val runId: String? = null,
    val threadId: String? = null,
    val ip: String? = null,
    val userAgent: String? = null,
    val metadata: JsonObject = JsonObject(emptyMap()),
) {
    /** Who acted, by name; null when nothing but the kind is known. */
    val actor: String? get() = listOf(actorName, actorLabel, actorId).firstOrNull { !it.isNullOrEmpty() }

    /** What it touched, in words a person can read, never an id. */
    val target: String? get() =
        if (targetType == "user") targetName.words() ?: targetLabel.words()
        else targetLabel.words() ?: metadata.words("name") ?: metadata.words("provider")

    /** The ids and recorded details nothing else on the event shows, by their recorded names. */
    val details: List<Pair<String, String>> get() {
        val ids = listOf("actorId" to actorId, "targetType" to targetType, "targetId" to targetId, "spaceId" to spaceId, "runId" to runId, "threadId" to threadId)
        val shown = setOfNotNull(target, spaceName)
        val recorded = metadata.filter { (key, value) -> value != JsonNull && key != "runId" && !((value as? JsonPrimitive)?.isString == true && value.content in shown) }
        return ids.mapNotNull { (key, value) -> value?.takeIf { it.isNotEmpty() }?.let { key to it } } + recorded.map { (key, value) -> key to ((value as? JsonPrimitive)?.content ?: value.toString()) }
    }
}

private fun String?.words(): String? = this?.takeIf { it.isNotBlank() }

private fun JsonObject.words(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.words()

@Serializable
data class AuditActor(val type: AuditActorType, val id: String, val name: String)

/** What the log can be narrowed by. */
@Serializable
data class AuditChoices(val actors: List<AuditActor> = emptyList(), val actions: List<String> = emptyList())

/** [choices] comes with the first page. */
@Serializable
data class AuditPage(val events: List<AuditEvent>, val nextCursor: String? = null, val choices: AuditChoices? = null)

/** The log's date ranges. */
enum class AuditRange {
    THIS_MONTH,
    LAST_MONTH,
    LAST_3_MONTHS,
    ALL,
    ;

    /** From when to when, in the person's own time; one that runs to now has no end. */
    fun bounds(now: Instant, zone: TimeZone): Pair<Instant?, Instant?> {
        val month = now.toLocalDateTime(zone).date.let { LocalDate(it.year, it.month, 1) }
        fun start(monthsAgo: Int) = month.minus(DatePeriod(months = monthsAgo)).atStartOfDayIn(zone)
        return when (this) {
            THIS_MONTH -> start(0) to null
            LAST_MONTH -> start(1) to start(0)
            LAST_3_MONTHS -> start(2) to null
            ALL -> null to null
        }
    }
}

data class AuditFilter(val actorId: String? = null, val action: String? = null, val range: AuditRange = AuditRange.THIS_MONTH)

/** Settings, Activity log: everyone's for an organization's owners and admins, a member's own for anyone else. */
interface ActivityLogApi {
    suspend fun events(filter: AuditFilter, cursor: String? = null): Nadi2Result<AuditPage>

    /** What the server lets the person read of the whole log, a JSON object to a line. */
    suspend fun export(): Nadi2Result<ByteArray>
}

class AppApiActivityLog(
    private val transport: AppApiTransport,
    private val now: () -> Instant = { kotlin.time.Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ActivityLogApi {
    override suspend fun events(filter: AuditFilter, cursor: String?): Nadi2Result<AuditPage> {
        val (from, to) = filter.range.bounds(now(), zone())
        return transport.get(
            "/audit-events",
            listOf("limit" to PAGE_SIZE.toString(), "from" to from?.toString(), "to" to to?.toString(), "actorId" to filter.actorId, "action" to filter.action, "cursor" to cursor),
            AuditPage.serializer(),
        )
    }

    override suspend fun export(): Nadi2Result<ByteArray> {
        val parts = mutableListOf<ByteArray>()
        return transport.download("/audit-events/export", emptyList(), MAX_EXPORT) { chunk, size -> parts += chunk.copyOf(size) }.map {
            val whole = ByteArray(parts.sumOf { it.size })
            parts.fold(0) { at, part -> part.copyInto(whole, at).let { at + part.size } }
            whole
        }
    }

    private companion object {
        const val PAGE_SIZE = 50
        const val MAX_EXPORT = 100L * 1024 * 1024
    }
}
