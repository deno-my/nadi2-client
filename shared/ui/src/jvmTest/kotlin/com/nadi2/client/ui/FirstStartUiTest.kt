package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.affiliate.SignUpCode
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What someone meets between signing in and their chats, through the whole app on a made-up server. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class FirstStartUiTest {
    @BeforeTest
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun noMain() = Dispatchers.resetMain()

    private val calls = mutableListOf<String>()
    private var model = true
    private var billing = false
    /** What an older server may still say, which this app does not listen to. */
    private var asksForSurvey = false
    private var verified = true
    private var knowsWhoAsks = true

    /** What the server says to a referral code. */
    private var claim: Pair<Int, String> = 200 to """{"ok":true}"""
    private val preferences = InMemoryLocalPreferences()

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        calls += path.substringAfter("/api/")
        val body = when {
            path.endsWith("/openapi.json") -> ServerRoute.entries.groupBy { it.path }.entries.joinToString(",", """{"paths":{""", "}}") { (route, all) -> "\"$route\":{" + all.joinToString(",") { "\"${it.method.lowercase()}\":{}" } + "}" }
            path.endsWith("/me") && !knowsWhoAsks -> null
            path.endsWith("/me") -> """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","emailVerified":$verified,"name":"Aina Rahman","spaceId":"home","needsModel":$model,"needsSignupSurvey":$asksForSurvey,
                "timezone":"${kotlinx.datetime.TimeZone.currentSystemDefault().id}","defaultProvider":null,"defaultModel":null,"hostCredentialProvider":null,"computerHost":null,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":$billing}"""
            path.endsWith("/auth/options") -> """{"password":true,"signUp":true,"passwordReset":true,"apple":false}"""
            path.endsWith("/auth/sign-in/email") -> """{"token":"t2","expiresAt":"2036-01-01T00:00:00Z"}"""
            path.endsWith("/billing/plan") -> plan(access = false, state = "none")
            path.endsWith("/billing/start-free") -> plan(access = true, state = "free")
            path.endsWith("/onboarding/first-bot") -> """{"botId":"nadi"}"""
            path.endsWith("/affiliate") -> """{"code":"aina24","url":"https://nadi.example/?ref=aina24","availableCents":0,"onHoldCents":0,"credit":{"minimumCents":500}}"""
            path.contains("/onboarding/") || path.endsWith("/send-verification-email") -> """{"ok":true,"status":true}"""
            path.endsWith("/spaces") -> """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"nadi","spaceId":"home","name":"Nadi","title":"","color":"#2A92FE",
                "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}]}"""
            else -> null
        }
        when {
            path.endsWith("/billing/referral/claim") -> respond(claim.second, HttpStatusCode.fromValue(claim.first), json)
            path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            body == null -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            else -> respond(body, HttpStatusCode.OK, json)
        }
    }

    private fun plan(access: Boolean, state: String) = """{"access":$access,"state":"$state","canManage":true,"freePlanOffered":true,"modelChoicePending":true}"""

    private fun app(signedIn: Boolean = true, test: ComposeUiTest.(SessionManager) -> Unit) = runComposeUiTest {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        if (signedIn) runBlocking { tokens.saveToken(config, "t") }
        setContent { Nadi2App(session, browserSignInAvailable = false, preferences = preferences, sale = PlanSale.Browser) }
        test(session)
    }

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 8_000) { onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aNewAccountGoesThroughItsStepsToItsFirstBot() {
        billing = true
        app {
            waitFor("Start free")
            onNodeWithText("Start free").performClick()
            waitFor("Set up your AI")
            onNodeWithText("Decide later").performClick()
            waitUntil(timeoutMillis = 8_000) { preferences.boolean(ONBOARDED) == true }
            // Its chat is open, so it is read.
            waitUntil(timeoutMillis = 8_000) { calls.any { "nadi" in it } }
            assertTrue("app/onboarding/first-bot" in calls)
        }
    }

    @Test
    fun aServerThatStillAsksForASurveyGetsNoneShown() {
        asksForSurvey = true
        app {
            waitFor("Set up your AI")
            onNodeWithText("Decide later").performClick()
            waitUntil(timeoutMillis = 8_000) { preferences.boolean(ONBOARDED) == true }
            waitUntil(timeoutMillis = 8_000) { calls.any { "nadi" in it } }
            assertTrue("app/onboarding/first-bot" in calls)
            assertTrue(calls.none { "survey" in it })
        }
    }

    @Test
    fun anAccountThatNeedsNothingOpensItsChatsAndGetsNoBot() {
        model = false
        app {
            waitFor("Nadi")
            assertTrue(calls.none { "onboarding" in it && !it.endsWith("/checklist") })
            assertEquals(true, preferences.boolean(ONBOARDED))
        }
    }

    /** The check is then over while its own screen is still being composed, where a change of state is easily lost. */
    @Test
    fun answersThatAreThereAtOnceOpenTheChatsToo() {
        engine.config.dispatcher = Dispatchers.Unconfined
        model = false
        app {
            waitFor("Nadi")
            assertEquals(true, preferences.boolean(ONBOARDED))
        }
    }

    @Test
    fun aRefusalThatIsThereAtOnceOpensTheChatsAndTheNextStartAsksAgain() {
        engine.config.dispatcher = Dispatchers.Unconfined
        knowsWhoAsks = false
        app {
            waitFor("Nadi")
            assertTrue(preferences.boolean(ONBOARDED) != true)
        }
    }

    @Test
    fun onceThroughItIsNotAskedAgain() {
        preferences.setBoolean(ONBOARDED, true)
        app {
            waitFor("Nadi")
            onNodeWithText("Set up your AI").assertDoesNotExist()
        }
    }

    @Test
    fun anUnverifiedEmailIsSaidOverTheChats() {
        preferences.setBoolean(ONBOARDED, true)
        verified = false
        app {
            waitFor("Your email is not verified. Some features are disabled.")
            onNodeWithText("Resend email").performClick()
            waitFor("Verification link sent")
            onNodeWithText("Resend email").assertDoesNotExist()
            onNodeWithContentDescription("Dismiss").performClick()
            waitForIdle()
            onNodeWithText("Verification link sent").assertDoesNotExist()
        }
    }

    @Test
    fun aReferralCodeIsAddedOnceTheAccountIsThere() {
        model = false
        SignUpCode(preferences).keep("farid20", 30, "Aina@example.com")
        app {
            waitFor("Referral code added")
            assertEquals("", SignUpCode(preferences).typed)
            assertEquals(1, calls.count { it == "app/billing/referral/claim" })
        }
    }

    @Test
    fun aRefusedReferralCodeIsExplainedOverAnAccountThatIsReady() {
        model = false
        claim = 400 to """{"code":"AFFILIATE_CODE_INVALID","status":400,"message":"Invalid"}"""
        SignUpCode(preferences).keep("nobody99", 30, null)
        app {
            waitFor("Your referral code wasn’t added")
            waitFor("That code isn’t valid. Check it.")
            waitFor("Your account is ready all the same. You can add a code within 30 days of signing up: open Settings, then Affiliate.")
            onNodeWithText("OK").performClick()
            waitFor("Nadi")
            onNodeWithText("Your referral code wasn’t added").assertDoesNotExist()
            assertEquals("", SignUpCode(preferences).typed)
        }
    }

    @Test
    fun nothingTypedOrAnsweredIsLeftForTheNextPerson() {
        billing = true
        app(signedIn = false) { session ->
            waitFor("Email")
            onNodeWithContentDescription("Email").performTextInput("aina@example.com")
            onNodeWithContentDescription("Password").performTextInput("a password")
            onNodeWithText("Sign in").performClick()
            waitFor("Start free")
            onNodeWithText("Start free").performClick()
            waitFor("Set up your AI")
            runBlocking { session.signOut() }
            waitFor("Email")
            onNodeWithContentDescription("Email").assertTextEquals("")
            onNodeWithContentDescription("Email").performTextInput("budi@example.com")
            onNodeWithContentDescription("Password").performTextInput("a password")
            onNodeWithText("Sign in").performClick()
            // The next person starts at the first step, not at the one the last was on.
            waitFor("Start free")
            onNodeWithText("Set up your AI").assertDoesNotExist()
        }
    }
}
