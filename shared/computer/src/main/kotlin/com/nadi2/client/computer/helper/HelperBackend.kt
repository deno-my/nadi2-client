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
import com.nadi2.client.computer.live.LiveRefused
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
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
    private val helper: HelperSession,
    private val callTimeoutMillis: Long = 20_000,
) : ComputerUseBackend {
    private val acting = Mutex()
    private val closed = AtomicBoolean()
    private var target: Long? = null

    /** The process, for the pilot to look at from outside. */
    internal val processId: Long get() = helper.pid

    /** See [HelperSession.noticed]. */
    internal val noticed: Channel<String> get() = helper.noticed

    /** See [HelperSession.presses]. */
    internal val presses: Channel<Long> get() = helper.presses

    override val limits = ComputerUseLimits(canLimitToOneApp = true)

    override val running: Boolean get() = !closed.get() && helper.isAlive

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

    override suspend fun bringForward() = act("forward") {}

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

    /** Opens a window as the live one: the helper keeps to it, under its stricter rules, until this driver is closed. */
    internal suspend fun openLive(window: Long, process: Long, startedMillis: Long, switching: Boolean = false) = acting.withLock {
        target = call<WireTarget>("open", ::LiveRefused) {
            put("window", window)
            put("pid", process)
            put("started_ms", startedMillis)
            put("live", true)
            if (switching) put("switching", true)
        }.target
    }

    /** Goes on in another window, for a live session that was opened with switching. */
    internal suspend fun switchLive(window: Long, process: Long, startedMillis: Long) = acting.withLock {
        target = call<WireTarget>("switch", ::LiveRefused) {
            put("target", target)
            put("window", window)
            put("pid", process)
            put("started_ms", startedMillis)
        }.target
    }

    /** A call for Live Assist, whose refusals are told apart by [LiveRefused.why]. [ofTarget] when it is about the open window. */
    internal suspend inline fun <reified T> live(method: String, ofTarget: Boolean = true, crossinline params: JsonObjectBuilder.() -> Unit = {}): T = acting.withLock {
        call(method, ::LiveRefused) {
            if (ofTarget) put("target", target)
            params()
        }
    }

    internal fun JsonObjectBuilder.control(control: UiControl) = putJsonObject("control") {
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

    private suspend inline fun <reified T> call(method: String, noinline refusal: (HelperError) -> Exception = HelperError::toException, params: JsonObjectBuilder.() -> Unit = {}): T {
        val answer = exchange(method, buildJsonObject(params), refusal)
        return try {
            helperJson.decodeFromJsonElement<T>(answer)
        } catch (e: IllegalArgumentException) {
            // Without the cause: its message quotes the answer, which can hold what is on the screen.
            throw ComputerUseException.Failed("The driver's answer to $method was not understood (${e::class.simpleName})")
        }
    }

    /** Sends one request and waits for its end. When this is cancelled, it returns once the helper has stopped. */
    private suspend fun exchange(method: String, params: JsonObject, refusal: (HelperError) -> Exception): JsonObject {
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
            throw ComputerUseException.TimedOut("$method took too long and was stopped")
        }
        answer.error?.let { throw refusal(it) }
        return answer.ok ?: throw ComputerUseException.Failed("The driver gave no answer to $method")
    }

    /** The helper answers a cancel after the call it stopped. One that does not is ended for all who use it, so that nothing goes on unseen. */
    private suspend fun stopCall() = withContext(NonCancellable) {
        ignoringFailure {
            val stopped = helper.send("cancel", JsonObject(emptyMap()))
            val answer = withTimeoutOrNull(CANCEL_MILLIS) { stopped.await() }
            if (answer == null && closed.compareAndSet(false, true)) helper.giveUp()
        }
    }

    companion object {
        private const val CANCEL_MILLIS = 5_000L

        /** Starts a helper of its own at [binary], which is only for asking what the system allows. Two that take pictures block each other. */
        suspend fun start(binary: Path): HelperBackend = start(listOf(binary.toString()))

        internal suspend fun start(command: List<String>, callTimeoutMillis: Long = 20_000): HelperBackend =
            start(SharedHelper { HelperProcess.start(command) }, callTimeoutMillis)

        /** A session of [helper]. Only for work on the screen that the person allowed. */
        internal suspend fun start(helper: SharedHelper, callTimeoutMillis: Long = 20_000): HelperBackend {
            val (joined, isAllowed) = join(helper, callTimeoutMillis, renew = false)
            if (isAllowed || joined.helper.isNew) return joined
            // macOS tells a program that already runs the answer from when it started, so a new one can know more.
            joined.close()
            return join(helper, callTimeoutMillis, renew = true).first
        }

        /** With whether the system allows it all that it needs. */
        private suspend fun join(helper: SharedHelper, callTimeoutMillis: Long, renew: Boolean): Pair<HelperBackend, Boolean> {
            var backend: HelperBackend? = null
            try {
                // Kept before anything can be cancelled, as a session that nobody knows would hold the helper for good.
                withContext(NonCancellable) { backend = HelperBackend(helper.session(renew), callTimeoutMillis) }
                val status = checkNotNull(backend).ask<WireStatus>("status")
                if (status.protocol != HELPER_PROTOCOL) {
                    throw ComputerUseException.NotRunning("The driver speaks version ${status.protocol}, not $HELPER_PROTOCOL")
                }
                return checkNotNull(backend) to (status.screenRecording && status.accessibility)
            } catch (e: Throwable) {
                backend?.close()
                throw e
            }
        }
    }
}
