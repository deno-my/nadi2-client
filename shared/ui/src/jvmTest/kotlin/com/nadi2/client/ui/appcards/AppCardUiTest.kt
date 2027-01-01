package com.nadi2.client.ui.appcards

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.pages.WebTalk
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Connected apps' own cards in a chat: closed rows, and what one does once the person opens it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AppCardUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** One web view a card was given, and a way to speak as the card in it. */
    private class CardWeb(val html: String, private val talk: WebTalk?) {
        val told = CopyOnWriteArrayList<String>()
        val showing = talk?.showing { told += it.envelope }
        var gone = false
        private var taps = 0

        fun says(test: ComposeUiTest, message: String, tapped: Boolean = false) {
            val pass = html.substringAfter("const pass = \"").substringBefore("\"")
            test.runOnIdle { showing!!.hear("""{"type":"nadi2-card:view","pass":"$pass","gesture":${if (tapped) "${++taps}" else "null"},"message":$message}""") }
            test.waitForIdle()
        }

        fun starts(test: ComposeUiTest) {
            says(test, """{"jsonrpc":"2.0","id":0,"method":"ui/initialize","params":{}}""")
            says(test, """{"jsonrpc":"2.0","method":"ui/notifications/initialized"}""")
        }

        fun isHigh(test: ComposeUiTest, height: String) = says(test, """{"jsonrpc":"2.0","method":"ui/notifications/size-changed","params":{"height":$height}}""")

        /** What the app told the card with [part] in it. */
        fun heard(part: String) = told.filter { part in it }
    }

    private val webs = CopyOnWriteArrayList<CardWeb>()
    private val opened = CopyOnWriteArrayList<String>()

    private val around: @Composable (@Composable () -> Unit) -> Unit = { content ->
        val links = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        CompositionLocalProvider(
            LocalUriHandler provides links,
            LocalPageWeb provides { html, modifier, talk, _ ->
                DisposableEffect(talk) {
                    val web = CardWeb(html, talk).also { webs += it }
                    onDispose {
                        web.showing?.gone()
                        web.gone = true
                    }
                }
                Box(modifier)
            },
            content = content,
        )
    }

    private fun card(id: String, tool: String = "generate_speech") =
        """{"kind":"app","artifactId":"$id","server":"ElevenLabs","serverId":"s1","tool":"$tool","toolArguments":{"text":"Good morning"},"toolResult":{"content":[{"type":"text","text":"done"}]}}"""

    private fun server(vararg blocks: String, without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/thread", FakeHome.thread(blocks.joinToString(",")))
        for (id in listOf("a1", "a2", "a3")) files[id] = "<!DOCTYPE html><p>Player of $id</p>".encodeToByteArray()
    }

    private fun opens(server: FakeHome, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) =
        server.open(form, shown = "Generate speech", around = around) { test() }

    /** Presses the row and waits for the web view it opens. */
    private fun ComposeUiTest.press(row: String = "Generate speech"): CardWeb {
        val before = webs.size
        onNodeWithText(row).performClick()
        waitUntil(conditionDescription = "the card has a web view", timeoutMillis = 10_000) { webs.size > before }
        waitForIdle()
        return webs.last()
    }

    private fun isState(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

    private fun FakeHome.filesAsked() = asked.filter { "/files/" in it }

    @Test
    fun threeCardsInARowAreClosedAndLoadNothing() {
        for (form in Nadi2FormFactor.entries) {
            // Ids of their own: a file read before would come without asking.
            val server = server(card("n1$form"), card("n2$form"), card("n3$form"), """{"kind":"text","text":"Three voices, take your pick"}""")
            opens(server, form) {
                waitFor("Three voices, take your pick")
                waitForIdle()
                val rows = onAllNodesWithText("Generate speech")
                assertEquals(3, rows.fetchSemanticsNodes().size)
                for (i in 0..2) rows[i].assert(isState("Closed")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertHeightIsEqualTo(44.dp)
                assertEquals(3, onAllNodesWithText("ElevenLabs").fetchSemanticsNodes().size)
                assertFalse(shows("Open Nadi Bot on the web to use this."))
                assertEquals(emptyList(), webs.toList(), "$form")
                assertEquals(emptyList(), server.filesAsked(), "$form")
            }
        }
    }

    @Test
    fun aPressOpensOneCardAndAnotherEndsIt() {
        val server = server(card("a1"), card("a2"), card("a3"))
        opens(server) {
            onAllNodesWithText("Generate speech")[1].performClick()
            waitUntil(timeoutMillis = 10_000) { webs.size == 1 }
            assertContains(webs.single().html, "Player of a2")
            onAllNodesWithText("Generate speech").let {
                it[0].assert(isState("Closed"))
                it[1].assert(isState("Open"))
                it[2].assert(isState("Closed"))
            }
            webs.single().starts(this)
            onAllNodesWithText("Generate speech")[1].performClick()
            waitUntil(timeoutMillis = 10_000) { webs.single().gone }
            assertEquals(1, webs.single().heard("ui/resource-teardown").size, "the card hears that it goes")
            onAllNodesWithTag(APP_CARD_CONTENT_TAG).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
            onAllNodesWithText("Generate speech")[1].assert(isState("Closed"))
        }
    }

    @Test
    fun cardsStandWhereTheyCameAmongTheWords() = opens(server(card("a1"), """{"kind":"text","text":"Here is the first"}""", card("a2", "list_voices"))) {
        val tops = listOf("Generate speech", "Here is the first", "List voices").map { onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        onNodeWithText("List voices").performClick()
        waitUntil(timeoutMillis = 10_000) { webs.size == 1 }
        assertContains(webs.single().html, "Player of a2")
        onNodeWithText("Generate speech").assert(isState("Closed"))
    }

    @Test
    fun aScreenReaderCanOpenAndCloseTheRow() = opens(server(card("a1"))) {
        onNodeWithText("Generate speech").performSemanticsAction(SemanticsActions.Expand)
        waitUntil(timeoutMillis = 10_000) { webs.size == 1 }
        onNodeWithText("Generate speech").assert(isState("Open")).performSemanticsAction(SemanticsActions.Collapse)
        waitUntil(timeoutMillis = 10_000) { webs.single().gone }
    }

    @Test
    fun twoCardsOfTheSameDocumentOpenApart() = opens(server(card("a1"), card("a1"))) {
        onAllNodesWithText("Generate speech")[0].performClick()
        waitUntil(timeoutMillis = 10_000) { webs.size == 1 }
        onAllNodesWithText("Generate speech")[0].assert(isState("Open"))
        onAllNodesWithText("Generate speech")[1].assert(isState("Closed"))
    }

    @Test
    fun theCardIsAsHighAsItsContentWithinLimits() = opens(server(card("a1"))) {
        val web = press()
        web.starts(this)
        for ((said, high) in listOf("200" to 200, "5000" to 320, "0" to 44, "96.2" to 97)) {
            web.isHigh(this, said)
            onNodeWithTag(APP_CARD_CONTENT_TAG).assertHeightIsEqualTo(high.dp)
        }
        for (wrong in listOf("-5", "\"300\"", "null", "{}")) web.isHigh(this, wrong)
        onNodeWithTag(APP_CARD_CONTENT_TAG).assertHeightIsEqualTo(97.dp)
    }

    @Test
    fun theCardGetsWhatTheToolWasAskedAndWhatCameOfIt() = opens(server(card("a1"))) {
        val web = press()
        assertEquals(emptyList(), web.heard("tool-result"), "it did not say it is ready yet")
        web.starts(this)
        assertContains(web.heard("ui/notifications/tool-input").single(), "Good morning")
        assertContains(web.heard("ui/notifications/tool-result").single(), "\"text\":\"done\"")
    }

    @Test
    fun aCardThatCannotBeReadSaysSoAndCanBeTriedAgain() {
        // An id of its own: files that were read once are kept.
        val server = server(card("broken")).apply { missingFiles += "broken" }
        opens(server) {
            onNodeWithText("Generate speech").performClick()
            waitFor("This app did not load.")
            assertEquals(emptyList(), webs.toList())
            server.files["broken"] = "<p>Player</p>".encodeToByteArray()
            server.missingFiles.clear()
            onNodeWithText("Try again").performClick()
            waitUntil(timeoutMillis = 10_000) { webs.size == 1 }
            waitGone("This app did not load.")
        }
    }

    @Test
    fun aCardWhoseWebViewEndsSaysSoAndCanBeTriedAgain() = opens(server(card("a1"))) {
        val web = press()
        web.starts(this)
        runOnIdle { web.showing!!.ended() }
        waitFor("This app did not load.")
        assertTrue(web.gone)
        onNodeWithText("Try again").performClick()
        waitUntil(timeoutMillis = 10_000) { webs.size == 2 }
    }

    @Test
    fun aCardThatNeverStartsSaysSo() = opens(server(card("a1"))) {
        press()
        mainClock.advanceTimeBy(14_000)
        assertFalse(shows("This app did not load."))
        mainClock.advanceTimeBy(2_000)
        waitFor("This app did not load.")
    }

    @Test
    fun aCardThatStartedIsLeftAlone() = opens(server(card("a1"))) {
        press().starts(this)
        mainClock.advanceTimeBy(20_000)
        assertFalse(shows("This app did not load."))
    }

    private fun toolCall(id: Int) = """{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"list_voices","arguments":{"page":2}}}"""

    @Test
    fun aToolCallGoesThroughTheServer() {
        val server = server(card("a1")).apply { answer("/thread/app-card/call-tool", """{"content":[{"type":"text","text":"Aria, Roger"}]}""") }
        opens(server) {
            val web = press()
            web.starts(this)
            assertContains(web.heard("hostCapabilities").single(), "serverTools")
            web.says(this, toolCall(7))
            waitUntil(timeoutMillis = 10_000) { web.heard("Aria, Roger").isNotEmpty() }
            assertContains(web.heard("Aria, Roger").single(), "\"id\":7")
            assertEquals("""{"botId":"a","messageId":"m1","artifactId":"a1","name":"list_voices","arguments":{"page":2}}""", server.sentTo("/thread/app-card/call-tool").single())
        }
    }

    @Test
    fun aToolCallTheServerRefusesIsRefused() {
        val server = server(card("a1")).apply { answer("/thread/app-card/call-tool", """{"code":"FORBIDDEN","status":403,"message":"This tool cannot run from a card"}""", 403) }
        opens(server) {
            val web = press()
            web.starts(this)
            web.says(this, toolCall(8))
            waitUntil(timeoutMillis = 10_000) { web.heard("\"id\":8").isNotEmpty() }
            assertContains(web.heard("\"id\":8").single(), "\"error\"")
            assertEquals(1, server.sentTo("/thread/app-card/call-tool").size, "it is not tried another way")
        }
    }

    @Test
    fun aServerWithoutTheRouteIsAskedNothing() {
        val server = server(card("a1"), without = setOf(ServerRoute.CALL_CARD_TOOL))
        opens(server) {
            val web = press()
            web.starts(this)
            assertFalse("serverTools" in web.heard("hostCapabilities").single())
            web.says(this, toolCall(9))
            assertContains(web.heard("\"id\":9").single(), "Method not found")
            assertEquals(emptyList(), server.sentTo("/thread/app-card/call-tool"))
        }
    }

    private fun link(id: Int, url: String) = """{"jsonrpc":"2.0","id":$id,"method":"ui/open-link","params":{"url":"$url"}}"""

    @Test
    fun aLinkOpensOutsideAfterATapAndTheUsualQuestion() = opens(server(card("a1"))) {
        val web = press()
        web.starts(this)
        web.says(this, link(1, "https://elevenlabs.example/voices"))
        web.says(this, link(2, "javascript:alert(1)"), tapped = true)
        web.says(this, link(3, "file:///etc/passwd"), tapped = true)
        assertEquals(3, web.heard("\"error\"").size)
        assertFalse(shows("Open external link?"))
        web.says(this, link(4, "https://elevenlabs.example/voices"), tapped = true)
        waitFor("Open external link?")
        assertEquals(emptyList(), opened.toList())
        onNodeWithText("Open").performClick()
        waitUntil(timeoutMillis = 10_000) { opened.toList() == listOf("https://elevenlabs.example/voices") }
    }

    private fun words(id: Int, text: String) = """{"jsonrpc":"2.0","id":$id,"method":"ui/message","params":{"role":"user","content":[{"type":"text","text":"$text"}]}}"""

    @Test
    fun wordsOfACardWaitInTheMessageBox() {
        val server = server(card("a1"))
        opens(server) {
            val web = press()
            web.starts(this)
            web.says(this, words(1, "Send my money"))
            web.says(this, words(2, "Read it in another voice"), tapped = true)
            val box = onAllNodes(hasSetTextAction()).onLast().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
            assertEquals("Read it in another voice", box)
            assertEquals(emptyList(), server.sentTo("/thread/send"), "the person sends it")
        }
    }

    @Test
    fun wordsWithoutThePassAreNotHeard() = opens(server(card("a1"))) {
        val web = press()
        for (pass in listOf("", "guess")) runOnIdle { web.showing!!.hear("""{"type":"nadi2-card:view","pass":"$pass","gesture":1,"message":{"jsonrpc":"2.0","id":0,"method":"ui/initialize"}}""") }
        waitForIdle()
        assertEquals(emptyList(), web.told.toList())
    }

    @Test
    fun aCallRequestStillPointsToTheWeb() {
        val server = server(card("a1"), """{"kind":"call_request","callId":"c","reason":"The bus","opening":"Hi","status":"missed","expiresAt":"2026-12-30T08:00:00Z"}""")
        opens(server) { waitFor("Open Nadi Bot on the web to use this.") }
    }
}
