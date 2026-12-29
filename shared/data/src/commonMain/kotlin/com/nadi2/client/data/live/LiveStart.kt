package com.nadi2.client.data.live

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlinx.coroutines.flow.Flow

/** Why nothing was done, or for a long text, nothing after the piece before. */
enum class LiveRefusal {
    /** The window closed. */
    Closed,

    /** Its app was started again, also when it got the old process number. */
    Restarted,

    /** It could not be brought to the front, or something is over the place. */
    NotInFront,

    /** The place, control or window is not in the chosen window. */
    Outside,

    /** What it was based on changed. Look again. */
    Changed,

    /** It cannot be told for certain which window or control is meant. */
    Unclear,
    Private,
    Password,

    /** It is a window of this app. */
    OwnWindow,
    Locked,

    /** The command would destroy the computer. */
    Command,

    /** This session stays in its window. */
    NotAllowed,
    NoPermission,

    /** Bots cannot use this computer now: it is off, or without a line to the server. */
    NotConnected,

    /** The person moved the mouse meanwhile. */
    Person,
    Stopped,

    /** The person did not speak, type or click for so long that the session ended. */
    Silent,

    /** Also when it cannot be known whether it would be allowed. */
    Failed,
}

/**
 * The window a person chose to start in. [window], [processId] and [processStartedMillis] name it for good, and nothing
 * else is used to find it. The rest is only to show, and is of another app, so none of it is logged.
 */
data class LiveTarget(
    val window: Long,
    val processId: Long,
    val processStartedMillis: Long,
    val app: String,
    val title: String,
    val box: ScreenBox,
    /** The clicked place from the window's corner. A hint, which allows nothing. */
    val spot: ScreenPlace? = null,
    /** It is not on the screen, but still comes to the front. */
    val hidden: Boolean = false,
)

sealed interface LiveLook {
    data class Seen(val target: LiveTarget) : LiveLook

    data class Refused(val why: LiveRefusal) : LiveLook
}

/** What a person says yes to: [switching] is the box as it was at that moment. */
data class LiveYes(val target: LiveTarget, val botId: String, val spaceId: String?, val switching: Boolean)

/**
 * The permission for one live session, only ever in memory. [secret] goes to nobody but the server's request to start,
 * and [hash] is what a ticket is asked with. Not a data class, so that a log of it says nothing.
 */
class LiveGrant(val secret: String, val hash: String, /** Names the call it is for. */ val callId: String)

sealed interface LiveAnswer {
    class Given(val grant: LiveGrant) : LiveAnswer

    /** Its title is another one than the person read, so nothing was allowed. */
    data class Changed(val target: LiveTarget) : LiveAnswer

    data class Refused(val why: LiveRefusal) : LiveAnswer
}

/** Why a permission is over. Not [began] when no session came of it. */
data class LiveEnd(val why: LiveRefusal, val began: Boolean)

/**
 * This computer's side of starting Live Assist. It reads the app, title and place of a window and nothing else until
 * [allow]. It throws nothing: what goes wrong is a [LiveRefusal].
 */
interface LiveStart {
    /** Gets ready to choose a window; null when it is. */
    suspend fun begin(): LiveRefusal?

    /** The window at [place], below this app's own windows with the numbers in [layers]. */
    suspend fun at(place: ScreenPlace, layers: List<Long>): LiveLook

    /** The window the person works in, when that is certain. */
    suspend fun inFront(): LiveLook

    /** The same window as it is now, and never another one. */
    suspend fun again(target: LiveTarget): LiveLook

    /** Makes the permission, after one more look at the window. Only the person's own press of Allow may call it. */
    suspend fun allow(yes: LiveYes): LiveAnswer

    /** Forgets what was chosen. Does nothing to what was allowed. */
    fun leave()

    /** Ends what was allowed, session or not, at once and without the network. */
    fun end()

    /** Hears of each permission that ended in any other way than by [end]. */
    val ended: Flow<LiveEnd>
}
