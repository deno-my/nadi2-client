package com.nadi2.client.data.live

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlinx.coroutines.flow.StateFlow

enum class LiveDoing {
    Working,
    Listening,

    /** A question is open, or the person has to type a password. */
    NeedsYou,

    /** The person took over. Only [LiveSession.resume] goes on. */
    Paused,
}

/** What the bot did or could not do, told from the action itself and never from what a model said. The names are of another app, so none of it is logged. */
sealed interface LiveNote {
    /** [name] is null for something without one. */
    data class Clicked(val name: String?, val app: String) : LiveNote

    data class Changed(val name: String, val from: String, val to: String) : LiveNote

    /** Also for what is not repeated here, such as a card number. */
    data class Filled(val name: String?, val app: String) : LiveNote

    data class Pressed(val key: String, val app: String) : LiveNote

    data class Scrolled(val app: String) : LiveNote

    data class Switched(val app: String) : LiveNote

    /** The person did not let it leave its window. [app] is what was asked for; null when that is no name. */
    data class CannotSwitch(val app: String?) : LiveNote

    data object Password : LiveNote

    /** The person used the mouse or the keyboard. */
    data class TookOver(val byMouse: Boolean) : LiveNote
}

/** Why the person is asked. */
enum class LiveAsk {
    Buys,

    /** It cannot be told whether it buys. */
    MayBuy,

    /** It enters a card's number, date or code. */
    CardDetails,
}

/** The one thing a yes is for. The names are of the window. */
sealed interface LiveStep {
    data class Click(val name: String?) : LiveStep

    data class Fill(val name: String?) : LiveStep

    data class Press(val key: String) : LiveStep
}

/** The question before anything is bought. What is in it was read from the window by this app; null is what was not found there. */
data class LiveQuestion(
    val number: Long,
    val ask: LiveAsk,
    val item: String?,
    val total: String?,
    val seller: String?,
    val step: LiveStep,
    val app: String,
    /** What would be used, for the pointer to rest on. */
    val box: ScreenBox?,
)

/** The person's own yes to one [LiveQuestion]. Only their press of Allow once may make it. */
class LiveOnce(val question: Long)

/** A running session, as its bar shows it. */
data class LiveNow(
    val yes: LiveYes,
    /** The window it is in, from the window itself; null after that one closed. */
    val place: LiveTarget?,
    val doing: LiveDoing,
    val note: LiveNote? = null,
    val question: LiveQuestion? = null,
    /** It ends within a minute, unless the person speaks, types or clicks. */
    val endsSoon: Boolean = false,
)

/** What this app draws over the other apps while a session runs, as the session uses it. */
interface LiveScreen {
    /** Has the bot's pointer glide to [at], resting on [field] when it is one, and returns once it is there. */
    suspend fun pointTo(at: ScreenPlace, field: ScreenBox?)

    /** A click was made at exactly this place. */
    fun clicked(at: ScreenPlace)

    /** Something else was done here: typing in [field], or scrolling. */
    fun used(at: ScreenPlace, field: ScreenBox?)

    fun hidePointer()

    /** Whether the person's mouse is over the bar or a question. */
    fun isOverOurs(): Boolean
}

/** The session that runs, for its bar. All of it works without a network. */
interface LiveSession {
    /** Null while none runs. */
    val now: StateFlow<LiveNow?>

    /** What is drawn meanwhile; null while nothing is. */
    var screen: LiveScreen?

    /** Clicks go through this app's own windows with these numbers, to what is below them. */
    suspend fun letThrough(layers: List<Long>)

    /** The person goes on after a pause, with a fresh look at the window. Does nothing to a question. */
    fun resume()

    /** The person said something, so the time without them starts again. For the line that hears them, and for nothing else. */
    fun spoke() = Unit

    /** Lets the one action of the question be done, once and within seconds. */
    fun allow(yes: LiveOnce)

    /** Takes the question away, also when the person speaks. Nothing is bought. */
    fun deny()

    /** Stop: ends the session at once, also in the middle of an action. */
    fun stop()
}
