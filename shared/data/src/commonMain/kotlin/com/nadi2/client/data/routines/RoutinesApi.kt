package com.nadi2.client.data.routines

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One of a bot's routines, as `GET /bots/{botId}/routines` answers it. */
@Serializable
data class Routine(
    val id: String,
    val botId: String,
    val name: String,
    val prompt: String,
    val crons: List<String> = emptyList(),
    val timezone: String = "UTC",
    val active: Boolean,
    /** The run going now, which Stop ends. */
    val activeRunId: String? = null,
    val notify: Boolean = true,
    val inChat: Boolean = false,
    val rememberItems: Boolean? = null,
    val webhookEnabled: Boolean = false,
    val githubEnabled: Boolean = false,
    /** The chat app whose messages start it, such as `slack`. */
    val messageProvider: String? = null,
    /** `owner` or `domain` when mail to the bot's address starts it. */
    val emailSenders: String? = null,
    /** Each trigger's conditions, by trigger: `{"email":{"contains":[...],"where":{...}}}`. */
    val eventFilters: JsonObject = JsonObject(emptyMap()),
    /** Everything but a schedule and a watch that starts it. The fields above have all kinds but those of [RoutineSubscription.onlyHere]. */
    val subscriptions: List<RoutineSubscription> = emptyList(),
    val modelProvider: String? = null,
    val modelId: String? = null,
    val thinkingLevel: String? = null,
    val watch: RoutineWatch? = null,
    val watchState: RoutineWatchState? = null,
    val lastRunAt: String? = null,
    val nextRunAt: String? = null,
    val endsAt: String? = null,
    val createdAt: String = "",
    /** False for another member's routine: they may switch it, run it, copy it or delete it. */
    val editable: Boolean = true,
    /** Whether this person may add webhook, Git and email triggers: the bot's creator. */
    val canUseInboundTriggers: Boolean = true,
    val runsAs: RunsAs? = null,
    /** The server switched it off after its runs kept failing. */
    val failurePaused: Boolean = false,
) {
    val running: Boolean get() = activeRunId != null
}

@Serializable
data class RunsAs(val name: String, val isViewer: Boolean)

/** One event that starts a routine, by its kind alone: the app never sends it back. */
@Serializable
data class RoutineSubscription(
    /** `webhook`, `git`, `email`, `chat`, `event` or `app`. */
    val kind: String,
) {
    /** A Space event or a connected app's event, which no other field of the routine has. */
    val onlyHere: Boolean get() = kind == "event" || kind == "app"
}

/** A change trigger. The app shows it and can remove it; the chat sets it up. */
@Serializable
data class RoutineWatch(
    /** `files`, `command`, `tool`, `http`, `mcp` or `restock`. */
    val kind: String,
    val paths: List<String>? = null,
    val command: String? = null,
    val tool: String? = null,
    val url: String? = null,
    val variant: String? = null,
    val everyMinutes: Long? = null,
)

@Serializable
data class RoutineWatchState(
    val checkedAt: String,
    /** `baseline`, `unchanged`, `changed` or `failed`. A failed check keeps the [restock] of the one before. */
    val outcome: String,
    val detail: String? = null,
    val restock: Restock? = null,
) {
    @Serializable
    data class Restock(
        /** `available`, `unavailable` or `unknown`. */
        val availability: String,
        val price: String? = null,
        val productName: String? = null,
    )
}

/** One run of a routine. */
@Serializable
data class RoutineRun(
    val id: String,
    val botId: String,
    val groupId: String? = null,
    val status: String,
    val error: String? = null,
    val createdAt: String,
    val startedAt: String? = null,
    /** When a scheduled run that started well after its time was due. */
    val lateSince: String? = null,
    val completedAt: String? = null,
    /** The reply in the chat. */
    val messageId: String? = null,
)

@Serializable
data class RunCursor(val id: String, val createdAt: String)

@Serializable
data class RoutineHistory(val runs: List<RoutineRun>, val nextCursor: RunCursor? = null)

/** A run Run now started: in the bot's chat, or the group chat [groupId]. */
@Serializable
data class StartedRun(val runId: String, val groupId: String? = null)

/** Where a bot's webhook posts: [path] after the server's address, and the key when it was just made. */
@Serializable
data class WebhookKey(val path: String, val secret: String? = null)

@Serializable
private data class ChatApps(val providers: List<String> = emptyList())

@Serializable
private data class BotEmail(val address: String? = null, val domain: String? = null)

@Serializable
private data class Me(val inboundOrigin: String? = null, val userId: String? = null, val email: String? = null)

@Serializable
private data class BotOwner(val ownerId: String? = null)

