package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The real home at an iPhone's size: the menu behind the chat list, and Settings. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PhoneMenuUiTest {
    private val calls = CopyOnWriteArrayList<String>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun phone(reduceMotion: Boolean = false, dark: Boolean = false, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = 390, height = 844) {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            when {
                path == "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"writer","spaceId":"home","name":"Writer","title":"","color":"#2A92FE",
                        "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}]}""",
                    HttpStatusCode.OK, json,
                )
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else -> {
                    calls += path
                    respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
                }
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
        }
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = Nadi2FormFactor.TOUCH, reduceMotion = reduceMotion) {
                Box(Modifier.requiredSize(390.dp, 844.dp)) { HomeScreen(session, session.state.value as SessionState.SignedIn) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { shows("Writer") }
        waitForIdle()
        test()
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.screenAt() = onNodeWithTag(PHONE_SCREEN_TAG).getUnclippedBoundsInRoot().left

    private fun ComposeUiTest.assertOpen() {
        waitForIdle()
        assertEquals(300f, screenAt().value, 0.5f)
        onNodeWithContentDescription("Close menu").assertExists()
        onNodeWithText("Sign out").assertIsDisplayed()
        // A screen reader reads only the menu.
        assertTrue(!shows("Writer"))
    }

    private fun ComposeUiTest.assertClosed() {
        waitForIdle()
        assertEquals(0f, screenAt().value, 0.5f)
        onNodeWithContentDescription("Close menu").assertDoesNotExist()
        assertTrue(!shows("Sign out"))
    }

    private fun ComposeUiTest.openMenu() {
        onNodeWithContentDescription("Menu").performClick()
        assertOpen()
    }

    /** A slow drag, so its length decides. */
    private fun TouchInjectionScope.drag(from: Offset, by: Offset, lift: Boolean = true) {
        down(from)
        repeat(20) { moveBy(by / 20f, delayMillis = 40) }
        // The finger rests before it lifts, so there is no flick.
        repeat(3) { moveBy(Offset.Zero, delayMillis = 60) }
        if (lift) up()
    }

    private fun ComposeUiTest.row(): SemanticsNodeInteraction = onNodeWithText("Writer")

    @Test
    fun theMenuButtonOpensItAndATapOnTheScreenClosesIt() = phone {
        assertClosed()
        openMenu()
        onRoot().performTouchInput { down(Offset(345f, 400f)); up() }
        assertClosed()
        assertTrue(calls.none { it.startsWith("/thread") }, "the tap opened no chat")
    }

    @Test
    fun theMenuButtonAlsoClosesIt() = phone {
        openMenu()
        // Where the button now is, 300 points to the right.
        onRoot().performTouchInput { down(Offset(338f, 26f)); up() }
        assertClosed()
    }

    @Test
    fun aSwipeFromTheEdgeFollowsTheFingerEvenOverAChat() = phone {
        val y = row().getBoundsInRoot().let { (it.top + it.bottom).value / 2 }
        onRoot().performTouchInput { drag(Offset(10f, y), Offset(200f, 0f), lift = false) }
        waitForIdle()
        // All of the drag but what it took to tell that it was one.
        assertTrue(screenAt() > 160.dp && screenAt() <= 200.dp, "${screenAt()}")
        onRoot().performTouchInput { up() }
        assertOpen()
        assertTrue(calls.none { "unread" in it || "read" in it }, "$calls")
    }

    @Test
    fun aShortDragSpringsBack() = phone {
        onRoot().performTouchInput { drag(Offset(10f, 500f), Offset(120f, 0f)) }
        assertClosed()
    }

    @Test
    fun aSwipeAwayFromTheEdgeIsTheRowsOwn() = phone {
        val y = row().getBoundsInRoot().let { (it.top + it.bottom).value / 2 }
        calls.clear()
        onRoot().performTouchInput { drag(Offset(150f, y), Offset(120f, 0f)) }
        assertClosed()
        waitUntil(timeoutMillis = 5_000) { calls.isNotEmpty() }
        assertEquals(listOf("/thread/unread"), calls.toList())
    }

    @Test
    fun aDragDownFromTheEdgeDoesNotOpenIt() = phone {
        onRoot().performTouchInput { drag(Offset(10f, 300f), Offset(60f, 300f)) }
        assertClosed()
    }

    @Test
    fun aSwipeBackAnywhereClosesIt() = phone {
        openMenu()
        onRoot().performTouchInput { drag(Offset(340f, 400f), Offset(-220f, 0f)) }
        assertClosed()
        openMenu()
        // Over a row of the menu: it closes, and the row is not pressed.
        onRoot().performTouchInput { drag(Offset(250f, 140f), Offset(-220f, 0f)) }
        assertClosed()
        assertTrue(shows("Writer"))
    }

    @Test
    fun withReduceMotionItOpensAtOnce() = phone(reduceMotion = true) {
        mainClock.autoAdvance = false
        onNodeWithContentDescription("Menu").performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertEquals(300f, screenAt().value, 0.5f)
        mainClock.autoAdvance = true
        assertOpen()
    }

    @Test
    fun itsRowsAreInOrderWithNoBots() = phone {
        openMenu()
        val tops = listOf("Usage", "Artifacts", "App Connect", "Settings", "Sign out").map { onNodeWithText(it).getBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        assertTrue(onNodeWithContentDescription("Profile, example.test").getBoundsInRoot().top < tops.first())
        for (gone in listOf("New bot", "Subscription", "Writer")) assertTrue(!shows(gone), gone)
    }

    @Test
    fun itsPagesOpenAndLeadBackToTheListWithTheMenuClosed() = phone(dark = true) {
        for (name in listOf("Usage", "Artifacts", "App Connect")) {
            openMenu()
            onNodeWithText(name).performClick()
            waitForIdle()
            onNodeWithText(name).assertIsDisplayed()
            onNodeWithText("Coming soon").assertIsDisplayed()
            onNodeWithContentDescription("Back").performClick()
            assertClosed()
            assertTrue(shows("Writer"))
        }
        openMenu()
        onNodeWithContentDescription("Profile, example.test").performClick()
        waitForIdle()
        onNodeWithText("Profile").assertIsDisplayed()
        onNodeWithText("Coming soon").assertIsDisplayed()
    }

    @Test
    fun signOutAsksFirst() = phone {
        openMenu()
        onNodeWithText("Sign out").performClick()
        waitForIdle()
        onNodeWithText("Sign out?").assertExists()
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        onNodeWithText("Sign out?").assertDoesNotExist()
    }

    @Test
    fun everySettingsRowOpensItsPageOrComingSoon() = phone {
        openMenu()
        onNodeWithText("Settings").performClick()
        waitForIdle()
        val rows = listOf("General", "Model", "Approvals", "Vault", "Spaces", "Memory", "Voice", "Computers", "Usage", "Billing", "Activity log")
        val tops = rows.map { onNodeWithText(it).getBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        // The account and the version are not on the list.
        assertTrue(!shows("example.test") && !shows("Nadi Bot ${AppInfo.VERSION}"))
        for (name in rows.drop(2)) {
            onNodeWithText(name).performClick()
            waitForIdle()
            onNodeWithText(name).assertIsDisplayed()
            onNodeWithText("Coming soon").assertIsDisplayed()
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithText("Settings").assertIsDisplayed()
        }
        onNodeWithText("Model").performClick()
        waitForIdle()
        onNodeWithText("Models").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithText("General").performClick()
        waitForIdle()
        val version = onNodeWithText("Nadi Bot ${AppInfo.VERSION}").performScrollTo().assertIsDisplayed().getBoundsInRoot().top
        assertTrue(version > onNodeWithText("Sign out").getBoundsInRoot().top, "the version ends the page")
    }
}
