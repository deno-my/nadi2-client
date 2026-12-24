package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ComputerUseLimits
import com.nadi2.client.computer.ComputerUsePermissions
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** [ComputerUseBackend] over our own helper program. The rules about the window are kept there, next to the input. */
class HelperBackend internal constructor(
    private val helper: HelperProcess,
    private val callTimeoutMillis: Long = 20_000,
) : ComputerUseBackend {
    private val acting = Mutex()
    private val closed = AtomicBoolean()
    private var target: Long? = null

    /** The process, for the pilot to look at from outside. */
    internal val processId: Long get() = helper.pid

    override val limits = ComputerUseLimits(canLimitToOneApp = true)

    override suspend fun permissions(): ComputerUsePermissions {
        val status = ask<WireStatus>("status")
        return ComputerUsePermissions(status.screenRecording, status.accessibility)
    }

    override suspend fun windows(): List<DesktopWindow> = ask<WireWindows>("windows").windows.map { it.toWindow() }

    override suspend fun open(window: DesktopWindow) = acting.withLock {
        target = null
        val opened = call<WireTarget>("open") {
            put("window", window.id)
            put("pid", window.processId)
            put("started_ms", window.processStartedMillis)
        }
        target = opened.target
    }

    /** How the helper judged each window of the target's app. For the pilot: only a helper started with `--explain` answers. */
    internal suspend fun explainWindows(): WireExplained = askTarget("explain") {}

    override suspend fun readControls(since: Long?): UiTree = askTarget<WireControls>("controls") {
        since?.let { put("since", it) }
    }.toTree()

    override suspend fun screenshot(maxWidth: Int, quality: Int, since: Long?, window: DesktopWindow?): Screenshot {
        val picture = askTarget<WireScreenshot>("screenshot") {
            put("max_width", maxWidth)
            put("quality", quality)
            since?.let { put("since", it) }
            window?.let { put("window", it.id) }
        }
        if (picture.unchanged) return Screenshot.Unchanged(picture.frame)
        return Screenshot.Image(picture.frame, picture.width, picture.height, Base64.getDecoder().decode(picture.jpeg))
    }

    override suspend fun press(control: UiControl) = act("press") { control(control) }

    override suspend fun setText(control: UiControl, text: String) = act("fill") {
        control(control)
        put("text", text)
    }

    override suspend fun pick(menu: UiControl, item: String) = act("pick") {
        control(menu)
        put("item", item)
    }

    override suspend fun click(target: ClickTarget, button: MouseButton, double: Boolean) = act("click") {
        put("frame", target.frame)
        when (target) {
            is ClickTarget.InImage -> {
                put("x", target.x)
                put("y", target.y)
                putJsonArray("image") {
                    add(JsonPrimitive(target.imageWidth))
                    add(JsonPrimitive(target.imageHeight))
                }
            }
            is ClickTarget.OnScreen -> {
                put("x", target.point.x)
                put("y", target.point.y)
            }
        }
        put("button", button.name.lowercase())
        put("double", double)
    }

    override suspend fun type(text: String) = act("type") { put("text", text) }

    override suspend fun hotkey(keys: List<String>) = act("hotkey") {
        putJsonArray("keys") { keys.forEach { add(JsonPrimitive(it)) } }
    }

    override suspend fun scroll(at: ScreenPoint, clicks: Int) = act("scroll") {
        put("x", at.x)
        put("y", at.y)
        put("clicks", clicks)
    }

    /** Does not wait for a running call, so it can be used to stop one. */
    override suspend fun releaseAll() {
        call<JsonObject>("cancel")
    }

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) helper.stop()
    }

    private fun JsonObjectBuilder.control(control: UiControl) = putJsonObject("control") {
        put("id", control.id)
        put("role", control.role)
        put("name", control.name)
        putJsonArray("bounds") {
            val bounds = control.bounds
            listOf(bounds.x, bounds.y, bounds.width, bounds.height).forEach { add(JsonPrimitive(it)) }
        }
    }

    private suspend fun act(method: String, params: JsonObjectBuilder.() -> Unit) {
        askTarget<JsonObject>(method, params)
    }

    private suspend inline fun <reified T> ask(method: String): T = acting.withLock { call(method) }

    private suspend inline fun <reified T> askTarget(method: String, crossinline params: JsonObjectBuilder.() -> Unit): T =
        acting.withLock {
            val number = target ?: throw ComputerUseException.Refused("No window is open", RefusalReason.Other)
            call(method) {
                put("target", number)
                params()
            }
        }

    private suspend inline fun <reified T> call(method: String, params: JsonObjectBuilder.() -> Unit = {}): T {
        val answer = exchange(method, buildJsonObject(params))
        return try {
            helperJson.decodeFromJsonElement<T>(answer)
        } catch (e: IllegalArgumentException) {
            // Without the cause: its message quotes the answer, which can hold what is on the screen.
            throw ComputerUseException.Failed("The driver's answer to $method was not understood (${e::class.simpleName})")
        }
    }

    /** Sends one request and waits for its end. When this is cancelled, it returns once the helper has stopped. */
    private suspend fun exchange(method: String, params: JsonObject): JsonObject {
        if (closed.get()) throw ComputerUseException.NotRunning("The driver was closed")
        val waiting = helper.send(method, params)
        val answer = try {
            withTimeoutOrNull(callTimeoutMillis) { waiting.await() }
        } catch (e: CancellationException) {
            stopCall()
            throw e
        }
        if (answer == null) {
            stopCall()
            throw ComputerUseException.Failed("$method took too long and was stopped")
        }
        answer.error?.let { throw it.toException() }
        return answer.ok ?: throw ComputerUseException.Failed("The driver gave no answer to $method")
    }

    /** The helper answers a cancel after the call it stopped. One that does not is ended, so that nothing goes on unseen. */
    private suspend fun stopCall() = withContext(NonCancellable) {
        ignoringFailure {
            val stopped = helper.send("cancel", JsonObject(emptyMap()))
            withTimeoutOrNull(CANCEL_MILLIS) { stopped.await() } ?: close()
        }
    }

    companion object {
        private const val CANCEL_MILLIS = 5_000L

        /** Set to `true` to allow the driver at all. For developers; nothing in the app sets or reads it yet. */
        const val DEV_FLAG = "nadi2.computerUse.dev"

        /** Starts the helper at [binary], or returns null while [DEV_FLAG] is off. */
        suspend fun startIfEnabled(binary: Path): HelperBackend? {
            if (System.getProperty(DEV_FLAG) != "true") return null
            return start(listOf(binary.toString()))
        }

        internal suspend fun start(command: List<String>, callTimeoutMillis: Long = 20_000): HelperBackend {
            val backend = HelperBackend(HelperProcess.start(command), callTimeoutMillis)
            try {
                val spoken = backend.ask<WireStatus>("status").protocol
                if (spoken != HELPER_PROTOCOL) {
                    throw ComputerUseException.NotRunning("The driver speaks version $spoken, not $HELPER_PROTOCOL")
                }
            } catch (e: Throwable) {
                backend.close()
                throw e
            }
            return backend
        }
    }
}
