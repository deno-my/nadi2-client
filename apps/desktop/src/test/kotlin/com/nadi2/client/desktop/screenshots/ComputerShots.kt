package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.data.computer.AccountPlace
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerApps
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computer.ComputerProblem
import com.nadi2.client.data.computer.ComputerQuestion
import com.nadi2.client.data.computer.EventDraft
import com.nadi2.client.data.computer.EventRepeat
import com.nadi2.client.data.computer.EventTiming
import com.nadi2.client.data.computer.MessagesChat
import com.nadi2.client.data.computer.ReminderDue
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.pointask.KeyChord
import com.nadi2.client.ui.pointask.PointAsk
import com.nadi2.client.ui.pointask.PointAskNeed
import com.nadi2.client.ui.pointask.PointAskState
import kotlin.time.Instant
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow

/** A computer that only looks like one: nothing runs, and nothing asks the system. */
private class ShownComputer(state: BotComputerState, override val systemVersion: Int = 14, override val apps: ComputerApps? = null, /** The app's window, where a shot has the person leave it and come back. */ val window: ShownWindow? = null) : BotComputer {
    override val state = MutableStateFlow(state)
    override fun turnOn() = Unit
    override fun turnOff() = Unit
    override fun allow(question: ComputerQuestion) = Unit
    override fun refuse(question: ComputerQuestion) = Unit
    override fun putOff(question: ComputerQuestion) = Unit
    override fun openSettings(permission: ComputerPermission) = Unit
    override suspend fun watchPermissions(screen: Boolean) = awaitCancellation()
}

/** A window that is in front, or not. */
private class ShownWindow {
    private var front by mutableStateOf(true)

    @Composable
    fun In(content: @Composable () -> Unit) {
        val window = LocalWindowInfo.current
        val shown = remember(window) {
            object : WindowInfo by window {
                override val isWindowFocused get() = front
            }
        }
        CompositionLocalProvider(LocalWindowInfo provides shown, content = content)
    }

    /** The person opens the system's settings for the last permission shown, and comes back without having allowed it. */
    fun openAndComeBack(scene: ImageComposeScene, malay: Boolean) {
        val open = if (malay) "Buka" else "Open"
        scene.nodes().last { node -> SemanticsActions.OnClick in node.config && node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == open } }
            .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        scene.settle(millis = 300)
        front = false
        scene.settle(millis = 300)
        front = true
        // Longer than the app waits for the system's answer.
        scene.settle(millis = 2_600)
    }
}

/** A bot asks [question] of the apps, of which there are none. */
private class ShownApps(private val question: AppQuestion? = null) : ComputerApps {
    override val deviceKey = "mac-v1:made-up"
    override suspend fun open(botId: String, accessServed: Boolean) = true
    override suspend fun serve(transport: AppApiTransport, botId: String, accessServed: Boolean, current: () -> Boolean, ask: suspend (AppQuestion) -> Boolean) {
        question?.let { ask(it) }
    }
}

/** Settings, Computers on a Mac whose bots can use its own apps: the warning, and Messages with its own switch. */
internal fun macAppsShots(shot: (screen: String, malay: Boolean, computer: BotComputer, interact: (ImageComposeScene) -> Unit) -> Unit) {
    val screen = setOf(ComputerPermission.SCREEN_RECORDING, ComputerPermission.ACCESSIBILITY)
    val on = BotComputerState(on = true, connected = true, allowed = screen)
    val off = BotComputerState(on = false, allowed = emptySet())
    fun page(name: String, state: BotComputerState, malay: Boolean = false, then: (ImageComposeScene) -> Unit = {}) = shot(name, malay, ShownComputer(state, 26, ShownApps())) {
        it.press(if (malay) "Komputer" else "Computers")
        it.settle(millis = 400)
        then(it)
    }
    for (malay in listOf(false, true)) {
        val end = if (malay) "-malay" else ""
        page("mac-apps-1-warning$end", off, malay) { it.turn(0) }
        page("mac-apps-2-on$end", on, malay)
        page("mac-apps-3-messages$end", on.copy(messages = true), malay)
    }
    page("mac-apps-4-messages-allowed", on.copy(messages = true, allowed = ComputerPermission.entries.toSet()))
}