/** What the editor needs to know beyond the routine: who may add which triggers, and where they point. */
data class RoutineContext(
    /** The person made this bot, so they may add webhook, Git, email and chat app triggers. */
    val canAddInbound: Boolean,
    /** The domain of the person's own email, for "Anyone at @domain"; null without one. */
    val ownerDomain: String?,
    /** Where webhooks post, before a bot's path. */
    val inboundOrigin: String,
    /** The bot's email address; null when it has none or the server takes no mail. */
    val botEmail: String?,
    /** The chat apps whose messages can start this bot's routines. */
    val chatApps: List<String>,
)

@Serializable
private data class Ok(val ok: Boolean = true)

/**
 * A bot's routines on the App API. Changes go as plain JSON, as only the fields sent change and a
 * `null` takes a trigger or an end date away, which the generated client cannot send.
 */
class RoutinesApi(private val transport: AppApiTransport) {
    private fun bot(botId: String) = "/bots/${botId.pathPart()}"
    private fun routine(routineId: String) = "/routines/${routineId.pathPart()}"

    suspend fun list(botId: String): Nadi2Result<List<Routine>> =
        transport.get("${bot(botId)}/routines", emptyList(), ListSerializer(Routine.serializer()))

    suspend fun create(botId: String, body: JsonObject): Nadi2Result<Routine> =
        transport.send("POST", "${bot(botId)}/routines", emptyList(), body, JsonObject.serializer(), Routine.serializer())

    suspend fun update(routineId: String, body: JsonObject): Nadi2Result<Routine> =
        transport.send("POST", routine(routineId), emptyList(), body, JsonObject.serializer(), Routine.serializer())

    suspend fun remove(routineId: String): Nadi2Result<Unit> =
        transport.send("POST", "${routine(routineId)}/remove", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Ok.serializer()).map { }

    suspend fun run(routineId: String, clientNonce: String): Nadi2Result<StartedRun> =
        transport.send("POST", "${routine(routineId)}/run", emptyList(), buildJsonObject { put("clientNonce", clientNonce) }, JsonObject.serializer(), StartedRun.serializer())

    suspend fun stop(routineId: String, botId: String, runId: String): Nadi2Result<Unit> =
        transport.send(
            "POST", "${routine(routineId)}/stop", emptyList(),
            buildJsonObject {
                put("botId", botId)
                put("runId", runId)
            },
            JsonObject.serializer(), Ok.serializer(),
        ).map { }

    suspend fun history(routineId: String, before: RunCursor? = null, limit: Int = HISTORY_PAGE): Nadi2Result<RoutineHistory> =
        transport.get(
            "${routine(routineId)}/runs",
            listOf("beforeId" to before?.id, "beforeCreatedAt" to before?.createdAt, "limit" to limit.toString()),
            RoutineHistory.serializer(),
        )

    /** Makes sure the bot has a webhook key; [WebhookKey.secret] is set only when this made it. */
    suspend fun ensureWebhook(botId: String): Nadi2Result<WebhookKey> =
        transport.send("POST", "${bot(botId)}/webhook", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), WebhookKey.serializer())

    /** A new webhook key, shown once. Senders with the old one stop working. */
    suspend fun rotateWebhook(botId: String): Nadi2Result<WebhookKey> =
        transport.send("POST", "${bot(botId)}/webhook/rotate", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), WebhookKey.serializer())

    /** The chat apps whose messages can start this bot's routines. */
    suspend fun chatApps(botId: String): Nadi2Result<List<String>> =
        transport.get("${bot(botId)}/chat-apps", emptyList(), ChatApps.serializer()).map { it.providers }

    /**
     * Who the person is next to this bot, its email address and chat apps, read together. A part
     * that cannot be read counts as absent, so the editor still opens.
     */
    suspend fun context(botId: String): RoutineContext = coroutineScope {
        val me = async { (transport.get("/me", emptyList(), Me.serializer()) as? Nadi2Result.Success)?.value }
        val owner = async { (transport.get(bot(botId), emptyList(), BotOwner.serializer()) as? Nadi2Result.Success)?.value?.ownerId }
        val email = async { (transport.get("${bot(botId)}/email", emptyList(), BotEmail.serializer().nullable) as? Nadi2Result.Success)?.value }
        val apps = async { (chatApps(botId) as? Nadi2Result.Success)?.value.orEmpty() }
        val viewer = me.await()
        val ownerId = owner.await()
        RoutineContext(
            canAddInbound = viewer?.userId != null && viewer.userId == ownerId,
            ownerDomain = viewer?.email?.substringAfterLast('@', "")?.takeIf { it.isNotBlank() },
            inboundOrigin = (viewer?.inboundOrigin ?: transport.config.baseUrl).trimEnd('/'),
            botEmail = email.await()?.address,
            chatApps = apps.await(),
        )
    }

    companion object {
        /** Runs per page after the first, as the server allows at most. */
        const val HISTORY_PAGE = 20

        /** Runs the editor shows first. */
        const val HISTORY_FIRST_PAGE = 5
    }
}

private fun String.pathPart(): String = encodeURLPathPart()
