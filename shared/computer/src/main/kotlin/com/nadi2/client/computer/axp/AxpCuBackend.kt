package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ComputerUseLimits
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

/**
 * What the driver may do, in the session and as the limit the server is started with. Commands, files,
 * the browser and the voice are left out, and so are holding a key or a mouse button down: a key held
 * by a server that crashes stays held, and no new server knows about it.
 */
internal val AXP_CAPABILITIES = listOf(
    "tool:ui_a11y_invoke",
    "tool:ui_a11y_set_value",
    "tool:ui_click",
    "tool:ui_scroll",
    "tool:ui_type",
    "tool:ui_hotkey",
    "tool:ui_release_all",
)

/** [ComputerUseBackend] over a local `axp-cu-server`. */
class AxpCuBackend internal constructor(
    private val client: AxpCuClient,
    private val exitReason: () -> String?,
    private val stopServer: suspend () -> Unit,
) : ComputerUseBackend {
    private val acting = Mutex()
    private val closed = AtomicBoolean()

    /** The server always reads the front app and captures the whole main screen; it takes no app or window. */
    override val limits = ComputerUseLimits(canLimitToOneApp = false)

    override suspend fun readControls(since: Long?): UiTree = guarded {
        lookAgain()
        try {
            if (since == null) {
                axpJson.decodeFromJsonElement<WireTree>(client.readState("desktop://a11y/compact").value).toTree()
            } else {
                axpJson.decodeFromJsonElement<WireDelta>(client.readState("desktop://a11y/delta?since=$since").value).toTree()
            }
        } catch (e: IllegalArgumentException) {
            throw ComputerUseException.Failed("The driver's list of controls was not understood (${e::class.simpleName})")
        }
    }

    override suspend fun screenshot(maxWidth: Int, quality: Int, since: Long?): Screenshot = guarded {
        lookAgain()
        client.screenshot(maxWidth, quality, since)
    }

    override suspend fun press(control: UiControl) = act("ui_a11y_invoke") { put("node_id", control.id) }

    override suspend fun setText(control: UiControl, text: String) = act("ui_a11y_set_value") {
        put("node_id", control.id)
        put("text", text)
    }

    override suspend fun click(target: ClickTarget, button: MouseButton, double: Boolean) = act("ui_click") {
        when (target) {
            is ClickTarget.InImage -> {
                put("x", target.x)
                put("y", target.y)
                put("coord_space", "image")
                put("image_width", target.imageWidth)
                put("image_height", target.imageHeight)
            }
            is ClickTarget.OnScreen -> {
                put("x", target.point.x)
                put("y", target.point.y)
                put("coord_space", "logical")
            }
        }
        put("button", button.name.lowercase())
        put("double", double)
        put("frame_seq", target.frame)
        put("stale_mode", "strict")
        // Without it the server compares the frame with its own old picture and misses what changed since.
        put("verify_visual", true)
    }

    /** In short pieces: on a Mac the server types a whole text at once, and cancelling could not stop it. */
    override suspend fun type(text: String) = guarded {
        for (piece in pieces(text)) {
            client.run(
                "ui_type",
                buildJsonObject {
                    put("text", piece)
                    // On Windows and Linux the server's own choice pastes some texts, over what the person had copied.
                    put("mode", "keys")
                },
            )
        }
    }

    override suspend fun hotkey(keys: List<String>) = act("ui_hotkey") {
        put("keys", buildJsonArray { keys.forEach { add(JsonPrimitive(it)) } })
    }

    override suspend fun scroll(at: ScreenPoint, clicks: Int) = act("ui_scroll") {
        put("x", at.x)
        put("y", at.y)
        put("coord_space", "logical")
        put("clicks", clicks)
    }

    /** Does not wait for a running call, so it can be used to stop one. */
    override suspend fun releaseAll() {
        client.run("ui_release_all")
    }

    override suspend fun close() {
        if (!closed.compareAndSet(false, true)) return
        withContext(NonCancellable) {
            if (exitReason() == null) {
                letGo()
                ignoringFailure { client.closeSession() }
            }
            try {
                stopServer()
            } finally {
                client.close()
            }
        }
    }

    /** Letting go of everything is also what makes the server drop the picture and the controls it kept. */
    private suspend fun lookAgain() = releaseAll()

    private suspend fun act(capability: String, params: JsonObjectBuilder.() -> Unit) {
        val body: JsonObject = buildJsonObject(params)
        guarded { client.run(capability, body) }
    }

    /** One call at a time, and nothing stays held when it is cancelled or fails. */
    private suspend fun <T> guarded(block: suspend () -> T): T = acting.withLock {
        if (closed.get()) throw ComputerUseException.NotRunning("The driver was closed")
        try {
            block()
        } catch (e: Throwable) {
            val reason = exitReason()
            if (reason != null) throw ComputerUseException.NotRunning(reason, e)
            withContext(NonCancellable) { letGo() }
            throw e
        }
    }

    private suspend fun letGo() {
        ignoringFailure { releaseAll() }
    }

    companion object {
        private const val PIECE = 40

        /** [text] in pieces of about [PIECE] characters, never cut inside one that takes two. */
        internal fun pieces(text: String): List<String> = buildList {
            var start = 0
            while (start < text.length) {
                var end = minOf(start + PIECE, text.length)
                if (end < text.length && text[end - 1].isHighSurrogate()) end++
                add(text.substring(start, end))
                start = end
            }
        }

        /** Set to `true` to allow the driver at all. For developers; nothing in the app sets or reads it yet. */
        const val DEV_FLAG = "nadi2.computerUse.dev"

        /**
         * Starts the server at [binary] and opens a session, or returns null while [DEV_FLAG] is off.
         * [stateDir] is where the app notes the servers it started, to end one it had to leave behind.
         */
        suspend fun startIfEnabled(binary: Path, stateDir: Path): AxpCuBackend? {
            if (System.getProperty(DEV_FLAG) != "true") return null
            return start(listOf(binary.toString()), stateDir)
        }

        internal suspend fun start(command: List<String>, stateDir: Path): AxpCuBackend {
            val sidecar = AxpCuSidecar.start(command, stateDir)
            val client = AxpCuClient(sidecar.port, sidecar.token)
            val backend = AxpCuBackend(client, sidecar::exitReason, sidecar::stop)
            try {
                client.open()
            } catch (e: Throwable) {
                backend.close()
                throw e
            }
            return backend
        }
    }
}
