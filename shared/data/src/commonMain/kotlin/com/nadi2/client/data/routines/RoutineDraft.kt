package com.nadi2.client.data.routines

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** The triggers whose events a condition can narrow, as the server names them. */
enum class EventTrigger(val key: String) { WEBHOOK("webhook"), GIT("git"), EMAIL("email"), CHAT("chat"), WATCH("watch") }

/** Why a draft cannot be saved yet. */
enum class DraftProblem { NAME_MISSING, PROMPT_MISSING, TRIGGER_MISSING, PHRASES, CRON_INVALID }

const val ROUTINE_NAME_MAX = 80
const val CONTAINS_MAX = 10
const val PHRASE_MAX = 200

/**
 * A routine as the editor holds it. [contains] is each trigger's "Only when it contains" text,
 * comma separated; the field conditions ([savedFilters]' `where`) are kept as the chat set them.
 * Port of the web's `lib/routines/routine-draft.ts`.
 */
data class RoutineDraft(
    val name: String = "",
    val prompt: String = "",
    val active: Boolean = true,
    /** One cron line per schedule card. */
    val crons: List<String> = emptyList(),
    val timezone: String = "UTC",
    val webhookEnabled: Boolean = false,
    val githubEnabled: Boolean = false,
    val messageProvider: String? = null,
    val emailSenders: String? = null,
    /** A change trigger can be removed here but not added or changed. */
    val watch: RoutineWatch? = null,
    /** A Space event or a connected app's event starts it. The editor does not show these, and a save leaves them as they are. */
    val hasOtherEvents: Boolean = false,
    val contains: Map<EventTrigger, String> = emptyMap(),
    val savedFilters: JsonObject = JsonObject(emptyMap()),
    val endsAt: String? = null,
    val modelProvider: String? = null,
    val modelId: String? = null,
    val thinkingLevel: String? = null,
    val inChat: Boolean = false,
    val rememberItems: Boolean = false,
) {
    val hasTrigger: Boolean
        get() = crons.isNotEmpty() || webhookEnabled || githubEnabled || messageProvider != null || emailSenders != null || watch != null || hasOtherEvents

    /** Whether each trigger that a condition can narrow is there. */
    fun has(trigger: EventTrigger): Boolean = when (trigger) {
        EventTrigger.WEBHOOK -> webhookEnabled
        EventTrigger.GIT -> githubEnabled
        EventTrigger.EMAIL -> emailSenders != null
        EventTrigger.CHAT -> messageProvider != null
        EventTrigger.WATCH -> watch != null && savedFilters[EventTrigger.WATCH.key] != null
    }

    /** The field conditions the chat set on [trigger], as "field: a, b" lines. */
    fun where(trigger: EventTrigger): Map<String, List<String>> =
        (savedFilters[trigger.key] as? JsonObject)?.get("where")?.let { it as? JsonObject }
            ?.mapValues { (_, values) -> (values as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty() }
            .orEmpty()

    /** The draft without one field condition of [trigger]. */
    fun withoutWhere(trigger: EventTrigger, field: String): RoutineDraft {
        val filter = savedFilters[trigger.key] as? JsonObject ?: return this
        val where = (filter["where"] as? JsonObject)?.let { JsonObject(it - field) }
        val kept = JsonObject(filter - "where" + (if (where != null && where.isNotEmpty()) mapOf("where" to where) else emptyMap()))
        val filters = if (kept.isEmpty()) savedFilters - trigger.key else savedFilters + (trigger.key to kept)
        return copy(savedFilters = JsonObject(filters))
    }

    /** The draft without its chat app trigger, and that trigger's conditions, which name its senders. */
    fun withoutChatTrigger(): RoutineDraft =
        copy(messageProvider = null, contains = contains - EventTrigger.CHAT, savedFilters = JsonObject(savedFilters - EventTrigger.CHAT.key))

    /** Each trigger's phrases, trimmed, without empty ones. */
    fun phrases(trigger: EventTrigger): List<String> =
        contains[trigger].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /** The conditions to send: each present trigger's phrases and kept field conditions. */
    fun eventFilters(): JsonObject = buildJsonObject {
        for (trigger in EventTrigger.entries) {
            if (!has(trigger)) continue
            val saved = savedFilters[trigger.key] as? JsonObject
            val words = if (trigger == EventTrigger.WATCH) saved?.get("contains")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty() else phrases(trigger)
            val where = saved?.get("where") as? JsonObject
            val filter = buildJsonObject {
                if (words.isNotEmpty()) put("contains", JsonArray(words.map(::JsonPrimitive)))
                if (where != null && where.isNotEmpty()) put("where", where)
            }
            if (filter.isNotEmpty()) put(trigger.key, filter)
        }
    }

    /** What stops a save, in the order the editor says it. */
    fun problems(): List<DraftProblem> = buildList {
        if (name.isBlank()) add(DraftProblem.NAME_MISSING)
        if (prompt.isBlank()) add(DraftProblem.PROMPT_MISSING)
        if (!hasTrigger) add(DraftProblem.TRIGGER_MISSING)
        if (crons.any { !isOneShot(it) && !isRecurringCron(it) }) add(DraftProblem.CRON_INVALID)
        if (EventTrigger.entries.any { has(it) && phrases(it).let { p -> p.size > CONTAINS_MAX || p.any { w -> w.length > PHRASE_MAX } } }) add(DraftProblem.PHRASES)
    }

    /** The body of `POST /bots/{botId}/routines`. New routines tell their owner when they run. */
    fun createBody(): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(name.trim().take(ROUTINE_NAME_MAX)))
        put("prompt", JsonPrimitive(prompt.trim()))
        put("crons", JsonArray(crons.map(::JsonPrimitive)))
        put("timezone", JsonPrimitive(timezone))
        put("notify", JsonPrimitive(true))
        put("active", JsonPrimitive(active))
        put("inChat", JsonPrimitive(inChat))
        put("rememberItems", JsonPrimitive(rememberItems))
        put("webhookEnabled", JsonPrimitive(webhookEnabled))
        put("githubEnabled", JsonPrimitive(githubEnabled))
        messageProvider?.let { put("messageProvider", JsonPrimitive(it)) }
        emailSenders?.let { put("emailSenders", JsonPrimitive(it)) }
        put("eventFilters", eventFilters())
        if (modelProvider != null && modelId != null) {
            put("modelProvider", JsonPrimitive(modelProvider))
            put("modelId", JsonPrimitive(modelId))
            thinkingLevel?.let { put("thinkingLevel", JsonPrimitive(it)) }
        }
        endsAt?.let { put("endsAt", JsonPrimitive(it)) }
    }

    /**
     * The body of `POST /routines/{routineId}`: only what differs from [original], so a field
     * someone else changed meanwhile is left alone. A trigger taken away is sent as null.
     */
    fun updateBody(original: RoutineDraft): JsonObject = buildJsonObject {
        fun changed(key: String, now: JsonElement, before: JsonElement) {
            if (now != before) put(key, now)
        }
        fun text(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull
        changed("name", JsonPrimitive(name.trim().take(ROUTINE_NAME_MAX)), JsonPrimitive(original.name.trim().take(ROUTINE_NAME_MAX)))
        changed("prompt", JsonPrimitive(prompt.trim()), JsonPrimitive(original.prompt.trim()))
        changed("active", JsonPrimitive(active), JsonPrimitive(original.active))
        changed("crons", JsonArray(crons.map(::JsonPrimitive)), JsonArray(original.crons.map(::JsonPrimitive)))
        if (crons != original.crons) put("timezone", JsonPrimitive(timezone))
        changed("inChat", JsonPrimitive(inChat), JsonPrimitive(original.inChat))
        changed("rememberItems", JsonPrimitive(rememberItems), JsonPrimitive(original.rememberItems))
        changed("webhookEnabled", JsonPrimitive(webhookEnabled), JsonPrimitive(original.webhookEnabled))
        changed("githubEnabled", JsonPrimitive(githubEnabled), JsonPrimitive(original.githubEnabled))
        changed("messageProvider", text(messageProvider), text(original.messageProvider))
        changed("emailSenders", text(emailSenders), text(original.emailSenders))
        if (watch == null && original.watch != null) put("watch", JsonNull)
        changed("eventFilters", eventFilters(), original.eventFilters())
        if (modelProvider != original.modelProvider || modelId != original.modelId) {
            put("modelProvider", text(modelProvider?.takeIf { modelId != null }))
            put("modelId", text(modelId?.takeIf { modelProvider != null }))
            put("thinkingLevel", text(thinkingLevel?.takeIf { modelProvider != null && modelId != null }))
        } else {
            changed("thinkingLevel", text(thinkingLevel), text(original.thinkingLevel))
        }
        changed("endsAt", text(endsAt), text(original.endsAt))
    }

    companion object {
        /** A new routine: on, every day at 9:00 AM in [timezone]. */
        fun new(timezone: String) = RoutineDraft(timezone = timezone, crons = listOf(cronFromPreset(CronPreset())))

        fun from(routine: Routine) = RoutineDraft(
            name = routine.name,
            prompt = routine.prompt,
            active = routine.active,
            crons = routine.crons,
            timezone = routine.timezone,
            webhookEnabled = routine.webhookEnabled,
            githubEnabled = routine.githubEnabled,
            messageProvider = routine.messageProvider,
            emailSenders = routine.emailSenders,
            watch = routine.watch,
            hasOtherEvents = routine.subscriptions.any { it.onlyHere },
            contains = EventTrigger.entries.associateWith { trigger ->
                (routine.eventFilters[trigger.key] as? JsonObject)?.get("contains")?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content }.orEmpty()
            }.filterValues { it.isNotEmpty() },
            savedFilters = routine.eventFilters,
            endsAt = routine.endsAt,
            modelProvider = routine.modelProvider,
            modelId = routine.modelId,
            thinkingLevel = routine.thinkingLevel,
            inChat = routine.inChat,
            rememberItems = routine.rememberItems ?: false,
        )

        /**
         * "Make a copy" of someone else's routine: off, named "X (copy)", without a change trigger,
         * a Space event or a connected app's event, and without the webhook, Git and email triggers unless this person may add them.
         */
        fun copyOf(routine: Routine, copyName: (String) -> String = { "$it (copy)" }): RoutineDraft {
            val inbound = routine.canUseInboundTriggers
            val draft = from(routine)
            return draft.copy(
                name = copyName(routine.name).take(ROUTINE_NAME_MAX),
                active = false,
                watch = null,
                hasOtherEvents = false,
                webhookEnabled = draft.webhookEnabled && inbound,
                githubEnabled = draft.githubEnabled && inbound,
                emailSenders = draft.emailSenders?.takeIf { inbound },
                savedFilters = JsonObject(draft.savedFilters.filterKeys { key ->
                    key != EventTrigger.WATCH.key && (inbound || key !in setOf(EventTrigger.WEBHOOK.key, EventTrigger.GIT.key, EventTrigger.EMAIL.key))
                }),
            )
        }
    }
}