/** What a bot asks of the Mac's apps, over the chat it works in. */
internal fun appQuestionShots(shot: (screen: String, malay: Boolean, computer: BotComputer) -> Unit) {
    val iCloud = AccountPlace("Family", "iCloud")
    val aina = MessagesChat("Aina", listOf("+60 12-345 6789"))
    val event = AppQuestion.AddEvent(
        iCloud,
        EventDraft("Dentist for Aina", EventTiming(false, "2027-01-12T09:30:00+08:00", "2027-01-12T10:15:00+08:00", "Asia/Kuala_Lumpur"), "Klinik Aman, Bangsar", "Bring the insurance card.", EventRepeat("weekly", 2, 4)),
    )
    val long = (1..14).joinToString("\n\n") { "$it. Day $it in Penang: breakfast at the market, a walk by the sea, and dinner near the hotel." }
    val asked = listOf(
        "01-calendars" to AppQuestion.ShareCalendars,
        "02-events" to AppQuestion.ReadEvents(iCloud, Instant.parse("2027-01-10T16:00:00Z"), Instant.parse("2027-01-17T16:00:00Z")),
        "03-add-event" to event,
        "04-lists" to AppQuestion.ShareReminderLists,
        "05-reminders" to AppQuestion.ReadReminders(AccountPlace("Shopping", "iCloud")),
        "06-add-reminder" to AppQuestion.AddReminder(AccountPlace("Shopping", "iCloud"), "Buy sunscreen", "Two bottles, SPF 50.", ReminderDue("2027-01-14T18:00:00+08:00", "Asia/Kuala_Lumpur")),
        "07-complete-reminder" to AppQuestion.CompleteReminder(AccountPlace("Shopping", "iCloud"), "Buy sunscreen"),
        "08-search-notes" to AppQuestion.SearchNotes("Penang"),
        "09-read-note" to AppQuestion.ReadNote(AccountPlace("Travel", "iCloud"), "Penang packing list"),
        "10-add-note" to AppQuestion.AddNote(AccountPlace("Notes", "iCloud"), "Penang packing list", "Sunscreen\nCharger\nRaincoat"),
        "11-contacts" to AppQuestion.SearchContacts("Aina"),
        "12-search-mail" to AppQuestion.SearchMail(false, "booking"),
        "13-read-mail" to AppQuestion.ReadMail("Work", false, "Your booking in George Town", "Hotel Seri <stay@example.com>"),
        "14-draft-mail" to AppQuestion.DraftMail(listOf("stay@example.com"), listOf("aina@example.com"), "Late check-in on 14 January", "Hello,\n\nWe arrive at about 11 pm. Is a late check-in possible?\n\nThank you,\nAina"),
        "15-location" to AppQuestion.ShareLocation,
        "16-read-messages" to AppQuestion.ReadMessages(null, 20),
        "17-read-chat" to AppQuestion.ReadMessages(aina, 10),
        "18-send-message" to AppQuestion.SendMessage(aina, "We land at 9 pm. See you at the hotel!"),
        "19-long-draft" to AppQuestion.DraftMail(listOf("aina@example.com"), emptyList(), "Two weeks in Penang", long),
    )
    val on = BotComputerState(on = true, connected = true, messages = true)
    for ((name, question) in asked) {
        shot("app-asks-$name", false, ShownComputer(on, 26, ShownApps(question)))
        shot("app-asks-$name-malay", true, ShownComputer(on, 26, ShownApps(question)))
    }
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

/** Settings, Computers, Point and Ask, which the app itself still hides. */
internal fun pointAskShots(shot: (screen: String, malay: Boolean, computer: BotComputer, pointAsk: PointAsk, interact: (ImageComposeScene) -> Unit) -> Unit) {
    val on = PointAskState(on = true)
    val controlP = KeyChord(35, "P", control = true, option = true)
    val all = ComputerPermission.entries.toSet()
    fun page(name: String, state: PointAskState, allowed: Set<ComputerPermission> = all, opens: Boolean = true, bots: Boolean = false, systemVersion: Int = 26, comesBack: Boolean = false) {
        for (malay in listOf(false, true)) {
            val window = if (comesBack) ShownWindow() else null
            shot("point-ask-$name${if (malay) "-malay" else ""}", malay, ShownComputer(BotComputerState(on = bots, connected = bots, allowed = allowed), systemVersion, window = window), ShownPointAsk(state)) {
                it.press(if (malay) "Komputer" else "Computers")
                it.settle(millis = 400)
                if (opens) it.press(if (malay) "Tunjuk dan Tanya" else "Point and Ask")
                it.settle(millis = 400)
                window?.openAndComeBack(it, malay)
            }
        }
    }
    page("0-computers", on, opens = false)
    page("0a-computers-on", on, opens = false, bots = true, systemVersion = 27)
    page("0b-computers-off", on, opens = false, systemVersion = 27)
    page("0c-computers-off-missing", on, allowed = emptySet(), opens = false, systemVersion = 27)
    page("0d-computers-hint", on, allowed = emptySet(), opens = false, systemVersion = 27, comesBack = true)
    page("1-off", PointAskState())
    page("2-on", on.copy(inMenuBar = true))
    page("3-arrived", on.copy(shortcut = controlP, arrived = true, inMenuBar = true))
    page("4-refused", on.copy(shortcut = controlP, refused = true), allowed = emptySet())
    page("5-choosing", on.copy(listening = true))
    page("6-too-plain", on.copy(listening = true, tooPlain = true))
    page("8-needs-accessibility", on.copy(needs = PointAskNeed.ACCESSIBILITY), allowed = emptySet())
    page("8b-hint", on, allowed = emptySet(), systemVersion = 27, comesBack = true)
    page("9-needs-bot", on.copy(needs = PointAskNeed.BOT))
    page("7-not-set", on.copy(shortcut = null), allowed = setOf(ComputerPermission.ACCESSIBILITY))
}

/** The offer beside the chats and the setup it opens, each step by step. */
internal fun pointSetupShots(shot: (screen: String, malay: Boolean, computer: BotComputer, pointAsk: PointAsk, interact: (ImageComposeScene) -> Unit) -> Unit) {
    val accessibility = setOf(ComputerPermission.ACCESSIBILITY)
    val controlP = KeyChord(35, "P", control = true, option = true, shift = true)
    /** With [allows] the permission is missing at first, and the person allows it while the setup is open. */
    fun step(name: String, allowed: Set<ComputerPermission>, then: PointAskState? = null, opens: Boolean = true, systemVersion: Int = 26, allows: Boolean = false, comesBack: Boolean = false) {
        for (malay in listOf(false, true)) {
            val pointAsk = ShownPointAsk(PointAskState(offered = true), then)
            val window = if (comesBack) ShownWindow() else null
            val computer = ShownComputer(BotComputerState(on = false, allowed = allowed), systemVersion, window = window)
            shot("point-setup-$name${if (malay) "-malay" else ""}", malay, computer, pointAsk) {
                it.settle(millis = 600)
                if (opens) it.press(if (malay) "Sediakan" else "Set up")
                it.settle(millis = 600)
                window?.openAndComeBack(it, malay)
                if (allows) {
                    computer.state.value = BotComputerState(on = false, allowed = accessibility)
                    it.settle(millis = 600)
                    if (then != null) it.press(if (malay) "Teruskan" else "Continue")
                }
                it.settle(millis = 600)
            }
        }
    }
    val on = PointAskState(on = true)
    step("1-offer", emptySet(), opens = false)
    step("2-permissions", emptySet())
    step("2b-permissions-macos27", emptySet(), systemVersion = 27)
    step("2c-hint-macos27", emptySet(), systemVersion = 27, comesBack = true)
    step("3-allowed", emptySet(), allows = true)
    step("4-try", accessibility, on)
    step("4a-try-after-permission", emptySet(), on, allows = true)
    step("4b-choosing", accessibility, on.copy(listening = true, tooPlain = true))
    step("4c-refused", accessibility, on.copy(shortcut = controlP, refused = true))
    step("5-works", accessibility, on.copy(arrived = true))
}

/** Stands at [state], or [then] once it is turned on: no shortcut is registered. */
private class ShownPointAsk(state: PointAskState, private val then: PointAskState? = null) : PointAsk {
    override val state = MutableStateFlow(state)
    override fun turn(on: Boolean) {
        if (then != null) state.value = then
    }
    override fun putOff() = Unit
    override fun showInMenuBar(shown: Boolean) = Unit
    override fun use(shortcut: KeyChord?) = Unit
    override fun listen() = Unit
    override fun stopListening() = Unit
    override fun check(on: Boolean) = Unit
    override fun begin() = Unit
}

/** Presses the switch, or with -1 the last thing that can be ticked, which is the question's box. */
private fun ImageComposeScene.turn(index: Int) {
    val all = nodes().filter { SemanticsProperties.ToggleableState in it.config && SemanticsActions.OnClick in it.config }
    (if (index < 0) all.last() else all[index]).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    settle(millis = 700)
}

@Composable
internal fun WithComputer(computer: BotComputer, content: @Composable () -> Unit) = CompositionLocalProvider(LocalBotComputer provides computer) {
    (computer as? ShownComputer)?.window?.In(content) ?: content()
}

/** The made-up bot that asks, with the purple of the chat it works in. */
internal const val ASKING_BOT = "Rexi"
internal const val ASKING_BOT_LONG = "Rexi the very thorough Downloads, Desktop and Documents tidier for the whole family"

/** A Mac chat where the person asked for something on this computer and the bot is at work on it. */
internal val ASKING_CHAT = CardScreen(
    FakeBots.TRAVEL, "Can you tidy up my Downloads folder?",
    listOf(said("Sure. I will look at what is in Downloads first, then sort it into folders by type.")), status = "running",
)

/** A computer that stands at [state] and does nothing. */
internal fun shownComputer(state: BotComputerState): BotComputer = ShownComputer(state)

/** A Mac whose person never chose, where the travel bot's request waits: Home opens the question itself. */
internal fun askingComputer(): BotComputer = ShownComputer(BotComputerState(on = false, allowed = emptySet(), question = ComputerQuestion(FakeBots.TRAVEL, 1)))

/** The question a bot's first request opens over the chat it works in, as Home shows it. */
internal fun botAsksShots(shot: (screen: String, name: String, malay: Boolean, interact: (ImageComposeScene) -> Unit) -> Unit) {
    shot("bot-asks-1", ASKING_BOT, false) { it.settle(millis = 600) }
    shot("bot-asks-2-ticked", ASKING_BOT, false) { it.settle(millis = 1_200); it.turn(-1) }
    shot("bot-asks-3-malay", ASKING_BOT, true) { it.settle(millis = 600) }
    shot("bot-asks-4-long-name", ASKING_BOT_LONG, false) { it.settle(millis = 600) }
}
