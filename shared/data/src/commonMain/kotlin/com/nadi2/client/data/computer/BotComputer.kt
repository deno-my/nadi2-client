package com.nadi2.client.data.computer

import kotlinx.coroutines.flow.StateFlow

/** What the system asks the person to allow before a bot can use the screen. */
enum class ComputerPermission { SCREEN_RECORDING, ACCESSIBILITY }

/** Why bots cannot reach this computer although it is on. */
enum class ComputerProblem {
    /** No connection to the server. It is tried again by itself. */
    OFFLINE,

    /** The server takes no more computers until the account's address is verified. */
    VERIFY_EMAIL,

    /** The account has as many computers as it can have. */
    TOO_MANY,
}

data class BotComputerState(
    /** Whether the person lets bots use this computer; null until it is known whose choice counts. */
    val on: Boolean? = null,
    /** Whether bots can reach it now. Never while it is off. */
    val connected: Boolean = false,
    val problem: ComputerProblem? = null,
    /** What the system allows so far. Null until it was asked. */
    val allowed: Set<ComputerPermission>? = null,
)

/**
 * This computer, for the bots of the person signed in: its terminal, its files and its screen together.
 * It is off until the person turns it on, on this device and for their account. It says nothing about which
 * bot may do what: the server asks the person about that as always.
 */
interface BotComputer {
    val state: StateFlow<BotComputerState>

    /** The system's major version, which decides what it calls the two permissions. */
    val systemVersion: Int

    /** Only once the person has read and accepted what it means. */
    fun turnOn()

    /** Stops at once whatever a bot is doing here. */
    fun turnOff()

    /** Has the system list this app, and opens the page of its settings where the person allows it. */
    fun openSettings(permission: ComputerPermission)

    /** Keeps [BotComputerState.allowed] up to date until it is cancelled. */
    suspend fun watchPermissions()
}
