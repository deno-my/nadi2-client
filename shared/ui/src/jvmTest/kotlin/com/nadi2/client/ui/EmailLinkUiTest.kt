package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

/** The link emailed to verify an address, opened with the app. */
@OptIn(ExperimentalTestApi::class)
class EmailLinkUiTest {
    private val config = Nadi2Config("https://example.test")
    private val asked = CopyOnWriteArrayList<String>()
    private val browser = CopyOnWriteArrayList<String>()
    private val commands = AppCommands()

    @Volatile
    private var answer = 200 to """{"status":true}"""

    private fun ComposeUiTest.app(token: String? = null) {
        val store = InMemorySecureStore()
        val engine = MockEngine { request ->
            asked += request.url.encodedPath + "?" + request.url.encodedQuery
            respond(answer.second, HttpStatusCode.fromValue(answer.first), headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val session = runBlocking {
            if (token != null) SessionTokenStore(store).saveToken(config, token)
            SessionManager(SessionTokenStore(store), { null }, config, engine).also { it.restore() }
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        browser += uri
                    }
                }) { WebLinks(session, commands) }
            }
        }
    }

    @Test
    fun theLinkVerifiesAndSaysToSignIn() = runComposeUiTest {
        commands.openLink("https://example.test/api/auth/verify-email?token=t1&callbackURL=%2F")
        app()
        waitUntilExactlyOneExists(hasText("Your email is verified. You can now sign in to continue."))
        assertEquals(listOf("/api/auth/verify-email?token=t1"), asked.toList())
        onNodeWithText("Close").performClick()
        onNodeWithText("Verify your email").assertDoesNotExist()
    }

    @Test
    fun someoneSignedInIsNotToldToSignIn() = runComposeUiTest {
        app(token = "app-token")
        commands.openLink("https://example.test/api/auth/verify-email?token=t1")
        waitUntilExactlyOneExists(hasText("Your email is verified."))
    }

    @Test
    fun anOldLinkSaysSoAndAFaultCanBeTriedAgain() = runComposeUiTest {
        answer = 503 to ""
        app()
        commands.openLink("https://example.test/api/auth/verify-email?token=t1")
        waitUntilExactlyOneExists(hasText("The link could not be checked. Check your connection and try again."))
        answer = 401 to """{"code":"TOKEN_EXPIRED","message":"Token expired"}"""
        onNodeWithText("Try again").performClick()
        waitUntilExactlyOneExists(hasText("This verification link is invalid or expired."))
        onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun anyOtherWebLinkGoesBackToTheBrowser() = runComposeUiTest {
        app()
        commands.openLink("https://example.test/join/abc")
        waitUntil(timeoutMillis = 5_000) { browser.isNotEmpty() }
        assertEquals(listOf("https://example.test/join/abc"), browser.toList())
        assertEquals(emptyList(), asked.toList())
    }

    @Test
    fun aLinkThatNeedsToKnowWhoThePersonIsGoesToItsPage() = runComposeUiTest {
        answer = 403 to """{"code":"VERIFICATION_CONFIRMATION_REQUIRED","message":"Open this link in a browser to verify your email"}"""
        app()
        val link = "https://example.test/api/auth/verify-email?token=t1&callbackURL=%2Fsign-in"
        commands.openLink(link)
        waitUntil(timeoutMillis = 5_000) { browser.isNotEmpty() }
        assertEquals(listOf(link), browser.toList())
        waitForIdle()
        onNodeWithText("Verify your email").assertDoesNotExist()
    }
}
