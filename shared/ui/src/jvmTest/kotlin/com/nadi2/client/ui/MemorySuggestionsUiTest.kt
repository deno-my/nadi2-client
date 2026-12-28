package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.memory.MemorySuggestionsApi
import com.nadi2.client.ui.memory.SuggestedMemories
import com.nadi2.client.ui.memory.SuggestedMemoriesSection
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** What a bot of a shared Space suggests to remember, in its profile. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MemorySuggestionsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private val server = FakeChat()
    private val path = "/api/app/bots/b1/memory-suggestions"
    @Volatile private var kept = 0

    private fun waiting(vararg ids: String, canReview: Boolean = true) {
        server.answers[path] = HttpStatusCode.OK to """{"canReview":$canReview,"suggestions":[${ids.joinToString(",") { """{"id":"$it","content":"Remember $it","mine":${it == "s1"},"createdAt":"2026-12-24T01:00:00.000Z"}""" }}]}"""
    }

    private fun ComposeUiTest.show() {
        val model = SuggestedMemories(MemorySuggestionsApi(server.transport), "b1", scope) { kept++ }
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Column { SuggestedMemoriesSection(model) } } }
    }

    @Test
    fun approvedAsItIsItSendsNoTextAndTheMemoryIsReadAgain() = runComposeUiTest {
        waiting("s1")
        show()
        waitFor("Remember s1")
        assertTrue(shows("From your chat"))
        waiting()
        onNodeWithText("Approve").performClick()
        waitGone("Suggestions")
        assertEquals(listOf("$path/s1" to """{"decision":"approve"}"""), server.posted.toList())
        assertEquals(1, kept)
    }

    @Test
    fun editedItSendsTheOtherWords() = runComposeUiTest {
        waiting("s1")
        show()
        waitFor("Edit")
        onNodeWithText("Edit").performClick()
        assertFalse(shows("Decline"))
        onNode(hasSetTextAction()).performTextReplacement("Remember this instead")
        waiting()
        onNodeWithText("Approve").performClick()
        waitGone("Suggestions")
        assertEquals("""{"decision":"approve","content":"Remember this instead"}""", server.posted.single().second)
    }

    @Test
    fun aDeclineThatDidNotGoThroughStaysAndSaysSo() = runComposeUiTest {
        waiting("s2")
        server.answers["$path/s2"] = HttpStatusCode.InternalServerError to """{"code":"INTERNAL","status":500,"message":"Boom"}"""
        show()
        waitFor("Decline")
        onNodeWithText("Decline").performClick()
        waitFor("Could not save")
        assertTrue(shows("Remember s2"))
        assertEquals(0, kept)
    }

    @Test
    fun aPersonWhoCannotDecideOnlySeesTheirOwn() = runComposeUiTest {
        waiting("s1", canReview = false)
        show()
        waitFor("Remember s1")
        assertTrue(shows("Waiting for a person who may approve them."))
        assertFalse(shows("Approve") || shows("Edit") || shows("Decline"))
    }
}
