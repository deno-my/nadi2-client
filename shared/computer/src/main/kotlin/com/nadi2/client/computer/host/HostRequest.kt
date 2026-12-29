@file:OptIn(ExperimentalSerializationApi::class)

package com.nadi2.client.computer.host

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement

/*
 * What the server asks of this computer, as the server writes it. Every limit here is the server's own; a
 * request past one is refused before anything runs.
 */

/** A file read or written in one message, and one piece of a copied file. */
internal const val MAX_FILE_BYTES = 8 * 1024 * 1024

/** The base64 of one of those, with room to spare. */
internal const val MAX_CONTENT_CHARS = 12 * 1024 * 1024

/** One message, either way. */
internal const val MAX_MESSAGE_BYTES = MAX_CONTENT_CHARS + 4096

/** The largest file copied, whatever the server allows. */
internal const val MAX_USER_FILE_BYTES = 1024L * 1024 * 1024

internal const val DEFAULT_COMMAND_MILLIS = 5 * 60_000L
internal const val MAX_COMMAND_MILLIS = 60 * 60_000L

internal val hostJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** How a request counts against the limits. */
internal enum class HostPool { WORK, STOP, PROBE }

@Serializable
@JsonClassDiscriminator("method")
internal sealed interface HostRequest {
    val botId: String
    val runId: String?

    val pool: HostPool get() = HostPool.WORK

    /** How long it may take before it is stopped. */
    val deadlineMillis: Long get() = 10 * 60_000L

    /** Whether everything in it is within the limits. */
    fun fits(): Boolean = true

