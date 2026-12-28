package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.needsyou.NeedsYouStore
import com.nadi2.client.data.needsyou.WaitingCardsApi
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * "Needs you" against a real server that runs on this computer, with a second signed-in client that
 * must see each card go. Skipped unless NADI2_TEST_SERVER and NADI2_TEST_SERVER_CONTROL are set; see
 * docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealNeedsYouTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val email = "needs-${UUID.randomUUID()}@example.test"
    private val password = "test-${UUID.randomUUID()}"

    private class Bot(val id: String, val threadId: String)

    private lateinit var person: Pair<String, String>

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", address != null && control != null)
        for (server in listOf(address, control)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
        val made = ask("signup", """"name":"Aina","email":"$email","password":"$password"""")
        person = made.getValue("userId").jsonPrimitive.content to made.getValue("spaceId").jsonPrimitive.content
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun ask(op: String, body: String) = http.send(
        HttpRequest.newBuilder(URI("$control/$op")).POST(HttpRequest.BodyPublishers.ofString("{$body}")).build(), HttpResponse.BodyHandlers.ofString(),
    ).also { check(it.statusCode() == 200) { it.body() } }.let { Json.parseToJsonElement(it.body()).jsonObject }

    private val owner get() = """"userId":"${person.first}","spaceId":"${person.second}""""

    private fun bot(name: String, more: String = "", owner: String = this.owner) = ask("bot", """$owner,"name":"$name"$more""").let { Bot(it.getValue("botId").jsonPrimitive.content, it.getValue("threadId").jsonPrimitive.content) }

    private fun run(bot: Bot, status: String, vararg blocks: String, owner: String = this.owner) =
        ask("run", """$owner,"botId":"${bot.id}","threadId":"${bot.threadId}","status":"$status","messages":[${blocks.joinToString(",") { "[$it]" }}]""").getValue("messageIds").jsonArray.map { it.jsonPrimitive.content }

    private fun signedIn(): SessionManager = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!)).also {
        runBlocking { assertTrue(it.signIn(email, password) is Nadi2Result.Success) }
    }

    @Test
    fun eachCardIsAnsweredAndASecondClientSeesItGo() {
        val writer = bot("Travel")
        val coder = bot("Accounts")
        run(writer, "waiting_input", """{"kind":"ask","text":"Which hotel first?","status":"pending","actions":[{"id":"a","label":"Areca"},{"id":"b","label":"Seven"}]}""")
        run(coder, "waiting_input", """{"kind":"ask","text":"Post it now?","status":"pending","approvalEffectId":"sample-effect","detail":"To: aina@example.test","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}""")
        run(writer, "waiting_input", """{"kind":"ask","text":"Password for the hotel","input":"secret","purpose":"password","status":"pending"}""")
        run(coder, "waiting_takeover", """{"kind":"computer","state":"Needs you","text":"Sign in to the bank"}""")
        val lines = (1..30).joinToString(",") { """[{"kind":"text","text":"Line number $it"}]""" }
        ask("run", """$owner,"botId":"${writer.id}","threadId":"${writer.threadId}","status":"completed","agoMinutes":5,"messages":[$lines]""")

        // The second client only reads: what it holds must follow the first one's answers.
        val second = signedIn()
        val other = NeedsYouStore({ space -> WaitingCardsApi(space) { side -> second.appTransport(side) { space } } }, scope)
        fun others(): Int? = runBlocking { other.refresh(listOf(person.second)); other.state.value.count(person.second) }
        assertEquals(4, others())

        val session = signedIn()
        val signed = runBlocking { session.restore(); session.state.value as SessionState.SignedIn }
        runDesktopComposeUiTest(1280, 1000) {
            setContent {
                Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                    Box(Modifier.requiredSize(1280.dp, 1000.dp)) { HomeScreen(session, signed) }
                }
            }
            until("the count") { shows("Needs you, 4 cards") }
            assertEquals(1, onAllNodesWithTag(NEEDS_YOU_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
            press(hasContentDescription("Needs you, 4 cards"))
            until("the page") { shows("Allow once") && shows("Seven") }
            assertTrue(has("To: aina@example.test"))
            shot("real-page")

            press(hasText("Seven"))
            until("the question went") { shows("Needs you, 3 cards") }
            assertEquals(3, others())
            press(hasText("Allow once"))
            until("the approval went") { shows("Needs you, 2 cards") }
            assertEquals(2, others())

            // The secret is behind the messages after it, and is typed in its chat.
            waitUntil(timeoutMillis = 8_000) { !has("Answered just now") }
            press(hasText("Open in chat"))
            val field = hasSetTextAction() and !hasContentDescription("Message Travel") and !hasContentDescription("Search")
            until("the secret in its chat") { onAllNodes(field).fetchSemanticsNodes().isNotEmpty() && has("Needs you: Password for the hotel") }
            shot("real-secret")
            onAllNodes(field).onFirst().performTextInput("made-up-value")
            press(hasText("Save") or hasText("Send") or hasText("Continue"))
            until("the secret went") { shows("Needs you, 1 card") && !has("Needs you: Password") }
            assertEquals(1, others())

            press(hasContentDescription("Needs you, 1 card"))
            until("the takeover") { shows("Open in chat") }
            press(hasText("Open in chat"))
            until("the takeover in its chat") { has("Needs you: Sign in to the bank") && onAllNodesWithTag(NEEDS_YOU_RING_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            shot("real-takeover")

            // The second client ends the last one. Here it goes with the live news.
            val token = ask("token", """"email":"$email","password":"$password"""").getValue("token").jsonPrimitive.content
            val released = http.send(
                HttpRequest.newBuilder(URI("$address/api/app/bots/${coder.id}/computer/release")).header("authorization", "Bearer $token").header("x-nadi2-space-id", person.second)
                    .header("content-type", "application/json").POST(HttpRequest.BodyPublishers.ofString("""{"reason":"done"}""")).build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            assertEquals(200, released.statusCode())
            until("the takeover went") { !has("Needs you") }
            assertEquals(0, others())
            shot("real-empty")
        }
    }

    /** The list of an account with two Spaces, where a pinned bot and a bot in the other Space need the person. */
    @Test
    fun theListHasTheButtonOnTopAndBothDots() {
        val ask = """{"kind":"ask","text":"Which day?","status":"pending","actions":[{"id":"a","label":"Thursday"},{"id":"b","label":"Friday"}]}"""
        fun said(text: String) = """{"kind":"text","text":"$text"}"""
        val family = """"userId":"${person.first}","spaceId":"${ask("space", """$owner,"name":"Family"""").getValue("spaceId").jsonPrimitive.content}""""
        val travel = bot("Travel", ""","color":"#2A92FE","pinned":true""")
        val budget = bot("Budget", ""","color":"#3FA266","pinned":true""")
        val mail = bot("Mail", ""","color":"#E5484D"""")
        val recipes = bot("Recipes", ""","color":"#F76B15"""")
        val school = bot("School", ""","color":"#8E4EC6"""", family)
        run(recipes, "completed", said("Three soups for the week are on your list."))
        run(budget, "completed", said("This month is RM 120 under the plan."))
        run(travel, "waiting_input", ask)
        run(mail, "waiting_input", ask)
        run(school, "waiting_input", ask, owner = family)
        val session = signedIn()
        val signed = runBlocking { session.restore(); session.state.value as SessionState.SignedIn }
        for (form in Nadi2FormFactor.entries) for (dark in listOf(true, false)) {
            val size = if (form == Nadi2FormFactor.DESKTOP) DpSize(1280.dp, 860.dp) else DpSize(402.dp, 874.dp)
            runDesktopComposeUiTest(size.width.value.toInt(), size.height.value.toInt()) {
                setContent {
                    Nadi2Theme(darkTheme = dark, formFactor = form, reduceMotion = true) { Box(Modifier.requiredSize(size)) { HomeScreen(session, signed) } }
                }
                until("the count") { shows("Needs you, 2 cards") }
                until("the other Space") { onAllNodes(hasContentDescription("Family, needs you", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                val button = onAllNodes(hasContentDescription("Needs you, 2 cards")).fetchSemanticsNodes().single().boundsInRoot
                val pinned = onAllNodes(hasText("Travel") and hasStateDescription("Pinned, needs you") or hasStateDescription("Pinned, needs you, unread")).fetchSemanticsNodes().single().boundsInRoot
                assertTrue(button.bottom <= pinned.top, "$button $pinned")
                assertEquals(2, onAllNodesWithTag(NEEDS_YOU_NAME_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
                shot("${if (form == Nadi2FormFactor.DESKTOP) "mac" else "iphone-size"}-list-${if (dark) "dark" else "light"}")
            }
        }
    }

    /** Pictures of the Mac app on a made-up account, in the dark and in the light. */
    @Test
    fun pictures() {
        assumeTrue("NADI2_TEST_SHOTS is not set", !System.getenv("NADI2_TEST_SHOTS").isNullOrBlank())
        fun text(vararg lines: String) = lines.map { """{"kind":"text","text":"$it"}""" }.toTypedArray()
        val travel = bot("Travel")
        val mail = bot("Mail")
        val forms = bot("Forms")
        val recipes = bot("Recipes")
        run(recipes, "completed", *text("Three soups for the week are on your list."))
        run(mail, "waiting_input", """{"kind":"ask","text":"Allow Gmail send email?","status":"pending","approvalEffectId":"sample-effect","detail":"To: hotel@example.test\nSubject: Two rooms, 14 to 16 March\n\nHello, do you have two rooms with a sea view for those nights?","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}""")
        run(travel, "waiting_input", """{"kind":"ask","text":"Which hotel should I hold first?","status":"pending","actions":[{"id":"a","label":"Areca Hotel, RM 420 a night"},{"id":"b","label":"Seven Terraces, RM 610 a night"}]}""")
        run(forms, "waiting_input", """{"kind":"ask","text":"Password for the school portal","input":"secret","purpose":"password","status":"pending"}""")
        run(travel, "completed", *text("While you decide, I looked at the ferry times.", "The first ferry leaves at 6:20 and the last one at 22:40.", "Parking at the terminal is RM 7 for the day.", "Rain is likely on Sunday afternoon, so I put the museum there."))
        run(travel, "waiting_input", """{"kind":"ask","text":"Book the museum for Sunday at 14:00?","status":"pending","actions":[{"id":"y","label":"Yes, book it"},{"id":"n","label":"Not yet"}]}""")
        val session = signedIn()
        val signed = runBlocking { session.restore(); session.state.value as SessionState.SignedIn }
        for (dark in listOf(true, false)) {
            val look = if (dark) "dark" else "light"
            runDesktopComposeUiTest(1280, 860) {
                setContent {
                    Nadi2Theme(darkTheme = dark, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                        Box(Modifier.requiredSize(1280.dp, 860.dp)) { HomeScreen(session, signed) }
                    }
                }
                until("the count") { shows("Needs you, 4 cards") }
                press(hasText("Travel"))
                until("the notice") { shows("1 of 2") }
                shot("mac-1-notice-$look")
                press(hasText("Needs you: Which hotel should I hold first?", substring = true))
                until("the ring") { onAllNodesWithTag(NEEDS_YOU_RING_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                shot("mac-2-ring-$look")
                press(hasContentDescription("Needs you, 4 cards"))
                until("the page") { shows("Allow once") }
                shot("mac-3-page-$look")
            }
        }
    }

    private fun ComposeUiTest.press(matcher: SemanticsMatcher) = onAllNodes(matcher).onFirst().performClick()
    private fun ComposeUiTest.has(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 15_000) { check() } }.onFailure { shot("failed") }.getOrThrow()

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onFirst().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }
}
