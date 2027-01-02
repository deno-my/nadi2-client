package com.nadi2.client.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.spaces.chooseSpace
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Locale
import java.util.UUID
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The pages of two Spaces against a real server that runs on this computer, in the whole app. Skipped unless
 * NADI2_TEST_SERVER and NADI2_TEST_SERVER_CONTROL are set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealPagesTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", !address.isNullOrBlank() && !control.isNullOrBlank())
        for (server in listOf(address!!, control!!)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private val email = "aina-${UUID.randomUUID()}@example.test"

    /** Has the control program save a page, as a bot would. */
    private fun page(title: String, spaceId: String, botId: String, minutesAgo: Int, icon: String? = null, color: String? = null) {
        val fields = mapOf("email" to email, "title" to title, "text" to "These are the words of $title.", "spaceId" to spaceId, "botId" to botId, "icon" to icon, "iconColor" to color)
        val body = JsonObject(fields.mapValues { JsonPrimitive(it.value) } + ("minutesAgo" to JsonPrimitive(minutesAgo))).toString()
        val answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$control/page")).POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
        check(answer.statusCode() == 200) { answer.body() }
    }

    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed") }.getOrThrow()
    private fun ComposeUiTest.see(text: String) = until("\"$text\" shows") { shows(text) }
    private fun ComposeUiTest.seeGone(text: String) = until("\"$text\" is gone") { !shows(text) }

    private fun ComposeUiTest.press(words: String) {
        val button = (hasText(words) or hasContentDescription(words)) and hasClickAction()
        until("\"$words\" can be pressed") { onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(button).onLast().performClick()
    }

    private fun ComposeUiTest.menuOf(title: String) = onAllNodes(hasText(title) and hasClickAction()).onFirst().performMouseInput { rightClick() }

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }

    @Test
    fun eachSpaceHasItsPagesAndTheyAreReadSearchedPinnedAndDeleted() {
        val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!))
        val store = ChatListStore({ space -> session.appTransport { space } }, scope)
        val api = { space: String -> PagesApi(session.appTransport { space }) }
        val (home, work) = runBlocking {
            session.signUp("Aina", email, "test-${UUID.randomUUID()}").value()
            store.refresh()
            val home = store.state.value.list.spaces.single { it.isDefault }.spaceId
            val work = store.createSpace("Work", home).value()
            fun bot(name: String, space: String) = runBlocking { AppApiBotRepository(session.appTransport { space }).create(NewBot(name, "#A97EFE")).value().id }
            val planner = bot("Travel planner", home)
            val clerk = bot("Clerk", work)
            page("Penang weekend", home, planner, 5, "sun", "orange")
            page("Packing list", home, planner, 90, "luggage", "blue")
            repeat(40) { page("Trip note ${it + 1}", home, planner, 200 + it) }
            page("Supplier prices", work, clerk, 30, "truck", "gray")
            page("Hiring plan", work, clerk, 1_500, "users", "indigo")
            home to work
        }
        // The list as the app's data reads it: 30, then the rest, with none twice.
        runBlocking {
            val first = api(home).list().value()
            assertEquals(30, first.items.size)
            assertEquals(listOf("Penang weekend", "Packing list", "Trip note 1"), first.items.take(3).map { it.title })
            val rest = api(home).list(cursor = first.nextCursor).value()
            assertEquals(42, (first.items + rest.items).map { it.id }.toSet().size)
            assertEquals(null, rest.nextCursor)
            assertEquals(listOf("Supplier prices", "Hiring plan"), api(work).list().value().items.map { it.title })
        }

        val size = DpSize(1280.dp, 800.dp)
        runDesktopComposeUiTest(1280, 800) {
            setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) { Box(Modifier.requiredSize(size)) { HomeScreen(session, session.state.value as SessionState.SignedIn) } } }
            press("Pages")
            see("Penang weekend")
            see("Travel planner")
            shot("1-list")
            press("Packing list")
            see("Pin page")
            press("Pin page")
            see("Unpin page")
            until("the server has the pin") { runBlocking { api(home).list().value().items.first() }.let { it.title == "Packing list" && it.pinned } }
            onAllNodes(hasText("Packing list") and hasClickAction()).onFirst().assertIsDisplayed()
            shot("2-pinned")

            val search = onNode(hasSetTextAction() and hasContentDescription("Search pages in Personal"))
            search.performTextInput("weekend")
            seeGone("Trip note 1")
            see("Penang weekend")
            search.performTextReplacement("nothing like it")
            see("No pages match “nothing like it”.")
            search.performTextReplacement("")
            see("Trip note 1")

            chooseSpace("Work")
            see("Supplier prices")
            assertFalse(shows("Penang weekend") || shows("Packing list"), "only the pages of the shown Space")
            shot("3-work")
            menuOf("Hiring plan")
            press("Delete")
            see("Delete \"Hiring plan\"?")
            press("Delete")
            seeGone("Hiring plan")
            until("the server has deleted it") { runBlocking { api(work).list().value().items.map { it.title } } == listOf("Supplier prices") }

            press("Shared with me")
            until("nothing is shared") { !shows("Supplier prices") }
            shot("4-shared")
            press("Pages")
            see("Supplier prices")
            assertTrue(!shows("Hiring plan"))
        }
    }
}
