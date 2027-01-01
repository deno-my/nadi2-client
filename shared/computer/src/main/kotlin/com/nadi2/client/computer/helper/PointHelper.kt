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
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
 * Pointing by way of a session of its own of the app's helper, so a bot at work does not hold up the pointer. Whoever
 * asks sets the time limit: an answer that comes later is left, and the next question waits until it came, so the
 * session never has two.
 */
class PointHelper internal constructor(
    private val stuckAfter: Duration,
    private val shared: SharedHelper,
    private val log: (String) -> Unit = {},
) : PointReader {
    /** [log] gets a line for each picture that was not taken, with the helper's word for why, how long it took and how large it is. */
    constructor(shared: SharedHelper, log: (String) -> Unit) : this(3.seconds, shared, log)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asking = Mutex()

    // Changed only by who holds [asking], and read by [SharedHelper] too.
    @Volatile private var helper: HelperSession? = null
    @Volatile private var last: Deferred<HelperAnswer>? = null
    @Volatile private var asked = TimeSource.Monotonic.markNow()

    /** Nothing was asked for a while, as with an answer that is being read. All that is lost then is the app to go back to. */
    private val isSpare: Boolean get() = last?.isActive != true && asked.elapsedNow() > SPARE_AFTER

    override suspend fun begin(): PointRefusal? {
        val ran = helper?.isAlive == true
        val refusal = front()
        if (refusal != PointRefusal.NO_PERMISSION) return refusal
        // macOS tells a program that already runs the answer from when it started, so a new helper can know more.
        // And one that may not read the screen is kept for nobody.
        val wasNew = leave()?.isNew == true && !ran
        if (wasNew) return refusal
        return front(renew = true).also { if (it == PointRefusal.NO_PERMISSION) leave() }
    }

    private suspend fun front(renew: Boolean = false): PointRefusal? = ask("front", JsonObject(emptyMap()), renew).let { if (it?.ok == null) refusalIn(it) else null }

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

    override suspend fun take(area: ScreenBox, layers: List<Long>): PointTaken {
        val began = TimeSource.Monotonic.markNow()
        var why = "given up"
        try {
            val (taken, said) = picture(area, layers)
            why = said
            return taken
        } finally {
            if (why.isNotEmpty()) log("Point and Ask: no picture of ${area.width} by ${area.height}, $why after ${began.elapsedNow().inWholeMilliseconds} ms")
        }
    }

    /** With the helper's word for why there is none, which is empty for a picture. */
    private suspend fun picture(area: ScreenBox, layers: List<Long>): Pair<PointTaken, String> = withContext(Dispatchers.Default) {
        val answer = ask("area", buildJsonObject {
            put("x", area.x)
            put("y", area.y)
            put("width", area.width)
            put("height", area.height)
            putJsonArray("layers") { layers.forEach { add(JsonPrimitive(it)) } }
        })
        val taken = answer?.ok ?: return@withContext PointTaken.Refused(refusalIn(answer)) to (answer?.error?.code ?: "no helper")
        try {
            helperJson.decodeFromJsonElement<WireArea>(taken).toTaken() to ""
        } catch (_: IllegalArgumentException) {
            PointTaken.Refused(PointRefusal.UNREADABLE) to "not understood"
        }
    }

    override suspend fun restore() {
        // Only the one that was asked at the beginning knows where to go back to.
        if (helper?.isAlive != true) return
        ask("restore", JsonObject(emptyMap()))
    }

    override suspend fun end() = withContext(NonCancellable) {
        val old = asking.withLock { helper.also { helper = null; last = null } }
        // Nobody waits for it, and whoever points again meanwhile gets another session.
        if (old != null) scope.launch { old.stop() }
    }

    /** Null when the helper could not be started or stopped by itself; the next question starts another. */
    private suspend fun ask(method: String, params: JsonObject, renew: Boolean = false): HelperAnswer? = try {
        asking.withLock {
            val stuck = helper.takeIf { last?.isActive == true && asked.elapsedNow() > stuckAfter }
            if (stuck != null) last = null
            last?.join()
            val running = helper?.takeIf { it.isAlive && it !== stuck } ?: join(renew)
            // It gets a while to end by itself, which nobody waits for. One that cannot takes the helper with it.
            if (stuck != null) scope.launch { stuck.stop() }
            asked = TimeSource.Monotonic.markNow()
            running.send(method, params).also { last = it }
        }.await()
    } catch (_: ComputerUseException) {
        null
    }

    /** Kept before anything can be cancelled, as a session that nobody knows would hold the helper for good. */
    private suspend fun join(renew: Boolean): HelperSession = withContext(NonCancellable) { shared.session(renew) { isSpare }.also { helper = it } }

    /** Returns the one that ended, once it has. */
    private suspend fun leave(): HelperSession? = asking.withLock {
        val old = helper
        helper = null
        last = null
        old?.also { it.stop() }
    }

    private companion object {
        val SPARE_AFTER = 5.seconds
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
