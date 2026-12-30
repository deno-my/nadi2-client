package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.organization.press
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What was typed and what waits to be sent stays with the account when its session gives way to another, and with nobody else. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class KeptDraftsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val preferences = InMemoryLocalPreferences(mapOf(ONBOARDED to true))
    private val home = FakeHome().apply {
        answer("/me", me("me"))
        sendingWorks(false)
    }

    private fun me(id: String) = """{"ticketBoardEnabled":false,"userId":"$id","email":"$id@example.com","name":"$id","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}"""

    private fun sendingWorks(works: Boolean) = home.sendingWorks(works)

    private fun FakeHome.sendingWorks(works: Boolean) {
        answers["/thread/send"] = { if (works) 200 to """{"threadId":"t","messageId":"sent","seq":9,"runId":"r9"}""" else error("connection refused") }
    }

    private val message = hasSetTextAction() and hasContentDescription("Message Writer")

    private fun ComposeUiTest.openWriter() {
        waitUntil(timeoutMillis = 8_000) { onAllNodes(hasText("Writer")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText("Writer")).onFirst().performClick()
        waitFor("Here is the plan")
    }

    /** Leaves "Book the ferry" waiting for the server and "And a hotel" in the message box. */
    private fun ComposeUiTest.write() {
        openWriter()
        onNode(message).performTextInput("Book the ferry")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 8_000) { home.sentTo("/thread/send").isNotEmpty() }
        onNode(message).performTextInput("And a hotel")
        waitForIdle()
    }

    /** The server ends the session [token], as after a new password on another device. */
    private fun ComposeUiTest.refused(token: String = "t") {
        home.answer("/me", """{"code":"UNAUTHORIZED","status":401,"message":"Sign in"}""", status = 401)
        runBlocking { home.session.onSessionRefused(token) }
        waitUntil(timeoutMillis = 8_000) { home.session.state.value is SessionState.SignedOut }
        waitForIdle()
    }

    private fun ComposeUiTest.signIn(userId: String, token: String) {
        home.answer("/me", me(userId))
        home.answer("/auth/sign-in/email", """{"token":"$token","expiresAt":"2027-01-01T00:00:00.000Z"}""")
        preferences.setBoolean(ONBOARDED, true)
        runBlocking { home.session.signIn("$userId@example.com", "secret") }
        assertEquals(token, assertIs<SessionState.SignedIn>(home.session.state.value).token)
        waitForIdle()
    }

    private fun sentAs(token: String) = home.askedAs.count { it.first == "/thread/send" && it.second == token }

    private fun drafts(ui: ComposeUiTest) = ui.onAllNodes(hasSetTextAction() and hasText("And a hotel")).fetchSemanticsNodes().size

    @Test
    fun aNewPasswordKeepsThem() = home.openApp(preferences) {
        write()
        sendingWorks(true)
        runBlocking { home.session.onPasswordChanged("t2") }
        // It goes out by itself, once, whichever page is open.
        waitUntil(timeoutMillis = 8_000) { sentAs("t2") > 0 }
        onNodeWithContentDescription("Close settings").performClick()
        openWriter()
        waitUntil(timeoutMillis = 8_000) { drafts(this) == 1 }
        assertEquals(1, sentAs("t2"))
        assertEquals(1, home.sentTo("/thread/send").map { it.substringAfter("clientNonce") }.toSet().size, "the same nonce")
    }

    @Test
    fun aRefusedSessionKeepsThemForTheSameAccount() = home.openApp(preferences) {
        write()
        refused()
        val before = home.sentTo("/thread/send").size
        sendingWorks(true)
        mainClock.advanceTimeBy(5_000)
        assertEquals(before, home.sentTo("/thread/send").size, "nothing is sent while signed out")
        assertEquals(0, drafts(this))
        signIn("me", "t2")
        waitUntil(timeoutMillis = 8_000) { sentAs("t2") > 0 }
        openWriter()
        waitUntil(timeoutMillis = 8_000) { drafts(this) == 1 }
        assertEquals(1, sentAs("t2"))
    }

    @Test
    fun anotherAccountNeverGetsThem() = home.openApp(preferences) {
        write()
        refused()
        sendingWorks(true)
        signIn("someone-else", "t2")
        openWriter()
        onNode(message).assertExists()
        assertEquals(0, drafts(this))
        // Nor does the first account find them after another one was here.
        refused("t2")
        signIn("me", "t3")
        openWriter()
        onNode(message).assertExists()
        assertEquals(0, drafts(this))
        assertTrue(home.askedAs.none { it.first == "/thread/send" && it.second != "t" })
        assertEquals(0, onAllNodes(hasText("Book the ferry")).fetchSemanticsNodes().size)
    }

    @Test
    fun signingOutDropsThem() = home.openApp(preferences) {
        write()
        runBlocking { home.session.signOut() }
        waitForIdle()
        sendingWorks(true)
        signIn("me", "t2")
        openWriter()
        onNode(message).assertExists()
        assertEquals(0, drafts(this))
        assertEquals(0, sentAs("t2"))
        assertEquals(0, onAllNodes(hasText("Book the ferry")).fetchSemanticsNodes().size)
    }

    private val instructions = hasSetTextAction() and hasContentDescription("Instructions")

    private fun ComposeUiTest.openInstructions() {
        onAllNodes(hasContentDescription("Bot profile")).onLast().performClick()
        waitFor("Write in a warm voice.")
        press("Write in a warm voice.")
        waitUntil(timeoutMillis = 8_000) { onAllNodes(instructions).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.typeInstructions() {
        home.answer(
            "/bots/a",
            """{"id":"a","spaceId":"home","name":"Writer","title":"","description":"","instructions":"Write in a warm voice.","color":"#2A92FE","pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
                "parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,
                "thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false,"modelProvider":null,"modelId":null,"notifyOnFinish":true,"computerMode":"team"}""",
        )
        openWriter()
        openInstructions()
        onNode(instructions).performTextReplacement("Keep it short.")
        waitForIdle()
    }

    private fun ComposeUiTest.instructionsAre(text: String) = onNode(instructions and hasText(text)).assertExists()

    @Test
    fun instructionsNotSavedStayWithTheirAccount() = home.openApp(preferences) {
        typeInstructions()
        refused()
        signIn("me", "t2")
        openWriter()
        openInstructions()
        instructionsAre("Keep it short.")
    }

    @Test
    fun anotherAccountNeverGetsInstructionsNotSaved() = home.openApp(preferences) {
        typeInstructions()
        refused()
        signIn("someone-else", "t2")
        openWriter()
        openInstructions()
        instructionsAre("Write in a warm voice.")
        refused("t2")
        signIn("me", "t3")
        openWriter()
        openInstructions()
        instructionsAre("Write in a warm voice.")
    }
}
