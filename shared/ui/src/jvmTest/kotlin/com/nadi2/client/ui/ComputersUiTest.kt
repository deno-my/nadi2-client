package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.click
import com.nadi2.client.ui.computers.AppQuestionDialog
import com.nadi2.client.ui.computers.ComputerAsker
import com.nadi2.client.ui.computers.SETTLE_MILLIS
import com.nadi2.client.ui.computers.inItsLines
import com.nadi2.client.ui.computers.inOneLine
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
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
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate

/** Settings, Computers, with a computer that is not one. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ComputersUiTest {
    private class FakeComputer(on: Boolean? = false, override val systemVersion: Int = 14, override val apps: ComputerApps? = null) : BotComputer {
        override val state = MutableStateFlow(BotComputerState(on = on, connected = on == true, allowed = emptySet()))
        val did = mutableListOf<String>()
        var watching = 0

        override fun turnOn() {
            did += "on"
            state.update { it.copy(on = true, connected = true, question = null) }
        }

        override fun turnOff() {
            did += "off"
            state.update { it.copy(on = false, connected = false) }
        }

        fun asks(botId: String = "rexi", id: Int = 1) = state.update { it.copy(question = ComputerQuestion(botId, id)) }

        override fun allow(question: ComputerQuestion) {
            did += "allow ${question.id}"
            state.update { it.copy(on = true, connected = true, question = null) }
        }

        override fun refuse(question: ComputerQuestion) {
            did += "refuse ${question.id}"
            state.update { it.copy(on = false, question = null) }
        }

        override fun putOff(question: ComputerQuestion) {
            did += "put off ${question.id}"
            state.update { it.copy(question = null) }
        }

        override fun openSettings(permission: ComputerPermission) {
            did += "open $permission"
        }

        override fun letMessages(on: Boolean) {
            did += "messages $on"
            state.update { it.copy(messages = on) }
        }

        override suspend fun watchPermissions(screen: Boolean) {
            watching++
            try {
                awaitCancellation()
            } finally {
                watching--
            }
        }
    }

    /** The apps of a computer that has none: a bot asks [question], and what the person says is kept. */
    private class FakeApps(private val question: AppQuestion? = null, private val opens: Boolean = true) : ComputerApps {
        override val deviceKey = "mac-v1:test"
        val said = CopyOnWriteArrayList<Boolean>()

        override suspend fun open(botId: String, accessServed: Boolean) = opens

        override suspend fun serve(transport: AppApiTransport, botId: String, accessServed: Boolean, current: () -> Boolean, ask: suspend (AppQuestion) -> Boolean) {
            if (question != null && said.isEmpty()) said += ask(question)
        }
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    private val language = Locale.getDefault()
    private val focus = FakeFocus()

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
        // The Malay page changed it for the whole program.
        Locale.setDefault(language)
    }

    private val risks = listOf(
        "Bots can run commands, read and change files, and see and control the screen, mouse and keyboard.",
        "Bots can see the windows of apps they use, and the names of other open windows.",
        "If you switch apps while a bot works, it may click or type in the wrong app.",
        "Screenshots of the apps a bot uses are sent to Nadi Bot.",
        "You can turn it off at any time.",
    )
    private val waiting = "Bots can use the terminal and files now. To use the screen, they need both permissions."
    private val ready = "Ready. Bots can use the terminal, files and screen on this computer."
    private val reopen = "Lets bots see the screen. You may need to reopen Nadi Bot after you allow it."

    private fun page(computer: FakeComputer, language: String = "en", appsServed: Boolean = false, check: ComposeUiTest.(ComputersArea) -> Unit) = runComposeUiTest {
        val area = ComputersArea(computer, null, appsServed = appsServed)
        area.open()
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    focus.Window { Column { area.pages().last().content() } }
                    area.Questions()
                }
            }
        }
        check(area)
    }

    /** The page's switch; the warning's box, while it is open, is the last one. */
    private fun ComposeUiTest.switch() = onAllNodes(isToggleable()).onFirst()

    private fun ComposeUiTest.box() = onAllNodes(isToggleable()).onLast()

    private fun ComposeUiTest.missing(text: String) = onNodeWithText(text).assertDoesNotExist()

    @Test
    fun theWarningShowsEachTimeWithItsBoxEmpty() {
        val computer = FakeComputer()
        page(computer) {
            repeat(2) { time ->
                switch().assertIsOff().performClick()
                onNodeWithText("Let bots use this computer?").assertExists()
                risks.forEach { onNodeWithText(it).assertExists() }
                box().assertIsOff()
                onNodeWithText("Allow").assertIsNotEnabled().performClick()
                assertEquals(time * 2, computer.did.size, "it was turned on without the box")
                box().performClick()
                box().assertIsOn()
                onNodeWithText("Allow").assertIsEnabled().performClick()
                missing("Let bots use this computer?")
                switch().assertIsOn().performClick()
                missing("Let bots use this computer?")
            }
        }
        // Turning it off asks nothing.
        assertEquals(listOf("on", "off", "on", "off"), computer.did)
    }

    @Test
    fun cancelledItStaysOffAndTheTickIsNotKept() {
        val computer = FakeComputer()
        page(computer) { area ->
            switch().performClick()
            box().performClick()
            onNodeWithText("Cancel").performClick()
            missing("Let bots use this computer?")
            switch().assertIsOff().performClick()
            box().assertIsOff()
            // Another page of Settings takes the question with it.
            area.leave()
            waitForIdle()
            missing("Let bots use this computer?")
        }
        assertEquals(emptyList(), computer.did)
    }

    @Test
    fun beforeTheServerSaidWhoItIsTheSwitchCannotBePressed() = page(FakeComputer(on = null)) {
        switch().assertIsOff().assertIsNotEnabled()
        missing("Mac permissions")
    }

    @Test
    fun offItAsksForNoPermissions() {
        val computer = FakeComputer()
        page(computer) {
            missing("Mac permissions")
            assertEquals(0, computer.watching)
        }
    }

    @Test
    fun thePermissionsFollowTheSystemByThemselves() {
        val computer = FakeComputer(on = true)
        page(computer) {
            waitForIdle()
            assertEquals(1, computer.watching)
            onNodeWithText(reopen).assertExists()
            onNodeWithText("Lets bots control the mouse and keyboard.").assertExists()
            onNodeWithText(waiting).assertExists()
            onAllNodesWithText("Open")[0].performClick()
            onAllNodesWithText("Open")[1].performClick()
            assertEquals(listOf("open SCREEN_RECORDING", "open ACCESSIBILITY"), computer.did)

            computer.state.update { it.copy(allowed = setOf(ComputerPermission.SCREEN_RECORDING)) }
            waitForIdle()
            onNodeWithText("Lets bots see the screen.").assertExists()
            missing(reopen)
            onNodeWithText("Allowed").assertExists()
            onNodeWithText(waiting).assertExists()

            computer.state.update { it.copy(allowed = ComputerPermission.entries.toSet()) }
            waitForIdle()
            assertEquals(2, onAllNodesWithText("Allowed").fetchSemanticsNodes().size)
            missing("Open")
            onNodeWithText(ready).assertExists()

            switch().performClick()
            waitForIdle()
            assertEquals(0, computer.watching, "it watches while it is off")
        }
    }

    private val hint = "Is Nadi Bot in the list twice? Turn both on. If it is on already, quit Nadi Bot and open it again."

    @Test
    fun aPermissionStillNotSeenAfterOpenHasAHint() = page(FakeComputer(on = true)) {
        focus.leave(this)
        focus.comeBack(this)
        missing(hint)
        // The other permission has a line of its own about opening the app again.
        onAllNodesWithText("Open")[0].performClick()
        focus.leave(this)
        focus.comeBack(this)
        missing(hint)
        onAllNodesWithText("Open")[1].performClick()
        missing(hint)
        focus.leave(this)
        missing(hint)
        focus.comeBack(this)
        onNodeWithText(hint).assertExists()
    }

    private val appsLine = "Bots can use Calendar, Reminders, Notes, Contacts, Mail and your location. You are asked each time."

    @Test
    fun theAppsHaveALineInTheWarningAndMessagesItsOwnSwitch() {
        val computer = FakeComputer(apps = FakeApps())
        page(computer, appsServed = true) {
            onNodeWithText("Covers the terminal, files, screen and this Mac’s apps together.").assertExists()
            missing("Let bots use Messages")
            switch().performClick()
            (risks + appsLine).forEach { onNodeWithText(it).assertExists() }
            box().performClick()
            onNodeWithText("Allow").performClick()
            onNodeWithText("Let bots use Messages").assertExists()
            missing("Full Disk Access")
            val messages = onAllNodes(isToggleable())[1]
            messages.assertIsOff().performClick()
            messages.assertIsOn()
            onNodeWithText("Full Disk Access").assertExists()
            // The screen works without it.
            computer.state.update { it.copy(allowed = setOf(ComputerPermission.SCREEN_RECORDING, ComputerPermission.ACCESSIBILITY)) }
            onNodeWithText(ready).assertExists()
            onNodeWithText("Open").performClick()
            messages.performClick()
            missing("Full Disk Access")
        }
        assertEquals(listOf("on", "messages true", "open FULL_DISK_ACCESS", "messages false"), computer.did)
    }

    @Test
    fun withoutTheAppsOrAServerForThemNothingIsSaidOfThem() {
        for ((apps, served) in listOf(null to true, FakeApps() to false)) page(FakeComputer(on = true, apps = apps), appsServed = served) {
            missing("Let bots use Messages")
            onNodeWithText("Covers the terminal, files and screen together.").assertExists()
            switch().performClick()
            switch().performClick()
            onNodeWithText(risks.first()).assertExists()
            missing(appsLine)
        }
    }

    @Test
    fun thePermissionsHaveTheNamesOfThisMacsSystem() {
        val names = mapOf(
            14 to listOf("Screen Recording", "Accessibility"),
            15 to listOf("Screen & System Audio Recording", "Accessibility"),
            26 to listOf("Screen & System Audio Recording", "Accessibility"),
            27 to listOf("Screen & System Audio Recording", "Device Control and Data Access"),
        )
        for ((version, shown) in names) page(FakeComputer(on = true, systemVersion = version)) {
            shown.forEach { onNodeWithText(it).assertExists("macOS $version") }
            (names.values.flatten().toSet() - shown.toSet()).forEach { missing(it) }
        }
        page(FakeComputer(on = true, systemVersion = 27), language = "ms") {
            onNodeWithText("Benarkan bot menggunakan komputer ini").assertExists()
            onNodeWithText("Rakaman Skrin & Audio Sistem").assertExists()
            onNodeWithText("Kawalan Peranti dan Akses Data").assertExists()
        }
        page(FakeComputer(), language = "ms") {
            switch().performClick()
            onNodeWithText("Bot boleh melihat tetingkap aplikasi yang digunakannya, dan nama tetingkap lain yang terbuka.").assertExists()
            onNodeWithText("Tangkapan skrin aplikasi yang digunakan bot dihantar ke Nadi Bot.").assertExists()
        }
    }

    @Test
    fun whileItCannotBeReachedItDoesNotSayItIsReady() {
        val computer = FakeComputer(on = true)
        page(computer) {
            val problems = mapOf(
                null to "Connecting…",
                ComputerProblem.OFFLINE to "Can’t connect this computer right now. Trying again…",
                ComputerProblem.VERIFY_EMAIL to "Verify your email to connect more computers.",
                ComputerProblem.TOO_MANY to "Remove a computer before adding another.",
            )
            for ((problem, words) in problems) {
                computer.state.update { it.copy(connected = false, problem = problem, allowed = ComputerPermission.entries.toSet()) }
                waitForIdle()
                onNodeWithText(words).assertExists()
                missing(ready)
                missing(waiting)
            }
        }
    }

    private val posted = CopyOnWriteArrayList<String>()

    /** The whole app's home for a person whose one bot waits for an approval. */
    private fun home(computer: BotComputer?, routes: List<ServerRoute> = ServerRoute.entries, test: HomeTest.() -> Unit) = runComposeUiTest {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            if (request.method != HttpMethod.Get) posted += path
            when {
                path == "/openapi.json" -> respond(
                    routes.groupBy({ it.path }, { it.method.lowercase() }).entries.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { (path, methods) -> methods.joinToString(",", "\"$path\":{", "}") { "\"$it\":{}" } },
                    HttpStatusCode.OK, json,
                )
                path == "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"a","spaceId":"home","name":"Writer","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"waiting","updatedAt":"2026-12-24T01:00:00Z"}]}]}""",
                    HttpStatusCode.OK, json,
                )
                path == "/thread" -> respond(
                    """{"threadId":"t","botId":"a","cursor":5,"olderCursor":null,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"a","runId":"r","createdAt":"2026-12-24T01:10:00.000Z","blocks":[$APPROVAL]}],"activeRuns":[{"id":"r","userId":"u1","botId":"a","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-24T01:09:00.000Z"}]}""",
                    HttpStatusCode.OK, json,
                )
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        val signedIn = runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
            session.state.value as SessionState.SignedIn
        }
        setContent {
            CompositionLocalProvider(LocalBotComputer provides computer) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.requiredSize(1000.dp, 700.dp)) { HomeScreen(session, signedIn, start = HomeStart(chatWithBot = "a")) }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(QUESTION).fetchSemanticsNodes().isNotEmpty() }
        HomeTest(this, session).test()
    }

    private class HomeTest(ui: ComposeUiTest, val session: SessionManager) : ComposeUiTest by ui

    private fun ComposeUiTest.openSettings() {
        onAllNodesWithContentDescription("Settings").onFirst().performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Voice").fetchSemanticsNodes().isNotEmpty() }
    }

    /** Opens the page and waits for its list of the person's computers, which [home]'s server does not give. */
    private fun ComposeUiTest.openComputers() {
        onNodeWithText("Your computers").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Could not load your computers").fetchSemanticsNodes().isNotEmpty() }
    }

    /** What only this computer's own section has. Its heading can also be the name of a group in the sidebar. */
    private val ownSection = listOf("Let bots use this computer", "Only the account you are using can let its bots use this Mac.")

    @Test
    fun onlyAComputerThatCanAndAServerThatDoesHaveThePage() {
        home(FakeComputer()) {
            openSettings()
            fun top(text: String) = onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.y
            assertTrue(top("Voice") < top("Your computers") && top("Your computers") < top("Billing"))
            openComputers()
            ownSection.forEach { onNodeWithText(it).assertExists() }
        }
        // Without this computer the page is there for the person's others, once the server names them.
        val others = setOf(ServerRoute.PAIRED_DEVICES, ServerRoute.CLOUD_COMPUTERS)
        home(computer = null, ServerRoute.entries - others) {
            openSettings()
            missing("Your computers")
        }
        home(FakeComputer(), ServerRoute.entries - others - ServerRoute.PAIR_COMPUTER) {
            openSettings()
            missing("Your computers")
        }
        home(FakeComputer(), ServerRoute.entries - ServerRoute.PAIR_COMPUTER) {
            openSettings()
            openComputers()
            ownSection.forEach { missing(it) }
        }
    }

    @Test
    fun turningItOnAnswersNoApproval() {
        val computer = FakeComputer()
        home(computer) {
            openSettings()
            onNodeWithText("Your computers").performClick()
            switch().performClick()
            box().performClick()
            posted.clear()
            onNodeWithText("Allow").performClick()
            waitForIdle()
            assertEquals(listOf("on"), computer.did)
            assertEquals(emptyList(), posted.toList())
            onAllNodesWithContentDescription("Bots").onFirst().performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(QUESTION).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Allow once").assertIsEnabled()
            onNodeWithText("Deny").assertIsEnabled()
        }
    }

    // A bot asks.

    private val rexi = ComputerAsker("rexi", "Rexi", "#8B5CF6")
    private val asks = "Rexi wants to use this computer. If you allow it, your other bots may use it too."
    private val cancelLine = "If you cancel, bots can’t ask again. You can change this at any time in Settings, Computers."
    private val title = "Let bots use this computer?"

    /** Settings, Computers with the bot's question that Home shows over whatever is open. */
    private fun asked(computer: FakeComputer, asker: ComputerAsker = rexi, language: String = "en", check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val area = ComputersArea(computer)
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Column { area.pages().last().content() }
                    area.Questions()
                    area.BotQuestion { asker }
                }
            }
        }
        check()
    }

    private fun ComposeUiTest.accept() = onNode(isToggleable() and hasText("I understand the risks"))

    private fun ComposeUiTest.tick() = accept().performClick()

    /** The dialog's own window layer, which takes its keys and the clicks around its card. */
    private fun ComposeUiTest.dialog() = onAllNodes(isRoot()).onLast()

    @Test
    fun aBotsQuestionSaysWhoAskedAndWhatCancelMeans() {
        val computer = FakeComputer()
        asked(computer) {
            missing(title)
            computer.asks()
            onNodeWithText(title).assertExists()
            onNodeWithText(asks).assertExists()
            onNodeWithText(cancelLine).assertExists()
            risks.dropLast(1).forEach { onNodeWithText(it).assertExists() }
            missing("You can turn it off at any time.")
            // The switch behind it stays off until the person allows it.
            switch().assertIsOff()
            onNodeWithText("Allow").assertIsNotEnabled().performClick()
            assertEquals(emptyList(), computer.did)
            tick()
            onNodeWithText("Allow").assertIsEnabled().performClick()
            assertEquals(listOf("allow 1"), computer.did)
            missing(title)
            switch().assertIsOn()
        }
    }

    @Test
    fun theSwitchsWarningHasNoAskerAndAllowsToo() {
        val computer = FakeComputer()
        page(computer) {
            switch().performClick()
            missing(asks)
            missing(cancelLine)
            onNodeWithText("You can turn it off at any time.").assertExists()
            onNodeWithText("Allow").assertIsNotEnabled()
            missing("Turn on")
        }
    }

    @Test
    fun aBotTheAppDoesNotKnowIsABot() {
        val computer = FakeComputer().apply { asks("elsewhere") }
        asked(computer, ComputerAsker()) {
            onNodeWithText("A bot wants to use this computer. If you allow it, your other bots may use it too.").assertExists()
        }
    }

    @Test
    fun inMalay() {
        val computer = FakeComputer().apply { asks() }
        asked(computer, language = "ms") {
            onNodeWithText("Rexi mahu menggunakan komputer ini. Jika dibenarkan, bot anda yang lain juga mungkin boleh menggunakannya.").assertExists()
            onNodeWithText("Jika anda membatalkannya, bot tidak boleh meminta lagi. Anda boleh mengubahnya pada bila-bila masa dalam Tetapan, Komputer.").assertExists()
            onNodeWithText("Benarkan").assertIsNotEnabled()
        }
    }

    @Test
    fun onlyCancelRefusesAndAClickOutsideOnlyCloses() {
        val computer = FakeComputer()
        asked(computer) {
            computer.asks(id = 1)
            onNodeWithText("Cancel").performClick()
            assertEquals(listOf("refuse 1"), computer.did)
            // Escape calls the same as a click outside: the dialog's own dismiss, which tests cannot press.
            computer.asks(id = 2)
            dialog().performTouchInput { click(Offset(4f, 4f)) }
            waitForIdle()
            assertEquals(listOf("refuse 1", "put off 2"), computer.did)
            missing(title)
        }
    }

    @Test
    fun withTheSwitchsWarningOpenThereIsNoSecondOne() {
        val computer = FakeComputer()
        asked(computer) {
            switch().performClick()
            computer.asks()
            waitForIdle()
            assertEquals(1, onAllNodesWithText(title).fetchSemanticsNodes().size)
            missing(asks)
            // Closed without Allow, the bot's shows, as it still waits.
            onNodeWithText("Cancel").performClick()
            onNodeWithText(asks).assertExists()
            assertEquals(emptyList(), computer.did)
            // Allowed in the switch's, the bot goes ahead and nothing more is asked.
            dialog().performTouchInput { click(Offset(4f, 4f)) }
            computer.did.clear()
            switch().performClick()
            computer.asks(id = 2)
            waitForIdle()
            missing(asks)
            tick()
            onNodeWithText("Allow").performClick()
            assertEquals(listOf("on"), computer.did)
            missing(title)
        }
    }

    @Test
    fun keysTypedAsItAppearsAnswerNothing() {
        val computer = FakeComputer()
        asked(computer) {
            mainClock.autoAdvance = false
            computer.asks()
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeByFrame()
            onNodeWithText(title).assertExists()
            assertTrue(onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(), "something starts focused")
            dialog().performKeyInput {
                for (key in listOf(Key.Tab, Key.Spacebar, Key.Enter, Key.Tab, Key.Tab, Key.Spacebar, Key.Enter)) pressKey(key)
            }
            mainClock.advanceTimeByFrame()
            accept().assertIsOff()
            assertEquals(emptyList(), computer.did)
            // A moment later nothing those keys did is left, and the keyboard works as usual.
            mainClock.advanceTimeBy(SETTLE_MILLIS + 100)
            assertTrue(onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(), "a key typed meanwhile left the focus on something")
            dialog().performKeyInput { pressKey(Key.Tab) }
            mainClock.advanceTimeByFrame()
            assertEquals(1, onAllNodes(isFocused()).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun aBotsQuestionShowsOverTheChat() {
        val computer = FakeComputer()
        home(computer) {
            computer.asks("a")
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Writer wants to use this computer. If you allow it, your other bots may use it too.").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Cancel").performClick()
            assertEquals(listOf("refuse 1"), computer.did)
            computer.asks("not-in-the-list", id = 2)
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("A bot wants to use this computer. If you allow it, your other bots may use it too.").fetchSemanticsNodes().isNotEmpty() }
        }
        // Also where the server has no Computers page.
        home(computer, ServerRoute.entries - ServerRoute.PAIR_COMPUTER) {
            computer.asks("a", id = 3)
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    // What a bot asks of the computer's apps.

    private val contacts = "Search contacts?"

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theBotOfTheOpenChatAsksOverIt() {
        for (answer in listOf("Allow" to true, "Cancel" to false)) {
            val apps = FakeApps(AppQuestion.SearchContacts("Aina"))
            home(FakeComputer(on = true, apps = apps)) {
                waitFor(contacts)
                onNodeWithText("Asked by Writer").assertExists()
                onNodeWithText("“Aina”").assertExists()
                waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText(answer.first) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText(answer.first).performClick()
                waitUntil(timeoutMillis = 10_000) { apps.said.toList() == listOf(answer.second) }
                missing(contacts)
            }
        }
    }

    @Test
    fun offOrOnAServerWithoutRequestsNothingIsAsked() {
        val apps = FakeApps(AppQuestion.SearchContacts("Aina"))
        home(FakeComputer(on = false, apps = apps)) {
            waitForIdle()
            missing(contacts)
            assertEquals(null, session.deviceKey)
        }
        home(FakeComputer(on = true, apps = apps), ServerRoute.entries - ServerRoute.DEVICE_REQUESTS) {
            waitForIdle()
            missing(contacts)
            assertEquals(null, session.deviceKey)
        }
        assertTrue(apps.said.isEmpty())
    }

    @Test
    fun aMessageSaysThatThisMacCanBeAskedOnlyWhileTheBotMayUseIt() {
        val computer = FakeComputer(on = true, apps = FakeApps())
        home(computer) {
            waitUntil(timeoutMillis = 10_000) { session.deviceKey == "mac-v1:test" }
            // Another page than the chat, and off.
            openSettings()
            waitUntil(timeoutMillis = 10_000) { session.deviceKey == null }
            onAllNodesWithContentDescription("Bots").onFirst().performClick()
            waitUntil(timeoutMillis = 10_000) { session.deviceKey != null }
            computer.turnOff()
            waitUntil(timeoutMillis = 10_000) { session.deviceKey == null }
        }
        home(FakeComputer(on = true, apps = FakeApps(opens = false))) {
            waitForIdle()
            assertEquals(null, session.deviceKey)
        }
    }

    private fun question(question: AppQuestion, language: String = "en", check: ComposeUiTest.(answers: List<Boolean>) -> Unit) = runComposeUiTest {
        val answers = mutableListOf<Boolean>()
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AppQuestionDialog(question, rexi) { answers += it } }
            }
        }
        check(answers)
    }

    private val event = AppQuestion.AddEvent(
        AccountPlace("Work", "iCloud"),
        EventDraft("Dentist", EventTiming(true, "2027-01-10", "2027-01-12", "Asia/Kuala_Lumpur"), "Klinik Aman", "Bring the card", EventRepeat("weekly", 2, 4)),
    )

    /** [day] in the order this computer writes it, `11 Jan 2027` or `Jan 11, 2027`: [FixedDates] does not reach into a dialog. */
    private fun written(day: LocalDate) = lastSystemDates().let { JavaDateTimeFormat(formatLocaleTag("en", it.localeTag), it.hour24).date(day, withYear = true) }

    @Test
    fun theQuestionShowsAllOfWhatIsAddedOrSent() {
        question(event) {
            for (text in listOf("Add calendar event?", "Dentist", "Work", "iCloud", "All day", "Repeats every 2 weeks, 4 times", "Klinik Aman", "Bring the card", "Add")) onNodeWithText(text).assertExists(text)
            // It ends on its last day, not the day after.
            onNodeWithText(written(LocalDate(2027, 1, 11)), substring = true).assertExists()
            onNodeWithText(written(LocalDate(2027, 1, 12)), substring = true).assertDoesNotExist()
        }
        question(AppQuestion.DraftMail(listOf("a@example.com"), listOf("b@example.com"), "Hi", "Hello")) {
            for (text in listOf("Create email draft?", "To: a@example.com", "Cc: b@example.com", "Hi", "Hello", "Create")) onNodeWithText(text).assertExists(text)
        }
        question(AppQuestion.SendMessage(MessagesChat("Aina", listOf("+60123456789")), "Hi"), language = "ms") {
            for (text in listOf("Hantar mesej ini?", "Diminta oleh Rexi", "Aina", "+60123456789", "Hi", "Hantar", "Batal")) onNodeWithText(text).assertExists(text)
        }
        question(AppQuestion.ReadMessages(null, 20)) {
            onNodeWithText("All conversations").assertExists()
            onNodeWithText("Up to 20 of the newest messages").assertExists()
        }
    }

    @Test
    fun aQuestionWithNothingToReadCanBeAllowedToo() {
        for ((asked, action) in listOf(AppQuestion.ShareCalendars to "Allow", AppQuestion.ShareReminderLists to "Allow", AppQuestion.ShareLocation to "Share")) question(asked) { answers ->
            mainClock.advanceTimeBy(SETTLE_MILLIS + 100)
            onNodeWithText(action).assertIsEnabled().performClick()
            assertEquals(listOf(true), answers, "$asked")
        }
    }

    @Test
    fun aLongTextIsGoneThroughBeforeItCanBeAllowed() {
        val text = (1..60).joinToString("\n") { "Line $it" }
        question(AppQuestion.SendMessage(MessagesChat("Aina", listOf("+60123456789")), text)) { answers ->
            waitForIdle()
            mainClock.advanceTimeBy(SETTLE_MILLIS + 100)
            missing("Send")
            var pages = 0
            while (onAllNodesWithText("Continue").fetchSemanticsNodes().isNotEmpty()) {
                assertTrue(answers.isEmpty() && pages++ < 30)
                onNodeWithText("Continue").performClick()
                waitForIdle()
            }
            assertTrue(pages > 1)
            onNodeWithText("Send").performClick()
            assertEquals(listOf(true), answers)
        }
    }

    @Test
    fun keysTypedAsAQuestionAppearsAllowNothing() = runComposeUiTest {
        val answers = mutableListOf<Boolean>()
        mainClock.autoAdvance = false
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AppQuestionDialog(AppQuestion.ShareLocation, rexi) { answers += it } } }
        repeat(3) { mainClock.advanceTimeByFrame() }
        onNodeWithText("Share your location?").assertExists()
        onNodeWithText("Share").assertIsNotEnabled()
        dialog().performKeyInput { for (key in listOf(Key.Tab, Key.Spacebar, Key.Enter, Key.Tab, Key.Tab, Key.Enter)) pressKey(key) }
        mainClock.advanceTimeByFrame()
        assertEquals(emptyList(), answers)
        mainClock.advanceTimeBy(SETTLE_MILLIS + 100)
        assertTrue(onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty(), "a key typed meanwhile left the focus on something")
        onNodeWithText("Share").assertIsEnabled().performClick()
        assertEquals(listOf(true), answers)
    }

    @Test
    fun whatCannotBeSeenIsWrittenOut() {
        assertEquals("a ↵ b", "a\r\nb".inOneLine())
        assertEquals("a\nb\tc", "a\r\nb\tc".inItsLines())
        assertEquals("ab\\u{202e}cd", "ab\u202ecd".inItsLines())
        assertEquals("x\\u{e0041}", "x\udb40\udc41".inOneLine())
        assertEquals("👨\u200d👧", "👨\u200d👧".inOneLine())
    }

    private companion object {
        const val QUESTION = "Run this command?"
        const val APPROVAL = """{"kind":"ask","text":"$QUESTION","detail":"ls","approvalEffectId":"e","status":"pending","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}"""
    }
}
