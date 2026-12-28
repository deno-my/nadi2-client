package com.nadi2.client.data.computers

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A picture of a screen, with the kind of file it is. */
class ScreenPicture(val bytes: ByteArray, val extension: String)

/** The computers the bots of one Space work on, on the App API. */
class ComputersApi(private val transport: AppApiTransport) {
    suspend fun status(botId: String): Nadi2Result<ComputerStatus> =
        transport.get(path(botId), emptyList(), JsonObject.serializer()).map(::computerStatus)

    suspend fun start(botId: String): Nadi2Result<ComputerStatus> = change(botId, "start")

    suspend fun stop(botId: String): Nadi2Result<ComputerStatus> = change(botId, "stop")

    /** Keeps the computer awake for [hours] from now, whatever the bot does; 0 lets it sleep by itself again. */
    suspend fun keepAwake(botId: String, computerId: String, hours: Int): Nadi2Result<ComputerStatus> =
        change(botId, "keep-awake", "computerId" to JsonPrimitive(computerId), "hours" to JsonPrimitive(hours))

    /** Restarts [computerId], and no other one the bot may have been moved to meanwhile. */
    suspend fun restart(botId: String, computerId: String): Nadi2Result<ComputerStatus> =
        change(botId, "restart", "expectedComputerId" to JsonPrimitive(computerId))

    /** Puts [computerId] back to its last save. */
    suspend fun restore(botId: String, computerId: String): Nadi2Result<ComputerStatus> =
        change(botId, "reset", "expectedComputerId" to JsonPrimitive(computerId))

    /** The same for a computer whose system can be rebuilt, which goes on at the server after this answers. */
    suspend fun rebuild(botId: String, computerId: String): Nadi2Result<Unit> =
        send(botId, "recover", "expectedComputerId" to JsonPrimitive(computerId)).map { }

    /**
     * Deletes [computerId] with its files and saves, and answers once an empty one runs in its place. It is
     * sent once only: whoever gets no answer reads the [status] to see how far it got.
     */
    suspend fun erase(botId: String, computerId: String): Nadi2Result<ComputerStatus> = transport.send(
        "POST", "${path(botId)}/erase", emptyList(), JsonObject(mapOf("expectedComputerId" to JsonPrimitive(computerId))),
        JsonObject.serializer(), JsonObject.serializer(), once = true,
    ).map(::computerStatus)

    suspend fun dismissDiskWarning(botId: String): Nadi2Result<Unit> = send(botId, "disk-warning/dismiss").map { }

    /** Takes control. It ends on the screen this person had it on before. */
    suspend fun takeControl(botId: String): Nadi2Result<ControlLease> =
        transport.send("POST", "${path(botId)}/takeover", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Taken.serializer()).map { ControlLease(it.leaseId) }

    /** Gives control back. [skipped] answers a bot that asked for the person; null when none did. */
    suspend fun handBack(botId: String, lease: ControlLease?, skipped: Boolean? = null): Nadi2Result<Unit> = send(
        botId, "release",
        *listOfNotNull(lease?.let { "leaseId" to JsonPrimitive(it.id) }, skipped?.let { "reason" to JsonPrimitive(if (it) "skipped" else "done") }).toTypedArray(),
    ).map { }

    /** Where the live screen is; null while there is none, or when this app cannot show it. */
    suspend fun screen(botId: String, lease: ControlLease?): Nadi2Result<ScreenAddress?> = transport.send(
        "POST", "${path(botId)}/screen", emptyList(),
        JsonObject(listOfNotNull("viewOnly" to JsonPrimitive(lease == null), lease?.let { "controlLeaseId" to JsonPrimitive(it.id) }).toMap()),
        JsonObject.serializer(), Screen.serializer(),
    ).map { ScreenAddress.of(it.url, transport.config) }

    /** Tells the server that the screen is looked at, and with a [lease] that the person is still there. */
    suspend fun stillHere(botId: String, lease: ControlLease?, touched: Boolean): Nadi2Result<Unit> = send(
        botId, "heartbeat",
        *listOfNotNull(lease?.let { "controlLeaseId" to JsonPrimitive(it.id) }, if (touched) "userInput" to JsonPrimitive(true) else null).toTypedArray(),
    ).map { }

    /** What the screen shows now; null when there is nothing to see. */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun picture(botId: String): Nadi2Result<ScreenPicture?> = transport.get("${path(botId)}/preview", emptyList(), Picture.serializer()).map { answer ->
        val image = answer.image ?: return@map null
        val bytes = runCatching { Base64.decode(image.substringAfter("base64,", "")) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@map null
        ScreenPicture(bytes, if (image.startsWith("data:image/jp")) "jpg" else "png")
    }

    /** The server's own check of [address]; null when it could not be asked. */
    suspend fun check(address: ScreenAddress): Int? = transport.statusOf(address.probe())

    private suspend fun change(botId: String, what: String, vararg fields: Pair<String, JsonElement>): Nadi2Result<ComputerStatus> =
        send(botId, what, *fields).map(::computerStatus)

    private suspend fun send(botId: String, what: String, vararg fields: Pair<String, JsonElement>): Nadi2Result<JsonObject> =
        transport.send("POST", "${path(botId)}/$what", emptyList(), JsonObject(fields.toMap()), JsonObject.serializer(), JsonObject.serializer())

    private fun path(botId: String) = "/bots/${botId.encodeURLPathPart()}/computer"
}

@Serializable
private data class Taken(val leaseId: String)

@Serializable
private data class Screen(val url: String? = null)

@Serializable
private data class Picture(val image: String? = null)

@Serializable
private data class Status(
    val botId: String = "",
    val computerId: String? = null,
    val mode: String? = null,
    val state: String? = null,
    val controlHolder: String? = null,
    val takeoverRequested: Boolean = false,
    val screenAvailable: Boolean = false,
    val screenWidth: Int? = null,
    val screenHeight: Int? = null,
    val busyBotName: String? = null,
    val canUpdate: Boolean = false,
    val runsOnUserMachine: Boolean = false,
    val diskFullPercent: Int? = null,
    val controlledByOther: Boolean = false,
    val repairBlocked: Boolean = false,
    val forceRestartUnavailable: Boolean = false,
    val canErase: Boolean = false,
    val homeRevision: String? = null,
)

internal fun computerStatus(answer: JsonObject): ComputerStatus {
    val s = Nadi2Json.decodeFromJsonElement(Status.serializer(), answer)
    val width = s.screenWidth ?: 0
    val height = s.screenHeight ?: 0
    return ComputerStatus(
        botId = s.botId,
        computerId = s.computerId,
        own = s.mode == "dedicated",
        state = ComputerState.of(s.state),
        personInControl = s.controlHolder == "user",
        needsPerson = s.takeoverRequested,
        screenAvailable = s.screenAvailable,
        screenShape = if (width > 0 && height > 0) width.toFloat() / height else ComputerStatus.DEFAULT_SHAPE,
        busyBot = s.busyBotName,
        diskFullPercent = s.diskFullPercent,
        // Left out, the server cannot do it. Null is the usual sleep.
        awake = if ("awakeUntil" !in answer) Awake.Unavailable
        else (answer["awakeUntil"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { Awake.Until(it) } ?: Awake.Automatic,
        personsOwn = s.runsOnUserMachine,
        controlledByOther = s.controlledByOther,
        canRebuild = s.canUpdate,
        restoreBlocked = s.repairBlocked,
        restartUnavailable = s.forceRestartUnavailable,
        mayErase = s.canErase,
        empty = s.homeRevision == "empty",
    )
}