    @Serializable
    @SerialName("provision")
    data class Provision(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("prepare")
    data class Prepare(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("isRunning")
    data class IsRunning(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("exportWorkspace")
    data class ExportWorkspace(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("snapshot")
    data class Snapshot(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("environment")
    data class Environment(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("stop")
    data class Stop(override val botId: String, override val runId: String? = null) : HostRequest {
        override val pool get() = HostPool.STOP
    }

    @Serializable
    @SerialName("destroy")
    data class Destroy(override val botId: String, override val runId: String? = null) : HostRequest {
        override val pool get() = HostPool.STOP
    }

    @Serializable
    @SerialName("cancelRunWork")
    data class CancelRunWork(override val botId: String, override val runId: String? = null, val targetRunId: String) : HostRequest {
        override val pool get() = HostPool.STOP
        override fun fits() = targetRunId.length in 1..256
    }

    @Serializable
    @SerialName("execute")
    data class Execute(override val botId: String, override val runId: String? = null, val command: HostCommand) : HostRequest {
        /** Leaves time for the command's own end to be told. */
        override val deadlineMillis get() = command.allowedMillis + 30_000L
        override fun fits() = command.argv.size in 1..1024 && command.argv.all { it.length <= 1024 * 1024 } &&
            (command.cwd?.length ?: 0) <= MAX_PATH && (command.timeoutMs ?: 1) > 0
    }

    @Serializable
    @SerialName("workspaceDirectories")
    data class WorkspaceDirectories(override val botId: String, override val runId: String? = null, val directories: DirectoriesRequest) : HostRequest {
        override fun fits() = when (val ask = directories) {
            DirectoriesRequest.ListAll -> true
            is DirectoriesRequest.Ensure -> ask.paths.size <= 256 && ask.paths.all { it.length <= MAX_PATH }
            is DirectoriesRequest.Remove -> ask.parent in BOT_FOLDER_PARENTS && ask.names.size <= 256 && ask.names.all { it.length <= 256 }
        }
    }

    @Serializable
    @SerialName("listFiles")
    data class ListFiles(override val botId: String, override val runId: String? = null, val path: String) : HostRequest {
        override fun fits() = path.length <= MAX_PATH
    }

    @Serializable
    @SerialName("readFile")
    data class ReadFile(override val botId: String, override val runId: String? = null, val path: String, val maxBytes: Int? = null) : HostRequest {
        override fun fits() = path.length <= MAX_PATH && (maxBytes ?: 1) in 1..MAX_FILE_BYTES
    }

    @Serializable
    @SerialName("writeFile")
    data class WriteFile(override val botId: String, override val runId: String? = null, val file: HostFile) : HostRequest {
        override fun fits() = file.path.length <= MAX_PATH && file.content.length <= MAX_CONTENT_CHARS
    }

    @Serializable
    @SerialName("statUserFile")
    data class StatUserFile(
        override val botId: String,
        override val runId: String? = null,
        val path: String,
        val hashMaxBytes: Long? = null,
        val realPath: String? = null,
    ) : HostRequest {
        override fun fits() = path.isPath() && (realPath?.isPath() ?: true) && (hashMaxBytes ?: 1) in 1..MAX_USER_FILE_BYTES
    }

    @Serializable
    @SerialName("readUserFile")
    data class ReadUserFile(
        override val botId: String,
        override val runId: String? = null,
        val path: String,
        val realPath: String,
        val version: String,
        val offset: Long,
        val length: Int,
        val maxBytes: Long,
    ) : HostRequest {
        override fun fits() = path.isPath() && realPath.isPath() && version.length in 1..256 && offset >= 0 && length in 1..MAX_FILE_BYTES && maxBytes in 1..MAX_USER_FILE_BYTES
    }

    @Serializable
    @SerialName("resolveUserFileTarget")
    data class ResolveUserFileTarget(override val botId: String, override val runId: String? = null, val path: String, val createParents: Boolean) : HostRequest {
        override fun fits() = path.isPath()
    }

    @Serializable
    @SerialName("writeUserFile")
    data class WriteUserFile(
        override val botId: String,
        override val runId: String? = null,
        val path: String,
        val transferId: String,
        val offset: Long,
        val data: String,
        val createParents: Boolean,
        val maxBytes: Long,
    ) : HostRequest {
        override fun fits() = path.isPath() && transferId.isTransfer() && offset >= 0 && data.length <= MAX_CONTENT_CHARS && maxBytes in 1..MAX_USER_FILE_BYTES
    }

    @Serializable
    @SerialName("commitUserFile")
    data class CommitUserFile(
        override val botId: String,
        override val runId: String? = null,
        val path: String,
        val transferId: String,
        val size: Long,
        val sha256: String,
        val overwrite: Boolean,
        val createParents: Boolean,
        val maxBytes: Long,
    ) : HostRequest {
        override fun fits() = path.isPath() && transferId.isTransfer() && size >= 0 && SHA256.matches(sha256) && maxBytes in 1..MAX_USER_FILE_BYTES
    }

    @Serializable
    @SerialName("abortUserFile")
    data class AbortUserFile(override val botId: String, override val runId: String? = null, val path: String, val transferId: String) : HostRequest {
        override fun fits() = path.isPath() && transferId.isTransfer()
    }

    @Serializable
    @SerialName("factProbe")
    data class FactProbe(override val botId: String, override val runId: String? = null, val probe: FolderProbe) : HostRequest {
        override val pool get() = HostPool.PROBE
        override val deadlineMillis get() = 5_000L
        override fun fits() = probe.folder.isPath() && '\u0000' !in probe.folder
    }

    @Serializable
    @SerialName("screenObserve")
    data class ScreenObserve(override val botId: String, override val runId: String? = null, val app: String, val liveGrant: String? = null, val query: String? = null, val liveCall: LiveCallRef? = null) : HostRequest {
        override val deadlineMillis get() = SCREEN_MILLIS
        override fun fits() = app.isApp() && (query ?: "x").trim().length in 1..200
    }

    @Serializable
    @SerialName("screenAct")
    data class ScreenAct(
        override val botId: String,
        override val runId: String? = null,
        val app: String,
        val liveGrant: String? = null,
        val snapshot: String? = null,
        val actions: List<ScreenAction>,
        /** What the server wants the person asked about before the action is done: "buying" or "card". */
        val ask: String? = null,
        val liveCall: LiveCallRef? = null,
    ) : HostRequest {
        override val deadlineMillis get() = SCREEN_MILLIS
        override fun fits() = app.isApp() && actions.size in 1..24 && actions.all { it.fits() }
    }

    /** Whether the permission a person gave for a live session still holds. [cannotSwitchTo] is where the server just refused to let the bot go. */
    @Serializable
    @SerialName("screenCheck")
    data class ScreenCheck(
        override val botId: String,
        override val runId: String? = null,
        val app: String? = null,
        val liveGrant: String? = null,
        val cannotSwitchTo: String? = null,
        val liveCall: LiveCallRef? = null,
    ) : HostRequest {
        override fun fits() = liveGrant.isGrant()
    }

    /** Starts the session, or with [switchTo] asks for another app in it. */
    @Serializable
    @SerialName("screenSession")
    data class ScreenSession(
        override val botId: String,
        override val runId: String? = null,
        val liveGrant: String? = null,
        val switchTo: JsonElement? = null,
        val liveCall: LiveCallRef? = null,
    ) : HostRequest {
        override fun fits() = liveGrant.isGrant()
    }

    /** Waits for the person's answer to the question [needsYes], which an action was refused with. */
    @Serializable
    @SerialName("screenAnswer")
    data class ScreenAnswer(
        override val botId: String,
        override val runId: String? = null,
        val liveGrant: String? = null,
        val needsYes: String,
        val liveCall: LiveCallRef? = null,
    ) : HostRequest {
        override val deadlineMillis get() = SCREEN_MILLIS
        override fun fits() = liveGrant.isGrant() && needsYes.length in 1..64
    }

    /** Pictures while the server looks at the view [snapshot]. */
    @Serializable
    @SerialName("screenWatch")
    data class ScreenWatch(
        override val botId: String,
        override val runId: String? = null,
        val app: String? = null,
        val liveGrant: String? = null,
        val snapshot: String? = null,
        val liveCall: LiveCallRef? = null,
    ) : HostRequest {
        override fun fits() = liveGrant.isGrant() && (snapshot ?: "x").length in 1..512
    }

    /** The bot's own browser over this computer's connection, which this app does not have yet. */
    @Serializable
    @SerialName("browserEgress")
    data class BrowserEgress(override val botId: String, override val runId: String? = null) : HostRequest

    @Serializable
    @SerialName("browserEgressStatus")
    data class BrowserEgressStatus(override val botId: String, override val runId: String? = null) : HostRequest
}

/** Which live call a request is of. The server does not send it yet. */
@Serializable
internal data class LiveCallRef(val callId: String, val spaceId: String? = null)

@Serializable
internal data class HostCommand(
    val argv: List<String>,
    val cwd: String? = null,
    val env: Map<String, String> = emptyMap(),
    val unsetEnv: List<String> = emptyList(),
    val timeoutMs: Long? = null,
) {
    /** A longer time than the most there is means the usual one, as in the server's own runner. */
    val allowedMillis: Long get() = timeoutMs?.takeIf { it in 1..MAX_COMMAND_MILLIS } ?: DEFAULT_COMMAND_MILLIS
}

@Serializable
internal data class HostFile(val path: String, val content: String, val executable: Boolean = false)

@Serializable
@JsonClassDiscriminator("action")
internal sealed interface DirectoriesRequest {
    @Serializable
    @SerialName("ensure")
    data class Ensure(val paths: List<String>) : DirectoriesRequest

    @Serializable
    @SerialName("list")
    data object ListAll : DirectoriesRequest

    @Serializable
    @SerialName("remove")
    data class Remove(val parent: String, val names: List<String>) : DirectoriesRequest
}

@Serializable
internal data class FolderProbe(val kind: String, val folder: String)

@Serializable
@JsonClassDiscriminator("kind")
internal sealed interface ScreenAction {
    fun fits(): Boolean

    @Serializable
    @SerialName("click")
    data class Click(val element: Int? = null, val x: Double? = null, val y: Double? = null, val button: String? = null, val double: Boolean = false) : ScreenAction {
        override fun fits() = element.isElement() && x.isPlace() && y.isPlace() && (button == null || button == "left" || button == "right")
    }

    @Serializable
    @SerialName("type")
    data class Type(val text: String, val element: Int? = null) : ScreenAction {
        override fun fits() = text.length <= MAX_TYPED && element.isElement()
    }

    @Serializable
    @SerialName("set")
    data class SetValue(val element: Int, val value: String) : ScreenAction {
        override fun fits() = value.length <= MAX_TYPED && element.isElement()
    }

    @Serializable
    @SerialName("key")
    data class Key(val key: String, val modifiers: List<String> = emptyList(), val element: Int? = null) : ScreenAction {
        override fun fits() = key.length in 1..32 && modifiers.size <= 4 && modifiers.all { it in MODIFIERS } && element.isElement()
    }

    @Serializable
    @SerialName("scroll")
    data class Scroll(val direction: String, val amount: Int? = null, val element: Int? = null, val x: Double? = null, val y: Double? = null) : ScreenAction {
        override fun fits() = direction in DIRECTIONS && (amount ?: 1) in 1..20 && element.isElement() && x.isPlace() && y.isPlace()
    }

    @Serializable
    @SerialName("menu")
    data class Menu(val path: List<String>) : ScreenAction {
        override fun fits() = path.size in 1..8 && path.all { it.length in 1..200 }
    }

    @Serializable
    @SerialName("wait")
    data class Wait(val ms: Long) : ScreenAction {
        override fun fits() = ms in 0..5_000
    }

    /** Of live control only. */
    @Serializable
    @SerialName("fill")
    data class Fill(val label: String, val value: String) : ScreenAction {
        override fun fits() = label.trim().length in 1..160 && value.length in 1..500
    }
}

/** What the server sends. */
@Serializable
@JsonClassDiscriminator("type")
internal sealed interface ServerMessage {
    @Serializable
    @SerialName("request")
    data class Request(val id: String, val request: JsonElement) : ServerMessage

    @Serializable
    @SerialName("cancel")
    data class Cancel(val id: String) : ServerMessage

    @Serializable
    @SerialName("revoked")
    data class Revoked(val reason: String? = null) : ServerMessage
}

/** The parents of the folders a bot's workspace keeps for bots and for browsers. */
internal val BOT_FOLDER_PARENTS = listOf("bots", ".browser-profiles")

/** The request in [element], or null when it is not one or is past a limit. */
internal fun readRequest(element: JsonElement): HostRequest? = try {
    hostJson.decodeFromJsonElement(HostRequest.serializer(), element).takeIf { it.botId.length in 1..256 && (it.runId?.length ?: 1) in 1..256 && it.fits() }
} catch (_: IllegalArgumentException) {
    null
}

private const val MAX_PATH = 4096
private const val MAX_TYPED = 10_000
private const val SCREEN_MILLIS = 2 * 60_000L
private val SHA256 = Regex("[0-9a-f]{64}")
private val TRANSFER = Regex("[A-Za-z0-9-]{8,64}")
private val MODIFIERS = setOf("cmd", "shift", "option", "ctrl")
private val DIRECTIONS = setOf("up", "down", "left", "right")

private fun String.isPath() = length in 1..MAX_PATH

private fun String.isTransfer() = TRANSFER.matches(this)

private fun String?.isGrant() = this == null || length in 1..64

private fun String.isApp() = trim().length in 1..200

private fun Int?.isElement() = this == null || this in 0..100_000

private fun Double?.isPlace() = this == null || this in 0.0..20_000.0
