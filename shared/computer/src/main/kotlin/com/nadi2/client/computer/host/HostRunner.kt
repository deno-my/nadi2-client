package com.nadi2.client.computer.host

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.live.LiveCaller
import com.nadi2.client.computer.live.LiveDevice
import com.nadi2.client.computer.live.LiveHome
import com.nadi2.client.computer.live.LiveRefused
import com.nadi2.client.data.live.LiveRefusal
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One piece of an answer. A request ends with [Done] or [Failed]. */
internal sealed interface HostFrame {
    data class Value(val value: JsonElement) : HostFrame
    data object Done : HostFrame
    data class Failed(val message: String) : HostFrame

    /** Says that a quiet request still runs. */
    data object Alive : HostFrame
}

/** Sees and uses the apps on this computer's screen. */
internal interface HostScreen {
    suspend fun observe(app: String, query: String?): JsonElement

    suspend fun act(app: String, actions: List<ScreenAction>): JsonElement

    /** Lets go of keys and mouse, and ends what drives the screen. */
    suspend fun close()
}

/**
 * Does what the server asks of this computer, while the person allows it. Which bot may do what is for the
 * server's approvals to say, before a request is sent; what is refused here is what no request may do.
 *
 * [close] is the switch going off: it stops everything at once and nothing starts after it.
 */
