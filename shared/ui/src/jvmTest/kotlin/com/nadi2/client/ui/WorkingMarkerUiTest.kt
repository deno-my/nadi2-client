package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.WorkingRow
import com.nadi2.client.ui.components.WorkingWord
import com.nadi2.client.ui.needsyou.NEEDS_YOU_DOT_TAG
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.thread.ModelWait
import com.nadi2.client.data.thread.StepKind
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.WorkingLine
import com.nadi2.client.ui.components.workingWords
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class WorkingMarkerUiTest {
    private val locale = Locale.getDefault()

    /** Malay is set for the whole process. */
    @AfterTest
    fun restoreLanguage() = Locale.setDefault(locale)

    @Test
    fun workingStandsInForTheLastMessageUntilTheBotIsDone() = runComposeUiTest {
        var working by mutableStateOf(true)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatRowItem("Nadi", "Your plan is ready", "09:40", unread = false, working = working) {}
            }
        }
        onNodeWithText("Working…", useUnmergedTree = true).assertExists()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertDoesNotExist()

        working = false
        onNodeWithText("Working…", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertExists()
    }

    /** The dots are in the words themselves, so a screen reader says the name and then "Working". */
    @Test
    fun workingHasItsDotsInBothLanguagesOnAComputerAndAPhone() {
        for ((language, words) in listOf("en" to "Working…", "ms" to "Sedang bekerja…")) for (form in Nadi2FormFactor.entries) {
            Locale.setDefault(Locale.forLanguageTag(language))
            runComposeUiTest {
                setContent {
                    Nadi2Theme(darkTheme = false, formFactor = form) { ChatRowItem("Nadi", "Your plan is ready", "09:40", unread = false, working = true) {} }
                }
                onNode(hasText("Nadi") and hasText(words)).assertExists("$language $form")
            }
        }
    }

    @Test
    fun aPinnedBotSaysItIsWorkingToScreenReaders() = runComposeUiTest {
        fun row(id: String, name: String, unread: Boolean, working: Boolean) =
            ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#2A92FE", emptyList(), pinned = true, unread = unread, working = working)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column { PinnedChats(listOf(row("a", "Nadi", unread = false, working = true), row("b", "Writer", unread = true, working = true), row("c", "Travel", unread = false, working = false)), selected = null, onOpenChat = {}) }
            }
        }
        fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
        onNodeWithText("Nadi").assert(says("Pinned, working"))
        onNodeWithText("Writer").assert(says("Pinned, unread, working"))
        onNodeWithText("Travel").assert(says("Pinned"))
    }

    @Test
    fun aPinnedChatThatNeedsYouHasTheDotAndSaysSo() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            fun row(id: String, unread: Boolean, working: Boolean, kind: ChatRow.Kind = ChatRow.Kind.BOT) =
                ChatRow(id, kind, id, "", null, "#2A92FE", if (kind == ChatRow.Kind.GROUP) listOf("#2A92FE", "#3FA266") else emptyList(), pinned = true, unread = unread, working = working)
            val rows = listOf(row("One", false, false), row("Two", true, false), row("Three", false, true), row("Four", true, true), row("Team", false, false, ChatRow.Kind.GROUP), row("Quiet", true, false))
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    Box(Modifier.requiredWidth(700.dp)) { PinnedChats(rows, selected = rows[0].key, onOpenChat = {}, needsYou = { it.id != "Quiet" }) }
                }
            }
            fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
            onNodeWithText("One").assert(says("Pinned, needs you"))
            onNodeWithText("Two").assert(says("Pinned, needs you, unread"))
            onNodeWithText("Three").assert(says("Pinned, needs you, working"))
            onNodeWithText("Four").assert(says("Pinned, needs you, unread, working"))
            onNodeWithText("Team").assert(says("Pinned, needs you"))
            onNodeWithText("Quiet").assert(says("Pinned, unread"))
            assertEquals(5, onAllNodesWithTag(NEEDS_YOU_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    /** How many pixels of [content] have the green dot's colour. */
    private fun ComposeUiTest.green(content: @Composable () -> Unit): () -> Int {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.testTag("shown")) { content() } }
        }
        return {
            waitForIdle()
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            (0 until pixels.height).sumOf { y -> (0 until pixels.width).count { x -> pixels[x, y] == DesktopLightColors.workingDot } }
        }
    }

    @Test
    fun aDrawnBotHasTheDotWhileItWorks() = runComposeUiTest {
        var working by mutableStateOf(false)
        val green = green { BotAvatar("#FF781C", "bot-nadi-225", 36.dp, working = working) }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
        working = false
        assertEquals(0, green())
    }

    @Test
    fun aPhotoBotHasTheSameDot() = runComposeUiTest {
        var working by mutableStateOf(false)
        val (photos, photo) = redPhoto()
        val green = green {
            CompositionLocalProvider(LocalBotPhotos provides photos) { BotAvatar(photo, "bot-nadi-225", 36.dp, working = working) }
        }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
        val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
        assertEquals(Color.Red, pixels[pixels.width / 2, pixels.height / 2], "the photo is shown, not the drawn body")
    }

    @Test
    fun aPhotoMovesWhileItsBotWorks() = runComposeUiTest {
        var working by mutableStateOf(true)
        var still by mutableStateOf(false)
        var now by mutableLongStateOf(0L)
        val (photos, photo) = redPhoto()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalBotPhotos provides photos, LocalReduceMotion provides still) {
                    key(now) {
                        CompositionLocalProvider(LocalAvatarClock provides { now }) {
                            Box(Modifier.size(48.dp).testTag("shown"), contentAlignment = Alignment.Center) { BotAvatar(photo, "bot-nadi-225", 36.dp, working = working) }
                        }
                    }
                }
            }
        }
        fun at(time: Long): List<Boolean> {
            now = time
            mainClock.advanceTimeBy(500)
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            return (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] == Color.Red } }
        }
        mainClock.autoAdvance = false
        assertNotEquals(at(0), at(900), "half a loop apart")
        still = true
        assertEquals(at(0), at(900), "Reduce Motion holds it still")
        still = false
        working = false
        assertEquals(at(0), at(900), "a resting photo holds still")
    }

    @Test
    fun theWorkingRowHasOneDotForOneBotOrSeveral() = runComposeUiTest {
        val (photos, photo) = redPhoto()
        var bots by mutableStateOf(listOf(AvatarMember("bot-nadi-225", "#FF781C")))
        val green = green { CompositionLocalProvider(LocalBotPhotos provides photos) { WorkingRow(bots, "Thinking") } }
        val one = green()
        assertTrue(one > 10, "a drawn bot")
        bots = listOf(AvatarMember("bot-nadi-225", photo))
        assertEquals(one, green(), "a photo bot")
        bots = listOf(AvatarMember("bot-nadi-225", "#FF781C"), AvatarMember("helper", "#2A92FE"))
        assertEquals(one, green(), "a bot and its helper")
    }

    private fun run(id: String, bot: String) =
        """{"id":"$id","botId":"$bot","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"2026-12-09T10:05:00.000Z","updatedAt":"2026-12-09T10:05:00.000Z"}"""

    @Test
    fun aBotAndItsHelperShareOneWorkingRow() {
        for (phone in listOf(false, true)) runComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Ask your helper.")), threadExtra = ""","activeRuns":[${run("r1", FakeChat.BOT)},${run("r2", "helper")}]""")
            val store = chat.store(scope).also { it.start() }
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    ChatScreen(store, ChatHeader(title = "Nadi", botColor = "#FF781C", group = false, avatar = {}), wide = !phone, onBack = {})
                }
            }
            waitUntil(timeoutMillis = 5_000) { store.state.value.writing.size == 2 }
            waitForIdle()
            onAllNodesWithText("Thinking").assertCountEquals(1)
            System.getenv("NADI2_PEER_SHOTS")?.takeIf { it.isNotBlank() }?.let { folder ->
                File(folder).mkdirs()
                ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, "working-together-${if (phone) "iphone" else "mac"}.png"))
            }
            scope.cancel()
        }
    }

    /** What the row says for each line, in English and in Malay. */
    private val said = listOf(
        WorkingLine.Activity("Searching the web: injury news") to ("Searching the web: injury news" to "Searching the web: injury news"),
        WorkingLine.Waiting(ModelWait.Retry) to ("Retrying the model request" to "Mencuba semula permintaan model"),
        WorkingLine.Routine("Morning brief") to ("Running Morning brief" to "Menjalankan Morning brief"),
        WorkingLine.Step(StepKind.WEB_SEARCH) to ("Searching the web" to "Mencari di web"),
        WorkingLine.Step(StepKind.WEB_PAGE) to ("Reading a page" to "Membaca halaman"),
        WorkingLine.Step(StepKind.BROWSER) to ("Browsing" to "Melayari web"),
        WorkingLine.Step(StepKind.FILE_READ) to ("Working with files" to "Menguruskan fail"),
        WorkingLine.Step(StepKind.FILE_WRITE) to ("Working with files" to "Menguruskan fail"),
        WorkingLine.Step(StepKind.COMMAND) to ("Running a command" to "Menjalankan arahan"),
        WorkingLine.Step(StepKind.OTHER) to ("Putting it together" to "Menyatukan semuanya"),
        WorkingLine.Thinking to ("Thinking" to "Sedang berfikir"),
    )

    @Test
    fun everyLineHasItsWordsInBothLanguages() {
        for (language in listOf("en", "ms")) runComposeUiTest {
            var line by mutableStateOf(said.first().first)
            var shown = ""
            setContent { ProvideAppLanguage(language) { shown = workingWords(line) } }
            for ((next, words) in said) {
                line = next
                waitForIdle()
                assertEquals(if (language == "en") words.first else words.second, shown)
            }
            val now = Clock.System.now()
            fun quota(until: Instant): String {
                line = WorkingLine.Waiting(ModelWait.Quota(until))
                waitForIdle()
                return shown
            }
            val start = if (language == "en") "Usage limit reached, next try " else "Had penggunaan dicapai, cuba lagi "
            val today = quota(now)
            val later = quota(now + 60.days)
            assertTrue(today.startsWith(start) && today.length > start.length, today)
            assertTrue(later.startsWith(start) && later.length > today.length, "$later has its date")
            for (words in said.drop(1).map { it.second }.flatMap { listOf(it.first, it.second) } + today + later) {
                assertTrue(words.none { it in "·—…" } && !words.endsWith("."), words)
            }
        }
    }

    @Test
    fun longWordsAreCutToOneLineAlsoInTheLargestText() {
        val long = "Reading: A first visit to George Town, its street food, its clan houses and the best time to go up Penang Hill"
        for (scale in listOf(1f, 3.2f)) for (phone in listOf(true, false)) runComposeUiTest {
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                        Box(Modifier.width(320.dp)) { WorkingRow(listOf(AvatarMember("bot-nadi-225", "#FF781C")), long) }
                    }
                }
            }
            // Screen readers have all of it, and are not told of each change.
            val node = onNodeWithText(long)
            node.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            val layouts = mutableListOf<TextLayoutResult>()
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertEquals(1, layouts.single().lineCount)
            assertTrue(layouts.single().isLineEllipsized(0), "cut with an ellipsis at $scale")
            assertTrue(node.getUnclippedBoundsInRoot().right <= 320.dp)
        }
    }

    @Test
    fun theOpenChatSaysWhatTheBotDoesAlsoWithToolActivityOff() {
        for (steps in listOf(true, false)) runComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Any news?")))
            val store = chat.store(scope).also { it.start() }
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                    CompositionLocalProvider(LocalChatChoices provides ChatChoices(toolActivity = steps)) {
                        ChatScreen(store, ChatHeader(title = "Nadi", botColor = "#FF781C", group = false, avatar = {}), wide = false, onBack = {})
                    }
                }
            }
            fun says(words: String) {
                waitUntil(words, timeoutMillis = 5_000) { onAllNodesWithText(words).fetchSemanticsNodes().size == 1 }
                onNodeWithText("Working", substring = true).assertDoesNotExist()
            }
            waitUntil(timeoutMillis = 5_000) { store.state.value.live }
            chat.event(10, "run.started", """{"trigger":"user"}""")
            says("Thinking")
            chat.event(11, "agent.tool.called", """{"name":"web_search","executionId":"x1"}""")
            says("Searching the web")
            chat.event(12, "thread.progress", """{"text":"Searching the web: injury news","activity":true}""")
            says("Searching the web: injury news")
            chat.event(13, "run.completed", "{}")
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Searching the web", substring = true).fetchSemanticsNodes().isEmpty() }
            scope.cancel()
        }
    }

    @Test
    fun anotherBotAtWorkHasItsOwnLook() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Ask Otto.")), threadExtra = ""","activeRuns":[${run("r1", "helper")}]""")
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false) {
                ChatScreen(
                    store, ChatHeader(title = "Nadi", botColor = "#FF0000", group = false, avatar = {}), wide = true, onBack = {},
                    knownBots = listOf(ChatMember("helper", "Otto", "#0000FF")),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) { store.state.value.writing.size == 1 }
        waitForIdle()
        val pixels = onRoot().captureToImage().toPixelMap()
        val row = (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] } }
        // The person's own bubble is in the chat bot's red, on the right; the row's avatar is in Otto's blue.
        assertTrue(row.any { it.blue > 0.6f && it.red < 0.35f && it.green < 0.45f }, "Otto's blue")
        scope.cancel()
    }

    @Test
    fun theStepsAndTheReplyAreOverTheWorkingRow() = runComposeUiTest {
        var text by mutableStateOf("")
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val run = LiveRun(runId = "r1", botId = "bot-nadi-225", text = text, activity = "Still working on it")
                LiveReply(run, ChatHeader(title = "Nadi", botColor = "#FF781C", group = false, avatar = {}), members = emptyMap(), steps = listOf(ToolStep("Web search", 1, running = 1)))
            }
        }
        val steps = onNodeWithContentDescription("1 step, Web search, Running").getUnclippedBoundsInRoot()
        onNodeWithText("Still working on it").assertDoesNotExist()
        onNodeWithText("Working", substring = true).assertDoesNotExist()

        text = "Here is the plan."
        assertTrue(onNodeWithText("Here is the plan.").getUnclippedBoundsInRoot().top >= steps.bottom - 4.dp)
    }

    @Test
    fun aLightSweepsOverTheWordUnlessMotionIsReduced() = runComposeUiTest {
        var still by mutableStateOf(false)
        var now by mutableLongStateOf(0L)
        mainClock.autoAdvance = false
        setContent {
            Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = still) {
                key(now) { CompositionLocalProvider(LocalAvatarClock provides { now }) { Box(Modifier.testTag("shown")) { WorkingWord("Thinking") } } }
            }
        }
        fun at(time: Long): List<Color> {
            now = time
            mainClock.advanceTimeBy(200)
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            return (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] } }
        }
        assertNotEquals(at(600), at(1_000))
        assertEquals(at(600), at(2_600), "one sweep in two seconds")
        still = true
        assertEquals(at(600), at(1_000))
    }

    @Test
    fun theOpenChatsNameHasTheDotToo() = runComposeUiTest {
        var working by mutableStateOf(false)
        val green = green {
            val row = ChatRow("bot-nadi-225", ChatRow.Kind.BOT, "Nadi", "", null, "#FF781C", emptyList(), pinned = false, unread = false, working = working)
            row.header().avatar(28.dp)
        }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
    }

    /** A bot photo that is all red, already loaded, and the avatar value that names it. */
    private fun redPhoto(): Pair<BotPhotos, String> {
        val image = ImageBitmap(64, 64)
        Canvas(image).drawRect(0f, 0f, 64f, 64f, Paint().apply { color = Color.Red })
        val value = "data:image/png;base64," + Base64.encode(Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        val photos = BotPhotos { error("a data URL is not fetched") }
        runBlocking { photos.image(value) }
        return photos to value
    }

    private val planner = ChatMember("planner", "Travel planner", "#A97EFE")
    private val writer = ChatMember("writer", "Writer", "#A27952")

    private fun group(chat: FakeChat, form: Nadi2FormFactor, block: ComposeUiTest.(ThreadStore) -> Unit) = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                ChatScreen(store, ChatHeader("Penang trip", botColor = null, group = true, members = listOf(planner, writer), avatar = {}), wide = form == Nadi2FormFactor.DESKTOP, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) { store.state.value.live }
        block(store)
        scope.cancel()
    }

    /** Each has its name, its own step and one dot, on a line of its own. A screen reader says name and step together, once. */
    @Test
    fun twoBotsAtWorkInAGroupHaveALineEach() {
        for (form in Nadi2FormFactor.entries) {
            val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Plan it.")), threadExtra = ""","activeRuns":[${run("r1", "planner")},${run("r2", "writer")}]""")
            group(chat, form) { store ->
                waitUntil(timeoutMillis = 5_000) { store.state.value.writing.size == 2 }
                chat.event(11, "agent.tool.called", """{"name":"web_search","executionId":"x1"}""", runId = "r1")
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Searching the web").fetchSemanticsNodes().isNotEmpty() }
                // The name is also over the steps of its reply, as over any message of a bot.
                val planning = onNode(hasText("Travel planner") and hasText("Searching the web")).assertExists("$form").getUnclippedBoundsInRoot()
                val writing = onNode(hasText("Writer") and hasText("Thinking")).assertExists("$form").getUnclippedBoundsInRoot()
                for (words in listOf("Writer", "Searching the web", "Thinking")) onAllNodesWithText(words).assertCountEquals(1)
                onAllNodesWithContentDescription("Writer", substring = true).assertCountEquals(0)
                assertTrue(writing.top >= planning.bottom, "$form")
                // Over the steps and beside the work, the name begins at the same place.
                assertEquals(1, onAllNodesWithText("Travel planner", useUnmergedTree = true).fetchSemanticsNodes().also { assertEquals(2, it.size) }.map { it.boundsInRoot.left }.distinct().size, "$form")
                // One of them is done: the other keeps its line.
                chat.event(12, "run.completed", "{}", runId = "r1")
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Searching the web").fetchSemanticsNodes().isEmpty() }
                onNode(hasText("Writer") and hasText("Thinking")).assertExists("$form")
            }
        }
    }

    /** The room for one line is always there, so the chat does not move as a bot of a group begins. */
    @Test
    fun theChatStaysWhereItIsAsOneBotOfAGroupBeginsToWork() {
        for (form in Nadi2FormFactor.entries) {
            val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Plan it.")))
            group(chat, form) {
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Plan it.").fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                val before = onNodeWithText("Plan it.").getUnclippedBoundsInRoot()
                chat.event(10, "run.started", """{"trigger":"user"}""")
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Thinking").fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                assertEquals(before, onNodeWithText("Plan it.").getUnclippedBoundsInRoot(), "$form")
            }
        }
    }

    /** How far away the newest message is counts every line under it: past three it is out of sight, past two not yet. */
    @Test
    fun eachLineCountsForTheWayToTheNewestMessage() {
        val long = (1..30).map { FakeChat.message("l$it", it, "user", "Line $it") }
        for (bots in listOf(2, 3)) for (form in Nadi2FormFactor.entries) {
            val runs = listOf("planner", "writer", "researcher").take(bots).joinToString(",") { run("r-$it", it) }
            group(FakeChat(long, threadExtra = ""","activeRuns":[$runs]"""), form) {
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Thinking").fetchSemanticsNodes().size == bots }
                onNode(hasScrollToIndexAction()).performScrollToIndex(1)
                waitForIdle()
                onAllNodesWithContentDescription("Jump to the newest message").assertCountEquals(if (bots == 3) 1 else 0)
            }
        }
    }

    @Test
    fun aLongNameLeavesRoomForTheStep() = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.width(335.dp)) { WorkingRow(listOf(AvatarMember("writer", "#A27952")), "Searching the web", name = "Writer of long letters to the whole family and to all our friends") }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        val word = onNodeWithText("Searching the web", useUnmergedTree = true)
        word.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue(word.getUnclippedBoundsInRoot().let { it.right - it.left } >= 90.dp)
        assertEquals(1, layouts.single().lineCount)
    }
}
