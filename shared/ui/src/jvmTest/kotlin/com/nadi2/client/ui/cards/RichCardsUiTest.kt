package com.nadi2.client.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.ui.BotParts
import com.nadi2.client.ui.LocalChatChoices
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonArray

@OptIn(ExperimentalTestApi::class)
class RichCardsUiTest {
    private val opened = mutableListOf<String>()
    private val stopped = mutableListOf<String>()
    private var credit = 0

    private fun ComposeUiTest.message(blocks: String, host: RichCardHost = RichCardHost(), desktop: Boolean = true) {
        val parts = (Nadi2Json.parseToJsonElement(blocks) as JsonArray).mapNotNull { ChatMessage.partOf(it) }
        show(desktop) {
            CompositionLocalProvider(
                LocalRichCardHost provides host,
                LocalRemoteImages provides null,
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                },
            ) { BotParts(parts, messageId = "m7") }
        }
    }

    private fun ComposeUiTest.show(desktop: Boolean, content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = if (desktop) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) { content() } }

    @Test
    fun aChartShowsItsTitleAndIsDescribed() = runComposeUiTest {
        message("""[{"kind":"chart","name":"v","spec":{"title":"Visitors to George Town","subtitle":"Thousands a month","marks":[{"type":"barY","options":{"x":"m","y":"n"}}]},"data":[{"m":"Jan","n":42},{"m":"Feb","n":55}]}]""")
        onNodeWithText("Visitors to George Town").assertExists()
        onNodeWithText("Thousands a month").assertExists()
        onNodeWithContentDescription("Chart, Visitors to George Town: Jan 42, Feb 55").assertExists()
    }

    @Test
    fun aChartBeyondTheAppIsATable() = runComposeUiTest {
        message("""[{"kind":"chart","name":"Weights","spec":{"marks":[{"type":"rectY","transform":{"name":"binX"},"options":{"x":"kg"}}]},"data":[{"kg":61},{"kg":72}]}]""")
        onNodeWithText("Weights").assertExists()
        onNodeWithText("Shown as a table").assertExists()
        onNodeWithText("kg").assertExists()
        onNodeWithText("72").assertExists()
    }

    @Test
    fun productPhotosWaitToBeAskedForWhenTurnedOff() = runComposeUiTest {
        val fetched = CopyOnWriteArrayList<String>()
        val images = RemoteImages { fetched += it; null }
        val parts = (Nadi2Json.parseToJsonElement("""[{"kind":"products","items":[{"title":"Lamp","images":["https://shop.example.test/lamp.png"]}]}]""") as JsonArray).mapNotNull { ChatMessage.partOf(it) }
        show(desktop = true) {
            CompositionLocalProvider(LocalRemoteImages provides images, LocalChatChoices provides ChatChoices(webImages = false)) { BotParts(parts, messageId = "m7") }
        }
        waitForIdle()
        assertEquals(emptyList(), fetched.toList())
        onNodeWithText("Show photos").performClick()
        waitUntil(timeoutMillis = 5_000) { fetched.toList() == listOf("https://shop.example.test/lamp.png") }
        onNodeWithText("Show photos").assertDoesNotExist()
    }

    @Test
    fun productsScrollSidewaysAndOpenTheirPage() = runComposeUiTest {
        val items = (1..6).joinToString(",") { """{"title":"Jacket $it","href":"https://shop.test/$it","images":["https://img.test/$it.jpg"],"price":"RM ${it}9","store":"Decathlon","rating":4.6,"reviews":2310}""" }
        message("""[{"kind":"products","items":[$items]}]""")
        onNodeWithText("Jacket 1").assertIsDisplayed()
        onNodeWithText("RM 19").assertExists()
        onAllNodesWithText("★ 4.6 (2,310)").onFirst().assertExists()
        onNodeWithContentDescription("Previous products").assertDoesNotExist()
        // The arrow goes once the last product is in view.
        var taps = 0
        while (onAllNodesWithContentDescription("More products").fetchSemanticsNodes().isNotEmpty() && taps < 6) {
            onNodeWithContentDescription("More products").performClick()
            waitForIdle()
            taps++
        }
        assert(taps in 1..5)
        onNodeWithContentDescription("Previous products").assertExists()
        onNodeWithText("Jacket 6").assertIsDisplayed()
        onNodeWithText("Jacket 6").performClick()
        assertEquals(listOf("https://shop.test/6"), opened)
    }

    @Test
    fun aRunningHelperCanBeStoppedWhereTheServerAllowsIt() = runComposeUiTest {
        message(
            """[{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare three hotels","status":"running"}]""",
            RichCardHost(onStopHelper = { stopped += it }),
        )
        onNodeWithText("Hotel prices").assertExists()
        onNodeWithText("Running").assertExists()
        onNodeWithText("Stop").performClick()
        assertEquals(listOf("m7"), stopped)
    }

    @Test
    fun withoutTheRouteAHelperHasNoStop() = runComposeUiTest {
        message("""[{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"t","status":"failed","result":"stopped"}]""")
        onNodeWithText("Stopped").assertExists()
        onNodeWithText("Stop").assertDoesNotExist()
    }

    @Test
    fun pullRequestRoutineAndReceipt() = runComposeUiTest {
        message(
            """[
              {"kind":"cloud_agent","agentId":"x","title":"Fix the dates on the trip page","status":"finished","url":"https://agent.test/x","branch":"fix/penang-dates","prUrl":"https://git.test/pr/4"},
              {"kind":"routine_event","change":"created","name":"Price check every morning"},
              {"kind":"feedback_receipt","reportId":"FB-2041","reportKind":"feedback","description":"The dates were a day off."}
            ]""",
        )
        onNodeWithText("fix/penang-dates").assertExists()
        onNodeWithText("Done").assertExists()
        onNodeWithText("Created routine \"Price check every morning\"").assertExists()
        onNodeWithText("Feedback sent").assertExists()
        onNodeWithText("The dates were a day off.\nReceipt FB-2041").assertExists()
        onNodeWithText("Pull request").performClick()
        assertEquals(listOf("https://git.test/pr/4"), opened)
    }

    @Test
    fun aCreditNoticeOffersAddCreditOnlyToWhoManagesBilling() = runComposeUiTest {
        val notice = """[{"kind":"meta","text":"Credit runs out in about 12 minutes (${'$'}0.21 left). The computer will save and pause then."}]"""
        message(notice, RichCardHost(onAddCredit = { credit++ }))
        onNodeWithText("Credit runs out in about 12 minutes (${'$'}0.21 left). The computer will save and pause then.").assertExists()
        onNodeWithText("Add credit").performClick()
        assertEquals(1, credit)
    }

    @Test
    fun aMemberSeesTheNoticeWithoutTheButton() = runComposeUiTest {
        message("""[{"kind":"meta","text":"Out of credit. Your computer was saved and paused."}]""")
        onNodeWithText("Out of credit. Your computer was saved and paused.").assertExists()
        onNodeWithText("Add credit").assertDoesNotExist()
    }

    @Test
    fun cardsTheAppCannotUseYetPointToTheWeb() = runComposeUiTest {
        message("""[{"kind":"call_request","callId":"c","reason":"The bus","opening":"Hi","status":"missed","expiresAt":"2026-12-30T08:00:00Z"},{"kind":"child_bot","botId":"b9","name":"Scout","status":"created"},{"kind":"import_setup","items":[{"kind":"routine","routineId":"r","name":"Daily digest"}]}]""", desktop = false)
        onNodeWithText("Open Nadi Bot on the web to use this.").assertExists()
        onNodeWithText("Made Scout").assertExists()
        onNodeWithText("Finish setting up").assertExists()
        onNodeWithText("Daily digest").assertExists()
    }
}
