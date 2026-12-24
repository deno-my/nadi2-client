package com.nadi2.client.desktop

import com.nadi2.client.computer.host.MacBotComputer
import com.nadi2.client.computer.host.MacBotComputerFiles
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.update.MacUpdateSource
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * This Mac for the person's bots, off until they turn it on. Null in an app without the helper: one that runs
 * from Gradle, whose permissions would be those of the terminal it was started from, and on other systems.
 */
internal fun macComputer(session: SessionManager, secrets: SecureStore, preferences: LocalPreferences): MacBotComputer? {
    val bundle = MacUpdateSource.runningBundle() ?: return null
    val helper = helperIn(bundle.toPath()) ?: return null
    // A development build has a folder of its own, as it has settings of its own.
    val root = Path.of(System.getProperty("user.home"), "Library/Application Support", MacUpdateSource.idOf(bundle) ?: return null, "computers")
    val computer = MacBotComputer(session, secrets, preferences, CoroutineScope(SupervisorJob() + Dispatchers.Default), MacBotComputerFiles(root, helper))
    // Every way the app ends comes by here, also signing out of the Mac.
    Runtime.getRuntime().addShutdownHook(Thread(computer::quit))
    return computer
}

private fun helperIn(bundle: Path): Path? = bundle.resolve("Contents/Helpers/nadi2-computer-helper").takeIf(Files::isExecutable)
