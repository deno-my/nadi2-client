package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.computers.ComputerAsker
import com.nadi2.client.ui.computers.ComputerWarning
import com.nadi2.client.ui.computers.LocalBotComputer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow

/** A computer that only looks like one: nothing runs, and nothing asks the system. */
private class ShownComputer(state: BotComputerState, override val systemVersion: Int = 14) : BotComputer {
    override val state = MutableStateFlow(state)
    override fun turnOn() = Unit
    override fun turnOff() = Unit
    override fun allow(question: ComputerQuestion) = Unit
    override fun refuse(question: ComputerQuestion) = Unit
    override fun putOff(question: ComputerQuestion) = Unit
    override fun openSettings(permission: ComputerPermission) = Unit
    override suspend fun watchPermissions() = awaitCancellation()
}

/** Settings, Computers on a Mac: off, the question before it is on, and the permissions it needs. */
internal fun computerShots(shot: (screen: String, malay: Boolean, computer: BotComputer, interact: (ImageComposeScene) -> Unit) -> Unit) {
    val off = BotComputerState(on = false, allowed = emptySet())
    val on = off.copy(on = true, connected = true)
    fun page(name: String, state: BotComputerState, systemVersion: Int = 14, malay: Boolean = false, then: (ImageComposeScene) -> Unit = {}) = shot(name, malay, ShownComputer(state, systemVersion)) {
        it.press(if (malay) "Komputer" else "Computers")
        it.settle(millis = 400)
        then(it)
    }
    page("computers-1-toggle-off", off)
    page("computers-2-warning", off) { it.turn(0) }
    page("computers-3-warning-ticked", off) { it.turn(0); it.turn(-1) }
    page("computers-4-permissions-needed", on)
    page("computers-5-ready", on.copy(allowed = ComputerPermission.entries.toSet()))
    page("computers-6-macos-27", on.copy(allowed = setOf(ComputerPermission.ACCESSIBILITY)), systemVersion = 27)
    page("computers-7-offline", on.copy(connected = false, problem = ComputerProblem.OFFLINE))
    page("computers-8-malay-warning", off, malay = true) { it.turn(0) }
    page("computers-9-malay-permissions", on, systemVersion = 27, malay = true)
}

/** Presses the switch, or with -1 the last thing that can be ticked, which is the question's box. */
private fun ImageComposeScene.turn(index: Int) {
    val all = nodes().filter { SemanticsProperties.ToggleableState in it.config && SemanticsActions.OnClick in it.config }
    (if (index < 0) all.last() else all[index]).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    settle(millis = 700)
}

@Composable
internal fun WithComputer(computer: BotComputer, content: @Composable () -> Unit) = CompositionLocalProvider(LocalBotComputer provides computer, content = content)

/** The made-up bot that asks, with the purple of the chat it works in. */
internal const val ASKING_BOT = "Rexi"
internal const val ASKING_BOT_LONG = "Rexi the very thorough Downloads, Desktop and Documents tidier for the whole family"

/** A Mac chat where the person asked for something on this computer and the bot is at work on it. */
internal val ASKING_CHAT = CardScreen(
    FakeBots.TRAVEL, "Can you tidy up my Downloads folder?",
    listOf(said("Sure. I will look at what is in Downloads first, then sort it into folders by type.")), status = "running",
)

/**
 * Mockups, not behaviour: the warning a bot's first request would open over the chat it works in.
 * Nothing asks for the computer here; the dialog is drawn over the chat as the request would show it.
 */
internal fun botAsksShots(shot: (screen: String, name: String, malay: Boolean, interact: (ImageComposeScene) -> Unit) -> Unit) {
    shot("bot-asks-1", ASKING_BOT, false) { it.settle(millis = 600) }
    shot("bot-asks-2-ticked", ASKING_BOT, false) { it.settle(millis = 600); it.turn(-1) }
    shot("bot-asks-3-malay", ASKING_BOT, true) { it.settle(millis = 600) }
    shot("bot-asks-4-long-name", ASKING_BOT_LONG, false) { it.settle(millis = 600) }
}

/** [content] with the warning over it, as a bot called [name] asks. */
@Composable
internal fun BotAsks(name: String, content: @Composable () -> Unit) {
    content()
    Nadi2Dialog({}) { ComputerWarning(onTurnOn = {}, onDismiss = {}, asker = ComputerAsker(FakeBots.TRAVEL, name, FakeBots.TRAVEL_COLOR)) }
}
