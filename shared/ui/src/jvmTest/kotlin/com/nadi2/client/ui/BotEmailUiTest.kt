package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The bot's email address in its profile, on a phone and a computer. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BotEmailUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val email = "/bots/a/email"

    private fun answer(address: String?) = """{"domain":"example.test","address":${address?.let { "\"$it\"" }}}"""

    private fun FakeHome.profile(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) {
        answer(
            "/bots/a",
            """{"id":"a","spaceId":"home","name":"Writer","title":"","description":"","instructions":"","color":"#2A92FE","pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
                "parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,
                "thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false,"modelProvider":null,"modelId":null,"notifyOnFinish":true,"computerMode":"team"}""",
        )
        open(form, shown = "Notifications", start = HomeStart(chatWithBot = "a", profileOfBot = "a"), test = test)
    }

    private fun ComposeUiTest.assertNoSection() {
        for (text in listOf("Email address", "Claim", "@example.test")) assertFalse(shows(text), text)
    }

    @Test
    fun aBotWithoutAnAddressHasNoSection() {
        // "null" is a bot that can have none.
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) for (none in listOf(answer(null), "null")) {
            val home = FakeHome()
            home.answer(email, none)
            home.profile(form) {
                waitUntil(timeoutMillis = 10_000) { email in home.asked }
                waitForIdle()
                assertNoSection()
            }
        }
    }

    @Test
    fun anAddressShowsWithCopyAndNoClaim() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) {
            val home = FakeHome()
            home.answer(email, answer("writer@example.test"))
            home.profile(form) {
                waitFor("writer@example.test")
                assertTrue(shows("Email address"))
                assertTrue(shows("Copy writer@example.test"))
                assertFalse(shows("Claim"))
            }
            assertEquals(emptyList(), home.sentTo(email))
        }
    }

    @Test
    fun anAddressGivenInChatShowsWhenTheProfileOpensAgain() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) {
            val home = FakeHome()
            home.answer(email, answer(null))
            home.profile(form) {
                waitUntil(timeoutMillis = 10_000) { email in home.asked }
                waitForIdle()
                assertNoSection()
                onAllNodesWithContentDescription(if (form == Nadi2FormFactor.TOUCH) "Back" else "Close").onLast().performClick()
                waitGone("Notifications")
                home.answer(email, answer("writer@example.test"))
                if (form == Nadi2FormFactor.TOUCH) onAllNodesWithText("Writer").onLast().performClick() else onAllNodesWithContentDescription("Bot profile").onLast().performClick()
                waitFor("writer@example.test")
            }
        }
    }
}
