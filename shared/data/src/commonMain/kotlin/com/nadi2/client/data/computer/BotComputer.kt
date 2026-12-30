package com.nadi2.client.data.computer

import kotlinx.coroutines.flow.StateFlow

/** What the system asks the person to allow before a bot can use the screen. */
enum class ComputerPermission {
    SCREEN_RECORDING,
    ACCESSIBILITY,

    /** What reading the Mac's Messages needs. */
    FULL_DISK_ACCESS,
}

/** Why bots cannot reach this computer although it is on. */
enum class ComputerProblem {
    /** No connection to the server. It is tried again by itself. */
    OFFLINE,

    /** The server takes no more computers until the account's address is verified. */
    VERIFY_EMAIL,

    /** The account has as many computers as it can have. */
    TOO_MANY,
}

/** A bot asks to use this computer, and its request waits for the person. [id] tells one question from the next. */
data class ComputerQuestion(val botId: String, val id: Int)

data class BotComputerState(
    /** Whether the person lets bots use this computer; null until it is known whose choice counts. False also before they chose. */
    val on: Boolean? = null,
    /** Whether bots can reach it now. Never while it is not on. */
    val connected: Boolean = false,
    /** Why bots cannot reach it, while it is on. */
    val problem: ComputerProblem? = null,
    /** What the system allows so far. Null until it was asked. */
    val allowed: Set<ComputerPermission>? = null,
    /** A bot's request that waits, for the person who never chose; it stays until they answer or close it. */
    val question: ComputerQuestion? = null,
    /** Whether the person also lets bots read and send in the Mac's Messages. Only while it is on. */
    val messages: Boolean = false,
)

/**
 * This computer, for the bots of the person signed in: its terminal, its files and its screen together.
 * Nothing runs until the person allows it, on this device and for their account. Until they chose either way,
 * a bot can ask. It says nothing about which bot may do what: the server asks the person about that as always.
 */
interface BotComputer {
    val state: StateFlow<BotComputerState>

    /**
     * What the server calls this computer for the person signed in, also while it is off. Null while it is not
     * paired, or where that is not known.
     */
    val serverId: String? get() = null

    /** The system's major version, which decides what it calls the two permissions. */
    val systemVersion: Int

    /** Only once the person has read and accepted what it means. Lets what a bot asked meanwhile go ahead. */
    fun turnOn()

    /** Allow, in the question a bot opened: as [turnOn], while that question is still the one asked. */
    fun allow(question: ComputerQuestion)

    /** Cancel, in that question: off for good, and bots can no longer ask. */
    fun refuse(question: ComputerQuestion)

    /** The question closed without an answer: what waits is refused, and nothing is kept. */
    fun putOff(question: ComputerQuestion)

    /** Stops at once whatever a bot is doing here. */
    fun turnOff()

    /** The computer's own apps for bots, such as its Calendar; null where bots get none. */
    val apps: ComputerApps? get() = null

    /** Whether bots may also use the Mac's Messages, a choice of its own that starts off each time this is turned on. */
    fun letMessages(on: Boolean) = Unit

    /** Has the system list this app, and opens the page of its settings where the person allows it. */
    fun openSettings(permission: ComputerPermission)

    /**
     * Keeps [BotComputerState.allowed] up to date until it is cancelled. The system can keep it from an app that runs that
     * it may now record the screen. With [screen] that is found out all the same, which takes longer.
     */
    suspend fun watchPermissions(screen: Boolean = true)
}
