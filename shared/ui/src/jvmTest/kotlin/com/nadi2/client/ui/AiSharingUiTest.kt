package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiRecipient
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.data.pages.PageComment
import com.nadi2.client.data.pages.PageReviewsApi
import com.nadi2.client.data.pages.ReviewStanding
import com.nadi2.client.ui.pages.CommentProblem
import com.nadi2.client.ui.pages.PageCommentsModel
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(ExperimentalTestApi::class)
class AiSharingUiTest {
    private val server = FakeChat()
    private val language = Locale.getDefault()

    /** Malay is set for the whole process. */
    @AfterTest
    fun restoreLanguage() = Locale.setDefault(language)

    @Test
    fun theQuestionNamesTheServiceAndTakesTheAnswer() = runComposeUiTest {
        val consent = AiConsent()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val answers = CopyOnWriteArrayList<Boolean>()
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AiConsentQuestion(consent) } }
        for (press in listOf("Not now", "Allow")) {
            scope.launch { answers += consent.ask(AiRecipient("m1", "Example AI", AiRecipient.MODEL)) }
            waitUntilExactlyOneExists(hasText("Send data to Example AI?"), timeoutMillis = 10_000)
            onNodeWithText(press).performClick()
            onNodeWithText("Send data to Example AI?").assertDoesNotExist()
        }
        waitUntil { answers.size == 2 }
        assertEquals(listOf(false, true), answers.toList())
        scope.cancel()
    }

    @Test
    fun aPagesQuestionSaysWhatIsSentInBothLanguagesOnAComputerAndAPhone() {
        val words = mapOf(
            "en" to listOf(
                "Send data to Example AI?", "Allow", "Not now",
                "The page and selected comment are sent to draft a revision.\n\nTo turn this off, use Withdraw all permissions in Account → AI data sharing.",
            ),
            "ms" to listOf(
                "Hantar data kepada Example AI?", "Benarkan", "Bukan sekarang",
                "Halaman dan komen yang dipilih dihantar untuk mendraf semakan.\n\nUntuk mematikan ini, gunakan Tarik balik semua kebenaran dalam Akaun → Perkongsian data AI.",
            ),
        )
        for ((tag, shown) in words) for (form in Nadi2FormFactor.entries) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            runComposeUiTest {
                val consent = AiConsent()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                setContent { Nadi2Theme(darkTheme = false, formFactor = form) { AiConsentQuestion(consent) } }
                waitForIdle()
                scope.launch { consent.ask(AiRecipient("m1", "Example AI", AiRecipient.MODEL), pageId = "p1") }
                waitUntilExactlyOneExists(hasText(shown.first()), timeoutMillis = 10_000)
                for (text in shown) onNodeWithText(text).assertExists("$tag $form")
                scope.cancel()
            }
        }
    }

    @Test
    fun askingABotToChangeAPageAsksAboutThePageFirst() = runComposeUiTest {
        val consent = AiConsent()
        val asked = CopyOnWriteArrayList<String>()
        val transport = AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" },
            engine = MockEngine { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                asked += path
                val refused = path.endsWith("/ask-revision") && asked.count { it == path } == 2
                val body = when {
                    path.startsWith("/ai-consent") -> """{"scope":"s","version":"v","recipients":[{"key":"m1","name":"Example AI","use":"model","allowed":false}]}"""
                    path.endsWith("/comments") -> """{"items":[],"nextCursor":null}"""
                    else -> "{}"
                }
                respond(body, if (refused) HttpStatusCode.InternalServerError else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            before = { method, path, body -> consent.check(this, "sp1", method, path, body) },
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val comments = PageCommentsModel(PageReviewsApi(transport), scope, "p1", ReviewStanding(version = 1, currentVersion = 1, owner = true, canRequestRevision = true), 1, {}, {}, {}, {})
        val comment = PageComment("c1", version = 1, section = "Saturday", body = "Too early", author = "Aina", mine = true, createdAt = "2026-12-25T01:00:00Z")
        val revise = "/page-reviews/p1/comments/c1/ask-revision"
        fun press(button: String) {
            comments.askRevision(comment)
            waitUntilExactlyOneExists(hasText("The page and selected comment are sent", substring = true), timeoutMillis = 10_000)
            onNodeWithText(button).performClick()
            waitUntil(timeoutMillis = 10_000) { comments.busyWith == null }
        }
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AiConsentQuestion(consent) } }
        press("Not now")
        assertEquals(listOf("/ai-consent"), asked.toList())
        assertNull(comments.problem, "an answer is no problem")
        press("Allow")
        assertEquals(1, asked.count { it == revise })
        assertNull(comments.problem)
        press("Allow")
        assertEquals(CommentProblem.ASK, comments.problem, "a real failure is still told")
        scope.cancel()
    }

    @Test
    fun oneServiceIsWithdrawnInDataSharing() = runComposeUiTest {
        val list = { allowed: Boolean -> """{"scope":"s","version":"v","recipients":[{"key":"m1","name":"Example AI","use":"model","allowed":$allowed}]}""" }
        server.answers["/api/app/ai-consent"] = HttpStatusCode.OK to list(true)
        server.answers["/api/app/ai-consent/revoke"] = HttpStatusCode.OK to list(false)
        val model = AiSharingViewModel(AiSharingApi(server.transport), AiConsent(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AiSharingPage(model) } }
        waitUntilExactlyOneExists(isToggleable(), timeoutMillis = 10_000)
        onNode(isToggleable()).performClick()
        waitUntil { model.state.value.sharing?.recipients?.single()?.allowed == false }
        assertEquals("""{"key":"m1"}""", server.posted.last().second)
    }
}