/** What became of a run, as the history says it. */
enum class RunOutcome { REPLIED, NO_REPLY, FAILED, STOPPED, RUNNING, WAITING, QUEUED }

fun RoutineRun.outcome(): RunOutcome = when (status) {
    "completed" -> if (messageId != null) RunOutcome.REPLIED else RunOutcome.NO_REPLY
    "failed" -> RunOutcome.FAILED
    "cancelled", "canceled", "stopped" -> RunOutcome.STOPPED
    "running", "leased" -> RunOutcome.RUNNING
    "waiting_input", "waiting_takeover" -> RunOutcome.WAITING
    else -> RunOutcome.QUEUED
}

/** When the run started, for its line: its start, or when it was made. */
val RoutineRun.at: String get() = startedAt ?: createdAt

/** The line a routine's list row shows under its name, in parts the screen puts into words. */
sealed interface RoutineSummary {
    data object PausedAfterFailures : RoutineSummary
    data object Paused : RoutineSummary
    data object NoTrigger : RoutineSummary

    /** Its triggers, schedules first, then events; and the next run. */
    data class Triggers(val crons: List<String>, val events: List<Event>, val endsAt: String?, val nextRunAt: String?) : RoutineSummary

    data class Event(val kind: Kind, val provider: String? = null, val words: List<String> = emptyList()) {
        enum class Kind { WATCH, CHAT, EMAIL, WEBHOOK, GIT }
    }
}

