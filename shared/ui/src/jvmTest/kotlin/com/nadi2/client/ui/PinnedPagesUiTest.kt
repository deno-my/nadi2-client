package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.theme.Nadi2FormFactor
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

/** The pages a person keeps over the chats. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PinnedPagesUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** Its pins, as the server keeps them. */
    private val pinned = mutableListOf("p1")

    private fun pin(id: String) = """{"id":"pin-$id","spaceId":"home","kind":"page","position":0,"pageId":"$id","page":{"id":"$id","title":"${titles[id]}","botId":"b","groupId":null}}"""

    private val titles = mapOf("p1" to "Weekly plan", "p2" to "Penang weekend")

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p2","title":"Penang weekend"}"""))
        answers["/sidebar-pins"] = { body ->
            Regex("\"pageId\":\"(\\w+)\"").find(body)?.let { pinned += it.groupValues[1] }
            200 to if (body.isEmpty()) pinned.joinToString(",", "[", "]") { pin(it) } else pin(pinned.last())
        }
        answers["/sidebar-pins/remove"] = { body ->
            pinned.removeAll { it in body }
            200 to """{"ok":true}"""
        }
        for ((id, title) in titles) answer("/pages/$id", """{"id":"$id","spaceId":"home","botId":"b","title":"$title","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z","createdAt":"2026-12-24T01:00:00.000Z"}""")
    }

    @Test
    fun aPinnedPageOpensBesideTheChatItWasMadeInAndIsUnpinnedFromItsMenu() = server().open(Nadi2FormFactor.DESKTOP) {
        waitFor("Weekly plan")
        assertTrue(hasSection())
        onNodeWithText("Weekly plan").performClick()
        waitFor("Unpin page")
        onAllNodesWithContentDescription("Close page").onFirst().performClick()
        waitGone("Unpin page")
        onNodeWithText("Weekly plan").performMouseInput { rightClick() }
        waitFor("Unpin")
        assertTrue(shows("Open"))
        assertTrue(shows("Share…"))
        onNodeWithText("Unpin").performClick()
        waitGone("Weekly plan")
        assertFalse(hasSection(), "a section without pages is not there")
        assertEquals(emptyList(), pinned)
    }

    @Test
    fun theOpenPageIsPinnedFromItsBar() = server().open(Nadi2FormFactor.DESKTOP) {
        waitFor("Penang weekend")
        openFromChat()
        waitFor("Pin page")
        onNodeWithContentDescription("Pin page").performClick()
        waitFor("Unpin page")
        waitForIdle()
        assertEquals(listOf("p1", "p2"), pinned.toList())
    }

    /** The section's title in words; the icon of the place has only a name. */
    private fun ComposeUiTest.hasSection() = onAllNodesWithText("Pages").fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.openFromChat() = onNodeWithText("Penang weekend").performClick()

    @Test
    fun aPhoneShowsThemInTheListAndUnpinsWithALongPress() {
        val server = server()
        server.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Weekly plan") {
            onNodeWithText("Weekly plan").performTouchInput { longClick() }
            waitFor("Unpin")
            onNodeWithText("Unpin").performClick()
            waitGone("Weekly plan")
            assertContains(server.sentTo("/sidebar-pins/remove").single(), "p1")
        }
    }

    @Test
    fun aRefusedChangeIsPutBackAndSaid() {
        val server = server().apply { answer("/sidebar-pins/remove", """{"code":"CONFLICT","status":409,"message":"No"}""", 409) }
        server.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Weekly plan") {
            onNodeWithText("Weekly plan").performTouchInput { longClick() }
            waitFor("Unpin")
            onNodeWithText("Unpin").performClick()
            waitFor("Could not unpin the page")
            assertTrue(shows("Weekly plan"))
        }
    }

    @Test
    fun aServerWithoutPinsHasNoSectionAndNoButton() {
        val server = server(setOf(ServerRoute.SIDEBAR_PINS))
        server.open(Nadi2FormFactor.DESKTOP) {
            waitFor("Penang weekend")
            openFromChat()
            waitFor("Close page")
            waitForIdle()
            assertFalse(shows("Weekly plan") || hasSection() || shows("Pin page"))
            assertTrue("/sidebar-pins" !in server.asked)
        }
    }

    @Test
    fun aPinnedPageIsSharedFromItsMenuOnlyByAChoice() {
        val server = server().apply {
            answers["/pages/p1/visibility"] = { body -> 200 to if ("link" in body) """{"visibility":"link","shareUrl":"https://example.test/p/abc"}""" else """{"visibility":"private","shareUrl":null}""" }
        }
        server.open(Nadi2FormFactor.DESKTOP) {
            waitFor("Weekly plan")
            onNodeWithText("Weekly plan").performMouseInput { rightClick() }
            waitFor("Share…")
            onNodeWithText("Share…").performClick()
            waitFor("Share “Weekly plan”")
            waitFor("Only you")
            waitForIdle()
            assertEquals(emptyList(), server.sentTo("/pages/p1/visibility"), "looking shares nothing")
            onNodeWithText("Anyone with the link").performClick()
            waitFor("The shared link stops working")
            assertEquals(listOf("""{"visibility":"link"}"""), server.sentTo("/pages/p1/visibility"))
        }
    }

    @Test
    fun aServerThatCannotShareOffersNoShare() = server(setOf(ServerRoute.SHARE_PAGE)).open(Nadi2FormFactor.DESKTOP) {
        waitFor("Weekly plan")
        onNodeWithText("Weekly plan").performMouseInput { rightClick() }
        waitFor("Unpin")
        assertFalse(shows("Share…"))
    }
}
