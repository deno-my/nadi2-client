package com.nadi2.client.data.computers

import kotlin.time.Instant

/** What a bot's cloud computer is doing. */
enum class ComputerState {
    STOPPED, STARTING, RUNNING, ASLEEP, FAILED;

    companion object {
        /** A word this app does not know shows as a stopped computer, which can be started. */
        internal fun of(wire: String?): ComputerState = when (wire) {
            "booting" -> STARTING
            "running" -> RUNNING
            "suspended" -> ASLEEP
            "error" -> FAILED
            else -> STOPPED
        }
    }
}

/** Until when a computer is kept from going to sleep by itself. */
sealed interface Awake {
    /** The server cannot keep this one awake. */
    data object Unavailable : Awake

    data object Automatic : Awake

    data class Until(val time: Instant) : Awake
}

/** One bot's computer, as the server has it. */
data class ComputerStatus(
    val botId: String,
    /** Null until the computer was started once. */
    val computerId: String? = null,
    /** The bot's own, not the one the bots of its Space share. */
    val own: Boolean = false,
    val state: ComputerState = ComputerState.STOPPED,
    /** A person controls it, here or elsewhere. */
    val personInControl: Boolean = false,
    /** The bot waits for the person to do something on it. */
    val needsPerson: Boolean = false,
    val screenAvailable: Boolean = false,
    /** The screen's shape, as width over height. */
    val screenShape: Float = DEFAULT_SHAPE,
    /** Another bot of the Space that works on the shared computer now. */
    val busyBot: String? = null,
    val diskFullPercent: Int? = null,
    val awake: Awake = Awake.Unavailable,
    /** It is a computer of the person's own, whose screen is in front of them. */
    val personsOwn: Boolean = false,
    /** Another person controls it. */
    val controlledByOther: Boolean = false,
    /** Its system can be rebuilt, which also puts back the last save. */
    val canRebuild: Boolean = false,
    val restoreBlocked: Boolean = false,
    val restartUnavailable: Boolean = false,
    /** The server lets this person erase it, though not at every moment. */
    val mayErase: Boolean = false,
    /** Nothing is saved of it: it was never saved, or it was erased. */
    val empty: Boolean = false,
) {
    val canRestart: Boolean get() = computerId != null && !personsOwn && !controlledByOther && !restartUnavailable && state != ComputerState.STOPPED

    val canRestore: Boolean get() = computerId != null && !personsOwn && !controlledByOther && !restoreBlocked && busyBot == null && !(state == ComputerState.FAILED && empty)

    val canErase: Boolean get() = computerId != null && mayErase && !personsOwn && !controlledByOther

    /** Its screen can be looked at now. */
    val showsScreen: Boolean get() = state == ComputerState.RUNNING && screenAvailable && !personsOwn

    companion object {
        const val DEFAULT_SHAPE = 16f / 10f
    }
}

/** Control of a computer, which ends by itself when this app stops saying that the person is there. */
data class ControlLease(val id: String)

/** How long a computer can be kept awake, in hours; 0 goes back to automatic sleep. */
val AWAKE_HOURS: List<Int> = listOf(1, 4, 8, 24)