fun Routine.summary(): RoutineSummary {
    if (!active) return if (failurePaused) RoutineSummary.PausedAfterFailures else RoutineSummary.Paused
    fun words(trigger: EventTrigger) =
        (eventFilters[trigger.key] as? JsonObject)?.get("contains")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    val events = buildList {
        if (watch != null) add(RoutineSummary.Event(RoutineSummary.Event.Kind.WATCH, words = words(EventTrigger.WATCH)))
        messageProvider?.let { add(RoutineSummary.Event(RoutineSummary.Event.Kind.CHAT, it, words(EventTrigger.CHAT))) }
        if (emailSenders != null) add(RoutineSummary.Event(RoutineSummary.Event.Kind.EMAIL, words = words(EventTrigger.EMAIL)))
        if (webhookEnabled) add(RoutineSummary.Event(RoutineSummary.Event.Kind.WEBHOOK, words = words(EventTrigger.WEBHOOK)))
        if (githubEnabled) add(RoutineSummary.Event(RoutineSummary.Event.Kind.GIT, words = words(EventTrigger.GIT)))
    }
    if (crons.isEmpty() && events.isEmpty()) return RoutineSummary.NoTrigger
    return RoutineSummary.Triggers(crons, events, endsAt, nextRunAt)
}

/** The trigger a row's icon shows: the first the summary leads with. */
enum class TriggerIcon { CLOCK, EYE, CHAT, MAIL, GLOBE, GIT }

fun Routine.triggerIcon(): TriggerIcon = when {
    crons.isNotEmpty() -> TriggerIcon.CLOCK
    watch != null -> TriggerIcon.EYE
    messageProvider != null -> TriggerIcon.CHAT
    emailSenders != null -> TriggerIcon.MAIL
    webhookEnabled -> TriggerIcon.GLOBE
    githubEnabled -> TriggerIcon.GIT
    else -> TriggerIcon.CLOCK
}

/** On routines first, soonest next run first; the rest keep their order. */
fun List<Routine>.upcomingFirst(): List<Routine> =
    sortedWith(compareBy({ if (!it.active) 2 else if (it.nextRunAt == null) 1 else 0 }, { it.nextRunAt.orEmpty() }))