internal class HostRunner(
    private val root: Path,
    private val userHome: Path,
    private val terminal: Terminal,
    private val files: UserFiles,
    private val facts: FolderFacts,
    private val screen: HostScreen,
    private val shell: String = System.getenv("SHELL")?.takeIf { it.isNotEmpty() } ?: "/bin/sh",
    private val aliveMillis: Long = 30_000,
    /** Live sessions; null where there are none. */
    private val live: LiveDevice? = null,
    /** Whose computer this is to the server now, which a permission has to be for. */
    private val home: () -> LiveHome? = { null },
) : HostAnswers {
    private class Work(val pool: HostPool, val botId: String, val runId: String?, val command: Boolean) {
        val stopped = CompletableDeferred<Unit>()
    }

    private val active = mutableSetOf<Work>()
    private var closed = false

    /** Whether anything is being done for a bot. */
    val working: Boolean get() = synchronized(active) { active.any { it.pool == HostPool.WORK } }

    /**
     * Answers one request through [send], which may take its time. Cancelling this stops the request, and then
     * nothing more is sent.
     */
    override suspend fun answer(input: JsonElement, send: suspend (HostFrame) -> Unit) = answer(input, send, waitedMillis = 0)

    /**
     * As above, for a request that already waited [waitedMillis] of its time for the person. It is taken on only
     * if [admitIf] still says so then, decided at the same moment as a stop finds what to end.
     */
    suspend fun answer(input: JsonElement, send: suspend (HostFrame) -> Unit, waitedMillis: Long, admitIf: () -> Boolean = { true }) {
        val request = readRequest(input) ?: return send(HostFrame.Failed("Local computer request is invalid"))
        val work = Work(request.pool, request.botId, request.runId, request is HostRequest.Execute)
        val refusal = admit(work, admitIf)
        if (refusal != null) return send(HostFrame.Failed(refusal))
        try {
            val end = coroutineScope {
                var end: HostFrame = HostFrame.Failed(STOPPED)
                val doing: Job = launch(start = CoroutineStart.LAZY) { end = done(request, work, send) }
                val stop = launch { work.stopped.await().also { doing.cancel() } }
                val deadline = launch { delay((request.deadlineMillis - waitedMillis).coerceAtLeast(0).milliseconds).also { doing.cancel() } }
                val alive = launch {
                    while (true) {
                        delay(aliveMillis.milliseconds)
                        send(HostFrame.Alive)
                    }
                }
                doing.start()
                doing.join()
                listOf(stop, deadline, alive).forEach { it.cancel() }
                end
            }
            currentCoroutineContext().ensureActive()
            send(end)
        } finally {
            synchronized(active) { active -= work }
        }
    }

    /** Stops everything at once: commands, copies, and the hold on keys and mouse. Nothing starts after it. */
    fun close() {
        synchronized(active) { closed = true }
        stopWork { true }
        terminal.close()
        files.abortAll()
    }

    override fun dropCopies() = files.abortAll()

    private suspend fun done(request: HostRequest, work: Work, send: suspend (HostFrame) -> Unit): HostFrame = try {
        dispatch(request, work) { value ->
            currentCoroutineContext().ensureActive()
            send(HostFrame.Value(value))
        }
        HostFrame.Done
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // A file closed under the work that was stopped says so in its own way.
        currentCoroutineContext().ensureActive()
        HostFrame.Failed(textForServer(e))
    }

    private fun admit(work: Work, admitIf: () -> Boolean): String? = synchronized(active) {
        val same = active.count { (it.pool == HostPool.PROBE) == (work.pool == HostPool.PROBE) }
        val room = when (work.pool) {
            HostPool.PROBE -> MAX_PROBES
            HostPool.WORK -> MAX_WORK
            // Stopping something always finds a place while commands fill the rest.
            HostPool.STOP -> MAX_WORK + KEPT_FOR_STOPPING
        }
        when {
            closed || !admitIf() -> STOPPED
            same >= room -> "Local computer is busy. Try again shortly."
            else -> null.also { active += work }
        }
    }

    /** As a stop of [botId] leaves its folder: its commands fail until it is made again. */
    fun markStopped(botId: String) = folderOf(botId).markStopped()

    private fun folderOf(botId: String) = BotFolder(root.resolve("desktop-computers").resolve(keyOf(botId)))

    private fun keyOf(botId: String) = MessageDigest.getInstance("SHA-256").digest(botId.toByteArray()).hex()

    private fun stopWork(which: (Work) -> Boolean) = synchronized(active) { active.filter(which) }.forEach { it.stopped.complete(Unit) }

    private suspend fun dispatch(request: HostRequest, work: Work, give: suspend (JsonElement) -> Unit) {
        val key = keyOf(request.botId)
        // Built from the bot's id alone. No request names a folder of its own to work from.
        val folder = folderOf(request.botId)
        when (request) {
            is HostRequest.Provision -> {
                val fresh = onDisk { folder.open() }
                give(
                    buildJsonObject {
                        put("id", "desktop-$key")
                        put("botId", request.botId)
                        put("kind", "desktop")
                        put("providerRef", "host:$key")
                        put("fresh", fresh)
                    },
                )
            }
            is HostRequest.Prepare -> give(JsonNull)
            is HostRequest.IsRunning -> give(JsonPrimitive(onDisk { folder.running }))
            is HostRequest.Environment -> give(
                buildJsonObject {
                    put("platform", "darwin")
                    put("home", userHome.toString())
                    put("shell", shell)
                    put("capabilities", buildJsonArray { add(JsonPrimitive("copyUserFile")) })
                },
            )
            is HostRequest.Execute -> {
                check(onDisk { folder.running }) { "stopped" }
                terminal.run(folder.home, request.command, request.runId) { give(it.toJson()) }
            }
            is HostRequest.CancelRunWork -> {
                stopWork { it.command && it.botId == request.botId && it.runId == request.targetRunId }
                terminal.stop(folder.home, request.targetRunId)
                give(JsonNull)
            }
            is HostRequest.Stop, is HostRequest.Destroy -> {
                stopWork { it !== work && it.botId == request.botId && it.pool != HostPool.PROBE }
                terminal.stop(folder.home)
                onDisk { folder.markStopped() }
                give(JsonNull)
            }
            is HostRequest.Snapshot -> give(
                buildJsonObject {
                    put("id", "desktop-snap-desktop-$key")
                    put("createdAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString())
                },
            )
            is HostRequest.ExportWorkspace -> folder.export { path, content, executable ->
                give(
                    buildJsonObject {
                        put("path", path)
                        put("content", content.base64())
                        put("executable", executable)
                    },
                )
            }
            is HostRequest.WorkspaceDirectories -> when (val ask = request.directories) {
                is DirectoriesRequest.Ensure -> onDisk { folder.makeFolders(ask.paths) }.also { give(JsonNull) }
                DirectoriesRequest.ListAll -> give(JsonArray(onDisk { folder.listFolders() }.map(::JsonPrimitive)))
                is DirectoriesRequest.Remove -> onDisk { folder.removeFolders(ask.parent, ask.names) }.also { give(JsonNull) }
            }
            is HostRequest.ListFiles -> give(JsonArray(onDisk { folder.list(request.path) }.map { it.toJson() }))
            is HostRequest.ReadFile -> give(JsonPrimitive(onDisk { folder.read(request.path, request.maxBytes ?: MAX_FILE_BYTES) }.base64()))
            is HostRequest.WriteFile -> onDisk { folder.write(request.file.path, request.file.content.fromBase64(), request.file.executable) }.also { give(JsonNull) }
            is HostRequest.StatUserFile -> give(onDisk { files.stat(request.path, request.hashMaxBytes, request.realPath) }.toJson())
            is HostRequest.ReadUserFile -> give(JsonPrimitive(onDisk { files.read(request) }.base64()))
            is HostRequest.ResolveUserFileTarget -> {
                val target = onDisk { files.target(request.path, request.createParents) }
                give(
                    buildJsonObject {
                        put("path", target.path.toString())
                        put("exists", target.exists)
                        put("missingFolders", target.missingFolders)
                    },
                )
            }
            is HostRequest.WriteUserFile -> onDisk { files.write(request, request.data.fromBase64()) }.also { give(JsonNull) }
            is HostRequest.CommitUserFile -> {
                val path = onDisk { files.commit(request) }
                give(buildJsonObject { put("path", path.toString()) })
            }
            is HostRequest.AbortUserFile -> onDisk { files.abort(request.path, request.transferId) }.also { give(JsonNull) }
            is HostRequest.FactProbe -> give(facts.read(request.probe)?.let(::JsonPrimitive) ?: JsonNull)
            is HostRequest.ScreenObserve -> {
                give(if (request.liveGrant != null) observeLive(request) else screen.observe(request.app.trim(), request.query?.trim()))
            }
            is HostRequest.ScreenAct -> {
                if (request.liveGrant != null) return give(actLive(request))
                if (request.snapshot != null || request.ask != null || request.actions.any { it is ScreenAction.Fill }) throw HostRefusal(NO_LIVE)
                placeMissing(request.actions)?.let { throw HostRefusal(it) }
                give(screen.act(request.app.trim(), request.actions))
            }
            is HostRequest.ScreenCheck -> give(JsonPrimitive(live?.check(caller(request, request.liveGrant, request.liveCall), home(), request.app, request.cannotSwitchTo) == true))
            is HostRequest.ScreenSession -> give(sessionLive(request) ?: JsonNull)
            is HostRequest.ScreenAnswer -> give(JsonPrimitive(live?.answer(caller(request, request.liveGrant, request.liveCall), home(), request.needsYes) == true))
            is HostRequest.ScreenWatch -> live?.watch(caller(request, request.liveGrant, request.liveCall), home(), request.app, request.snapshot, give)
            is HostRequest.BrowserEgressStatus -> give(JsonNull)
            is HostRequest.BrowserEgress -> throw UnsupportedOperationException()
        }
    }

    private fun caller(request: HostRequest, grant: String?, call: LiveCallRef?) = LiveCaller(grant, call?.callId, request.botId, call?.spaceId)

    private suspend fun observeLive(request: HostRequest.ScreenObserve): JsonElement =
        liveOrRefusal { live?.observe(caller(request, request.liveGrant, request.liveCall), home(), request.app, request.query?.trim()) }

    /** One action, as the view it was chosen in is gone after it. */
    private suspend fun actLive(request: HostRequest.ScreenAct): JsonElement {
        val action = request.actions.singleOrNull() ?: throw HostRefusal("One action at a time in Live Assist.")
        return liveOrRefusal { live?.act(caller(request, request.liveGrant, request.liveCall), home(), request.app, request.snapshot, action, request.ask) }
    }

    /** Starts the session, or goes on in another app. The server may also name that by a kind of its own, which is never one of this Mac's windows. */
    private suspend fun sessionLive(request: HostRequest.ScreenSession): JsonElement? {
        val caller = caller(request, request.liveGrant, request.liveCall)
        val to = request.switchTo?.takeIf { it != JsonNull } ?: return live?.session(caller, home())
        return try {
            live?.switch(caller, home(), (to as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.length in 1..MAX_SWITCH_NAME })
        } catch (_: LiveRefused) {
            null
        } catch (_: ComputerUseException) {
            null
        }
    }

    /** The server knows some of these words again, and shows the bot the others. */
    private suspend fun liveOrRefusal(step: suspend () -> JsonElement?): JsonElement = try {
        step()
    } catch (refused: LiveRefused) {
        throw HostRefusal(
            when (refused.why) {
                LiveRefusal.Private -> "Private window."
                LiveRefusal.Person -> "The person paused Live Assist. Wait until they go on, then look again."
                LiveRefusal.Password -> "Passwords can't be filled in here. The person types it."
                LiveRefusal.Command -> "This command could destroy the computer, so it is blocked."
                LiveRefusal.NotAllowed -> "This is not possible in this session, or the person has to answer first."
                else -> "The window changed."
            },
        )
    } catch (_: ComputerUseException) {
        null
    } ?: throw HostRefusal(NO_LIVE)

    private suspend fun <T> onDisk(work: () -> T): T = runInterruptible(Terminal.threads, work)

    private fun placeMissing(actions: List<ScreenAction>): String? = actions.withIndex().firstNotNullOfOrNull { (index, action) ->
        when {
            action is ScreenAction.Click && action.element == null && (action.x == null || action.y == null) -> "actions.$index: click needs an element or both x and y."
            action is ScreenAction.Scroll && action.element == null && (action.x == null) != (action.y == null) -> "actions.$index: scroll needs both x and y when targeting a point."
            else -> null
        }
    }

    private companion object {
        const val MAX_WORK = 16
        const val KEPT_FOR_STOPPING = 4
        const val MAX_PROBES = 16
        const val MAX_SWITCH_NAME = 120
        const val NO_LIVE = "Select the app again to start live control."

        fun CommandEvent.toJson(): JsonObject = buildJsonObject {
            when (this@toJson) {
                is CommandEvent.Out -> put("type", "stdout").also { put("data", text) }
                is CommandEvent.Err -> put("type", "stderr").also { put("data", text) }
                is CommandEvent.Exit -> put("type", "exit").also { put("code", code) }
            }
        }

        fun FolderEntry.toJson(): JsonObject = buildJsonObject {
            put("path", path)
            put("kind", if (directory) "dir" else "file")
            put("size", size)
            if (!directory) put("executable", executable)
        }

        fun UserFile.toJson(): JsonObject = buildJsonObject {
            put("path", path)
            put("size", size)
            put("version", version)
            sha256?.let { put("sha256", it) }
        }

        fun ByteArray.base64(): String = Base64.getEncoder().encodeToString(this)

        fun String.fromBase64(): ByteArray {
            val bytes = try {
                Base64.getDecoder().decode(this)
            } catch (_: IllegalArgumentException) {
                throw HostRefusal("Local computer request is invalid")
            }
            if (bytes.size > MAX_FILE_BYTES) throw FileTooLarge(MAX_FILE_BYTES.toLong())
            return bytes
        }
    }
}
