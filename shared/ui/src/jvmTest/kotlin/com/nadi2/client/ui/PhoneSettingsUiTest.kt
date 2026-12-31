package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.components.isPulledDown
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

/** The real home at an iPhone's size: the Settings sheet, and going back with a swipe from the left edge. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PhoneSettingsUiTest {
    private val calls = CopyOnWriteArrayList<String>()
    private lateinit var session: SessionManager

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** The account's time zone. */
    private var zone = TimeZone.currentSystemDefault().id

    private fun phone(reduceMotion: Boolean = false, dark: Boolean = false, security: String = PASSWORD_SECURITY, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = 390, height = 844) {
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
                path == "/me" -> respond(
                    """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"defaultProvider":null,"defaultModel":null,"hostCredentialProvider":null,"computerHost":null,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false,"timezone":"$zone","locale":"en"}""",
                    HttpStatusCode.OK, json,
                )
                path == "/me/preferences" -> {
                    val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                    calls += "$path $body"
                    respond("""{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false}""", HttpStatusCode.OK, json)
                }
                path == "/openapi.json" -> respond("""{"paths":{"/billing/plan":{"get":{}},"/billing/checkout":{"post":{}},"/billing/credit":{"post":{}},"/usage/credit":{"get":{}}}}""", HttpStatusCode.OK, json)
                path == "/billing/plan" -> respond(
                    """{"access":true,"state":"none","canManage":true,"freePlanOffered":true,"freePlan":true,"subscriptionPrices":{"month":500,"year":5000},"modelChoicePending":false,"purchasedCreditUsd":18.4}""",
                    HttpStatusCode.OK, json,
                )
                path == "/usage/credit" && request.url.parameters["type"]?.let { calls.add("$path $it") } != false -> respond(
                    """{"live":[],"rows":[{"key":"m1","at":"2026-12-03T05:15:00.000Z","kind":"model","amountMicros":-460000,"balanceAfterMicros":18440000,"botId":"writer","botName":"Writer","model":"Claude Sonnet 5.5","calls":14},
                        {"key":"t1","at":"2026-12-03T05:10:00.000Z","kind":"topup","amountMicros":20000000}],"nextCursor":null,"totals":{"addedMicros":20000000,"computersMicros":0,"modelsMicros":-460000},"byBot":[{"botId":"writer","botName":"Writer","spentMicros":-640000}],"balanceMicros":18400000}""",
                    HttpStatusCode.OK, json,
                )
                path == "/usage/credit/calls" -> respond("""{"calls":[{"id":"c1","at":"2026-12-03T05:15:00.000Z","inputTokens":1200,"outputTokens":300,"amountMicros":-460000}],"total":1}""", HttpStatusCode.OK, json)
                path == "/usage/limits" -> respond("""[{"credentialId":"c","name":"ChatGPT subscription","label":"Work","windows":[{"period":"session","usedPercent":34,"resetsAt":null}]}]""", HttpStatusCode.OK, json)
                path == "/usage" -> respond(
                    """{"bots":[{"id":"writer","name":"Writer","deleted":false,"runs":128,"totalTokens":3626200,"costUsd":12.57}],"modelOptions":[],"totals":{"runs":128,"totalTokens":3626200,"costUsd":12.57,"tokensPartial":false},
                        "models":[{"provider":"openai","model":"openai/gpt-6","hosted":false,"modelCalls":214,"inputTokens":1,"cachedTokens":1,"outputTokens":1,"costUsd":8.92}],"overTimeUnit":"day","overTime":[{"date":"2026-12-17","totalTokens":0},{"date":"2026-12-18","totalTokens":10}]}""",
                    HttpStatusCode.OK, json,
                )
                path == "/billing/status" -> respond("""{"balanceUsd":18.4,"access":true}""", HttpStatusCode.OK, json)
                path == "/account/security" -> respond(security, HttpStatusCode.OK, json)
                path == "/account/delete/code" -> {
                    calls += path
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                path == "/account/passkeys" -> respond("""[{"id":"k1","name":"Aina's iPhone","createdAt":"2026-11-03T01:02:03.000Z"}]""", HttpStatusCode.OK, json)
                path == "/billing/store-subscription" -> respond("""{"store":"app_store"}""", HttpStatusCode.OK, json)
                path == "/account/delete" -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else -> {
                    calls += path
                    respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
                }
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        val signedIn = runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
            session.state.value as SessionState.SignedIn
        }
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = Nadi2FormFactor.TOUCH, reduceMotion = reduceMotion) {
                Box(Modifier.requiredSize(390.dp, 844.dp)) { HomeScreen(session, signedIn, sale = PlanSale.Browser) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { shows("Writer") && shows("A") }
        waitForIdle()
        test()
    }

    private companion object {
        const val PASSWORD_SECURITY = """{"hasPassword":true,"passwordChangeEnabled":true,"linkedProviderIds":["credential"],"emailDeletion":false,"passkeys":true}"""
        const val NO_PASSWORD_SECURITY = """{"hasPassword":false,"passwordChangeEnabled":false,"linkedProviderIds":["google","apple"],"emailDeletion":true,"passkeys":true}"""
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.pageAt() = onNodeWithTag(PHONE_PAGE_TAG).getUnclippedBoundsInRoot().left

    private fun ComposeUiTest.openSettings() {
        onNodeWithContentDescription("Settings, Aina Rahman").performClick()
        waitForIdle()
        onNodeWithText("Settings").assertIsDisplayed()
    }

    private fun ComposeUiTest.assertSettingsClosed() {
        waitForIdle()
        onNodeWithText("Settings").assertDoesNotExist()
        assertTrue(shows("Writer"))
    }

    private fun ComposeUiTest.openChat() {
        onNodeWithText("Writer").performClick()
        waitForIdle()
        onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    /** A slow drag, so its length decides. */
    private fun TouchInjectionScope.drag(from: Offset, by: Offset, lift: Boolean = true) {
        down(from)
        repeat(20) { moveBy(by / 20f, delayMillis = 40) }
        // The finger rests before it lifts, so there is no flick.
        repeat(3) { moveBy(Offset.Zero, delayMillis = 60) }
        if (lift) up()
    }

    @Test
    fun theAccountButtonOpensSettingsAndTheCrossClosesIt() = phone {
        onNodeWithText("A", useUnmergedTree = true).assertIsDisplayed()
        openSettings()
        onNodeWithText("Aina Rahman").assertIsDisplayed()
        onNodeWithText("aina@example.com").assertIsDisplayed()
        onNodeWithContentDescription("Close").performClick()
        assertSettingsClosed()
    }

    private fun ComposeUiTest.appConnectIsOpen() = runCatching { onNodeWithContentDescription("Settings, Aina Rahman").assertDoesNotExist() }.isSuccess && shows("App Connect") && !shows("Artifacts")

    @Test
    fun appConnectOpenedInSettingsGoesBackToSettings() = phone {
        openSettings()
        onNodeWithText("Artifacts").performScrollTo()
        onNodeWithText("App Connect").performClick()
        waitForIdle()
        assertTrue(appConnectIsOpen())
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        // Still where the list was scrolled to.
        onNodeWithText("App Connect").assertIsDisplayed()
        onNodeWithText("Artifacts").assertIsDisplayed()
        // A swipe from the edge goes the same way.
        onNodeWithText("App Connect").performClick()
        waitForIdle()
        assertTrue(appConnectIsOpen())
        onNodeWithTag(PHONE_PAGE_TAG).performTouchInput { drag(Offset(4f, 400f), Offset(320f, 0f)) }
        waitForIdle()
        onNodeWithText("Artifacts").assertIsDisplayed()
        onNodeWithContentDescription("Close").performClick()
        assertSettingsClosed()
    }

    @Test
    fun appConnectOpenedBesideSearchGoesBackToTheChats() = phone {
        // Once from Settings, which must not be remembered.
        openSettings()
        onNodeWithText("App Connect").performScrollTo().performClick()
        waitForIdle()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithContentDescription("Close").performClick()
        assertSettingsClosed()
        onNodeWithContentDescription("App Connect").performClick()
        waitForIdle()
        assertTrue(appConnectIsOpen())
        onNodeWithContentDescription("Back").performClick()
        assertSettingsClosed()
    }

    @Test
    fun aSwipeDownClosesSettings() = phone {
        openSettings()
        onNodeWithText("Settings").performTouchInput { drag(center, Offset(0f, 600f)) }
        assertSettingsClosed()
    }

    @Test
    fun aSheetClosesWhenLetGoLowUnlessTheFingerWasGoingBackUp() {
        assertTrue(isPulledDown(moved = 400.dp, velocity = 0.dp))
        assertTrue(isPulledDown(moved = 200.dp, velocity = 900.dp))
        assertFalse(isPulledDown(moved = 40.dp, velocity = 0.dp))
        assertFalse(isPulledDown(moved = 400.dp, velocity = (-900).dp))
    }

    @Test
    fun itsRowsAreInOrderAndTheVersionEndsIt() = phone {
        openSettings()
        val rows = listOf("App Connect", "Artifacts", "Boards", "Space settings", "Usage", "You", "General", "Models", "Appearance and language", "Organization", "Billing", "Sign out", "Nadi Bot ${AppInfo.VERSION}")
        val tops = rows.map { onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        onNodeWithText("Nadi Bot ${AppInfo.VERSION}").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aSectionTheServerDoesNotHaveIsNotListed() = phone(dark = true) {
        openSettings()
        for (name in listOf("Approvals", "Vault", "Memory provider", "Voice", "Your computers", "People and sharing", "Activity log", "Coming soon")) onNodeWithText(name).assertDoesNotExist()
    }

    @Test
    fun theAccountIsChangedAndDeleted() = phone {
        openSettings()
        onNodeWithText("Aina Rahman").performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Delete account") }
        for (name in listOf("Account", "Aina Rahman", "Change password", "Passkeys", "Aina's iPhone", "Add passkey")) onNodeWithText(name).assertIsDisplayed()
        // This device has no Google sign-in here, and making a passkey waits.
        onNodeWithText("Link Google").assertDoesNotExist()
        assertEquals(1, onAllNodesWithText("Coming soon").fetchSemanticsNodes().size)

        onNodeWithText("Aina Rahman").performClick()
        onNodeWithText("Edit name").assertIsDisplayed()
        onNodeWithText("Cancel").performClick()

        onNodeWithText("Change password").performClick()
        waitForIdle()
        onNodeWithContentDescription("Confirm password").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()

        onNodeWithContentDescription("Options for Aina's iPhone").performClick()
        onNodeWithText("Rename").assertIsDisplayed()
        onNodeWithText("Delete").performClick()
        onNodeWithText("This can’t be undone.").assertIsDisplayed()
        onNodeWithText("Cancel").performClick()

        onNodeWithText("Delete account").performClick()
        // The store note is in the dialog, in the web's words.
        waitUntil(timeoutMillis = 5_000) { shows("Your App Store subscription keeps billing until you cancel it. Cancel it first in Settings › Apple Account › Subscriptions.") }
        onNodeWithText("Delete your account?").assertIsDisplayed()
        onNodeWithText("Delete anyway").assertDoesNotExist()
        onNodeWithText("Send deletion code").assertDoesNotExist()
        onNodeWithText("Sign in again").assertDoesNotExist()
        onNodeWithContentDescription("Deletion code").assertDoesNotExist()
        onNodeWithContentDescription("Current password").performTextInput("secret")
        onNodeWithText("Delete").performClick()
        waitUntil(timeoutMillis = 5_000) { session.state.value is SessionState.SignedOut }
    }

    @Test
    fun anAccountWithoutAPasswordSendsACodeBeforeTheFieldAppears() = phone(security = NO_PASSWORD_SECURITY) {
        openSettings()
        onNodeWithText("Aina Rahman").performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Delete account") }
        onNodeWithText("Delete account").performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Send deletion code") }
        onNodeWithText("Sign in again").assertDoesNotExist()
        onNodeWithContentDescription("Current password").assertDoesNotExist()
        onNodeWithContentDescription("Deletion code").assertDoesNotExist()

        onNodeWithText("Send deletion code").performClick()
        waitUntil(timeoutMillis = 5_000) { calls.contains("/account/delete/code") }
        onNodeWithContentDescription("Deletion code").performTextInput("123456")
        onNodeWithText("Send deletion code").assertIsDisplayed()
        onNodeWithText("Sent to", substring = true).assertDoesNotExist()
        onNodeWithText("Delete").performClick()
        waitUntil(timeoutMillis = 5_000) { session.state.value is SessionState.SignedOut }
    }

    @Test
    fun appearanceAndLanguageHaveAPageOfTheirOwn() = phone {
        openSettings()
        onNodeWithText("Appearance and language").performScrollTo().performClick()
        waitForIdle()
        for (name in listOf("Appearance", "System", "Light", "Dark", "Language", "English")) onNodeWithText(name).assertIsDisplayed()
        onNodeWithText("Dark").performClick()
        waitForIdle()
        onNodeWithText("Dark").assertIsSelected()
        // The account, Sign out and the version are on the first page.
        for (gone in listOf("aina@example.com", "Sign out")) onNodeWithText(gone).assertDoesNotExist()
        onNodeWithContentDescription("Close").performClick()
        assertSettingsClosed()
        // It opens on its first page again.
        openSettings()
    }

    @Test
    fun generalEndsWithTheLicences() = phone {
        openSettings()
        onNodeWithText("General").performClick()
        waitForIdle()
        onNodeWithText("Licences").performScrollTo().performClick()
        waitForIdle()
        for (part in listOf("Botijo", BOTIJO_COPYRIGHT) + MIT_LICENSE) onNodeWithText(part).assertExists()
    }

    @Test
    fun theLanguageAndTheTimeZoneOpenTheirPagesAndAreSaved() {
        zone = if (TimeZone.currentSystemDefault().id == "Asia/Tokyo") "Europe/Paris" else "Asia/Tokyo"
        phone {
            // The home asks about the zone first.
            waitUntil(timeoutMillis = 5_000) { shows("Keep") }
            onNodeWithText("Keep").performClick()
            openSettings()
            onNodeWithText("General").performClick()
            waitUntil(timeoutMillis = 5_000) { shows(zone) && shows("Use ${TimeZone.currentSystemDefault().id.replace('_', ' ')}") }
            onNodeWithText("Timezone").performClick()
            waitForIdle()
            onAllNodes(hasSetTextAction()).onLast().performTextInput("auckland")
            onNodeWithText("Pacific/Auckland").performClick()
            waitUntil(timeoutMillis = 5_000) { calls.any { it == """/me/preferences {"timezone":"Pacific/Auckland"}""" } }
            waitForIdle()
            onAllNodes(hasContentDescription("Back")).onLast().performClick()
            waitForIdle()
            onNodeWithText("Appearance and language").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Language").performClick()
            waitForIdle()
            onNodeWithText("Bahasa Melayu").performClick()
            waitUntil(timeoutMillis = 5_000) { calls.any { it == """/me/preferences {"locale":"ms"}""" } }
        }
    }

    @Test
    fun billingHasThePlanTheCreditAndThePlansToBuy() = phone {
        openSettings()
        onNodeWithText("Billing").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Free") && shows("Upgrade") && shows("Show all") }
        onNodeWithText("Purchased").performScrollTo().assertIsDisplayed()
        // The total, and its only source.
        onNode(hasText("Credit left") and hasText("$18.40")).assertExists()
        onNode(hasText("Purchased") and hasText("$18.40")).assertExists()
        onNodeWithText("Credit is used from top to bottom.").assertDoesNotExist()
        onNodeWithText("Add credit").assertDoesNotExist()
        onNodeWithText("Coming soon").assertDoesNotExist()
        onNodeWithText("Show all").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Credit usage") && shows("Balance now") }
        onNodeWithText("Models, Claude Sonnet 5.5, 14 calls").performScrollTo().performClick()
        waitForIdle()
        for (text in listOf("Tokens in", "1,200", "300")) onNodeWithText(text).assertExists()
        // What each bot used, what was left after each change, and the filters.
        onNodeWithText("By bot").assertExists()
        for (text in listOf("$0.64", "$18.44", "The grey amount is your balance after each one.")) onNodeWithText(text).assertExists()
        onNodeWithContentDescription("Type").performScrollTo().performClick()
        onNodeWithText("Refunds").performClick()
        waitUntil(timeoutMillis = 5_000) { "/usage/credit refund" in calls && shows("Balance now") }
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithText("Upgrade").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Choose a plan").assertIsDisplayed()
        onNodeWithText("$5 / month").assertIsDisplayed()
        onNodeWithText("Subscribe").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithText("Billing").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun usageHasTheActivityAndLeadsToTheCredit() = phone {
        openSettings()
        onNodeWithText("Usage").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { shows("$12.57") && shows("ChatGPT subscription") && shows("$18.40 left") }
        for (text in listOf("66% left", "128", "3.6M", "GPT-6", "In 1, cached 1, out 1", "$8.92")) onNodeWithText(text).assertExists()
        onNodeWithText("By bot").performScrollTo().performClick()
        onNodeWithText("128 runs").assertExists()
        onNodeWithText("Credit usage").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Balance now") }
        onNodeWithText("Export CSV").assertExists()
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        onNodeWithText("Balance now").assertDoesNotExist()
    }

    @Test
    fun aSwipeFromTheEdgeGoesBackInSettingsFollowingTheFinger() = phone {
        openSettings()
        onNodeWithText("General").performClick()
        waitForIdle()
        onNodeWithTag(PHONE_PAGE_TAG).performTouchInput { drag(Offset(8f, 400f), Offset(260f, 0f), lift = false) }
        waitForIdle()
        assertTrue(pageAt() > 200.dp, "${pageAt()}")
        onNodeWithTag(PHONE_PAGE_TAG).performTouchInput { up() }
        waitForIdle()
        onNodeWithText("Settings").assertIsDisplayed()
        onNodeWithText("Appearance").assertDoesNotExist()
    }

    @Test
    fun signOutAsksFirst() = phone {
        openSettings()
        onNodeWithText("Sign out").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Sign out?").assertExists()
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        onNodeWithText("Sign out?").assertDoesNotExist()
    }

    @Test
    fun inAChatASwipeFromTheEdgeFollowsTheFingerBackToTheList() = phone {
        openChat()
        onRoot().performTouchInput { drag(Offset(10f, 400f), Offset(250f, 0f), lift = false) }
        waitForIdle()
        // All of the drag but what it took to tell that it was one.
        assertTrue(pageAt() > 210.dp && pageAt() <= 250.dp, "${pageAt()}")
        onRoot().performTouchInput { up() }
        waitForIdle()
        onNodeWithContentDescription("Back").assertDoesNotExist()
        onNodeWithText("Writer").assertIsDisplayed()
    }

    @Test
    fun aShortSwipeLeavesTheChatOpen() = phone {
        openChat()
        onRoot().performTouchInput { drag(Offset(10f, 400f), Offset(120f, 0f)) }
        waitForIdle()
        assertEquals(0f, pageAt().value, 0.5f)
        onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test
    fun aDragDownFromTheEdgeOrASwipeElsewhereDoesNotGoBack() = phone {
        openChat()
        onRoot().performTouchInput { drag(Offset(10f, 200f), Offset(60f, 300f)) }
        onRoot().performTouchInput { drag(Offset(150f, 400f), Offset(220f, 0f)) }
        waitForIdle()
        onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test
    fun onTheListASwipeFromTheEdgeIsTheRowsOwn() = phone {
        val y = onNodeWithText("Writer").getBoundsInRoot().let { (it.top + it.bottom).value / 2 }
        calls.clear()
        onRoot().performTouchInput { drag(Offset(10f, y), Offset(120f, 0f)) }
        waitUntil(timeoutMillis = 5_000) { "/thread/unread" in calls }
        assertTrue(shows("Writer"))
    }

    @Test
    fun aChatSlidesInAndWithReduceMotionItDoesNot() {
        fun firstFrames(reduceMotion: Boolean) = phone(reduceMotion) {
            mainClock.autoAdvance = false
            onNodeWithText("Writer").performClick()
            repeat(4) { mainClock.advanceTimeByFrame() }
            if (reduceMotion) assertEquals(0f, pageAt().value, 0.5f) else assertTrue(pageAt() > 40.dp, "${pageAt()}")
            mainClock.autoAdvance = true
            waitForIdle()
            assertEquals(0f, pageAt().value, 0.5f)
        }
        firstFrames(reduceMotion = false)
        firstFrames(reduceMotion = true)
    }
}
