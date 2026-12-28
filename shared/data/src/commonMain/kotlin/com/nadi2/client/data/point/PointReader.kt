package com.nadi2.client.data.point

import kotlin.math.max
import kotlin.math.min

/** A place on the screens, in points from the top left of the first one. */
data class ScreenPlace(val x: Double, val y: Double)

data class ScreenBox(val x: Int, val y: Int, val width: Int, val height: Int) {
    val area: Long get() = max(0, width).toLong() * max(0, height)

    operator fun contains(place: ScreenPlace) = place.x >= x && place.y >= y && place.x < x + width && place.y < y + height

    /** The part of it that is in [other]; null when there is none. */
    fun within(other: ScreenBox): ScreenBox? {
        val left = max(x, other.x)
        val top = max(y, other.y)
        val right = min(x + width, other.x + other.width)
        val bottom = min(y + height, other.y + other.height)
        return if (right > left && bottom > top) ScreenBox(left, top, right - left, bottom - top) else null
    }
}

/** One thing on the screen, as its app describes it. [role] is the system's own word for its kind. */
class PointedElement(val role: String, val name: String = "", val value: String = "", val description: String = "", val box: ScreenBox? = null)

/** What is at a place: the thing itself first in [elements], then what it is inside of. Its texts are of other apps, so none of it is logged. */
class PointedAt(
    val processId: Long,
    val app: String,
    val windowTitle: String,
    val window: ScreenBox,
    val elements: List<PointedElement>,
    val pageTitle: String? = null,
    val pageUrl: String? = null,
)

/** Why a thing cannot be picked. */
enum class PointRefusal {
    PASSWORD,

    /** A private browser window, or a password manager. */
    PRIVATE,

    /** Its text looks like a password or a key. */
    SECRET,

    /** It is this app's own window. */
    OWN_WINDOW,
    LOCKED,

    /** The system does not let this app read the screen. */
    NO_PERMISSION,

    /** It cannot be told which window is on top. */
    UNCLEAR,

    /** The app did not answer in time, or what it said is of no use. */
    UNREADABLE,

    /** It has no text. A bot would need a picture of it, which cannot be sent yet. */
    NOTHING_TO_READ,
}

sealed interface PointAnswer {
    class Seen(val at: PointedAt) : PointAnswer

    data class Refused(val why: PointRefusal) : PointAnswer

    /** There is no window there. */
    data object Nothing : PointAnswer
}

/** Reads what a person points at in other apps. It throws nothing: what goes wrong is [PointRefusal.UNREADABLE]. */
interface PointReader {
    /** Gets ready and remembers the app in front, before this app opens anything over it. Null when pointing can start. */
    suspend fun begin(): PointRefusal?

    /** What is at [place], below this app's own windows with the numbers in [layers]. */
    suspend fun at(place: ScreenPlace, layers: List<Long>): PointAnswer

    /** Goes back to the app that was in front, unless it still is or the person went to another. */
    suspend fun restore()
}
