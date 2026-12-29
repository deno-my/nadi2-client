package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointPicture
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.PointedAt
import com.nadi2.client.data.point.PointedElement
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Pointing by way of a helper of its own, as one helper does one thing at a time and a bot at work would hold up
 * the pointer. It starts with the first time of pointing and ends with the app. Whoever asks sets the time limit:
 * an answer that comes later is left, and the next question waits until it came, so the helper never has two.
 */
class PointHelper internal constructor(
    private val stuckAfter: Duration = 3.seconds,
    private val start: suspend () -> HelperProcess,
) : PointReader {
    constructor(binary: Path) : this(start = { HelperProcess.start(listOf(binary.toString())) })

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asking = Mutex()
    private var helper: HelperProcess? = null
    private var last: Deferred<HelperAnswer>? = null
    private var asked = TimeSource.Monotonic.markNow()

    override suspend fun begin(): PointRefusal? {
        val ran = helper != null
        val refusal = front()
        if (refusal != PointRefusal.NO_PERMISSION || !ran) return refusal
        // macOS tells a program that already runs the answer from when it started, so a new helper can know more.
        asking.withLock { leave() }
        return front()
    }

    private suspend fun front(): PointRefusal? = ask("front", JsonObject(emptyMap())).let { if (it?.ok == null) refusalIn(it) else null }

    override suspend fun at(place: ScreenPlace, layers: List<Long>): PointAnswer = withContext(Dispatchers.Default) {
        val answer = ask("point", buildJsonObject {
            put("x", place.x)
            put("y", place.y)
            putJsonArray("layers") { layers.forEach { add(JsonPrimitive(it)) } }
        })
        val seen = answer?.ok ?: return@withContext if (answer?.error?.code == "not_found") PointAnswer.Nothing else PointAnswer.Refused(refusalIn(answer))
        try {
            PointAnswer.Seen(helperJson.decodeFromJsonElement<WirePoint>(seen).toPointedAt())
        } catch (_: IllegalArgumentException) {
            PointAnswer.Refused(PointRefusal.UNREADABLE)
        }
    }

    override suspend fun take(area: ScreenBox, layers: List<Long>): PointTaken = withContext(Dispatchers.Default) {
        val answer = ask("area", buildJsonObject {
            put("x", area.x)
            put("y", area.y)
            put("width", area.width)
            put("height", area.height)
            putJsonArray("layers") { layers.forEach { add(JsonPrimitive(it)) } }
        })
        val taken = answer?.ok ?: return@withContext PointTaken.Refused(refusalIn(answer))
        try {
            helperJson.decodeFromJsonElement<WireArea>(taken).toTaken()
        } catch (_: IllegalArgumentException) {
            PointTaken.Refused(PointRefusal.UNREADABLE)
        }
    }

    override suspend fun restore() {
        ask("restore", JsonObject(emptyMap()))
    }

    /** Null when the helper could not be started or stopped by itself; the next question starts another. */
    private suspend fun ask(method: String, params: JsonObject): HelperAnswer? = try {
        asking.withLock {
            if (last?.isActive == true && asked.elapsedNow() > stuckAfter) leave()
            last?.join()
            val running = helper?.takeIf { it.isAlive } ?: start().also { helper = it }
            asked = TimeSource.Monotonic.markNow()
            running.send(method, params).also { last = it }
        }.await()
    } catch (_: ComputerUseException) {
        null
    }

    private fun leave() {
        val old = helper ?: return
        helper = null
        last = null
        // It gets a while to end by itself, which nobody waits for.
        scope.launch { old.stop() }
    }
}

/** Why [answer] says nothing of use. */
private fun refusalIn(answer: HelperAnswer?): PointRefusal = when (answer?.error?.code) {
    "protected" -> PointRefusal.PASSWORD
    "private" -> PointRefusal.PRIVATE
    "secret" -> PointRefusal.SECRET
    "own_window" -> PointRefusal.OWN_WINDOW
    "locked" -> PointRefusal.LOCKED
    "no_permission" -> PointRefusal.NO_PERMISSION
    "no_recording" -> PointRefusal.NO_RECORDING
    "ambiguous" -> PointRefusal.UNCLEAR
    else -> PointRefusal.UNREADABLE
}

@Serializable
private class WirePoint(val pid: Long, val app: String, val title: String, val bounds: List<Int>, val elements: List<WireElement>, val page: WirePage? = null) {
    fun toPointedAt() = PointedAt(
        pid, app, title, bounds.toBox(), elements.map { PointedElement(it.role, it.name, it.value, it.description, it.bounds?.toBox()) },
        pageTitle = page?.title?.ifEmpty { null }, pageUrl = page?.url?.ifEmpty { null },
    )
}

@Serializable
private class WireArea(val png: String, val width: Int, val height: Int, val app: String? = null, val pid: Long? = null, val title: String? = null, val page: WirePage? = null) {
    fun toTaken() = PointTaken.Picture(
        PointPicture(Base64.decode(png), width, height), app, pid, title,
        pageTitle = page?.title?.ifEmpty { null }, pageUrl = page?.url?.ifEmpty { null },
    )
}

@Serializable
private class WireElement(val role: String, val name: String = "", val value: String = "", val description: String = "", val bounds: List<Int>? = null)

@Serializable
private class WirePage(val title: String = "", val url: String = "")

private fun List<Int>.toBox(): ScreenBox {
    require(size == 4) { "there are $size bounds, not 4" }
    return ScreenBox(this[0], this[1], this[2], this[3])
}
