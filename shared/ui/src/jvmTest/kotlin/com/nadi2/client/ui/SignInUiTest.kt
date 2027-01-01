package com.nadi2.client.ui

import kotlin.test.assertEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertIs

/** The pages before someone is signed in, on a phone and on a computer, against a made-up server. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SignInUiTest {
    @BeforeTest
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun noMain() = Dispatchers.resetMain()

    private val config = Nadi2Config()
    private var options = """{"password":true,"signUp":true,"passwordReset":true,"resetUrl":"https://example.test/reset","apple":true,"googleClientId":"g"}"""
    private var referralCode = false
    private var signIn = 200 to """{"token":"t","expiresAt":"2027-01-01T00:00:00Z"}"""

    private val engine = MockEngine { request ->
        val (status, body) = when (request.url.encodedPath.substringAfter("/api/")) {
            "app/auth/options" -> 200 to options
            "auth/capabilities" -> if (referralCode) 200 to """{"passwordAuth":true,"providers":[],"referralCode":{"windowDays":30}}""" else 404 to ""
            "app/auth/sign-in/email", "app/auth/sign-up/email" -> signIn
            "auth/request-password-reset" -> 200 to """{"status":true}"""
            else -> 404 to ""
        }
        respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, config, engine).also { runBlocking { it.restore() } }

    /** What Apple's or Google's own sheet answers; null is the person closing it. */
    private var credential: Nadi2Result<SocialCredential?> = Nadi2Result.Success(null)

    private val social = object : SocialSignIn {
        override val providers = SocialProvider.entries.toSet()
        override suspend fun credential(provider: SocialProvider, options: SignInOptions) = credential
    }

    private fun screen(form: Nadi2FormFactor, browser: Boolean = false, changeServer: Boolean = false, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent { Nadi2Theme(formFactor = form) { SignInScreen(session, config, social, browserSignInAvailable = browser, canChangeServer = changeServer) } }
        waitForIdle()
        test()
    }

    private fun both(test: ComposeUiTest.() -> Unit) = Nadi2FormFactor.entries.forEach { screen(it, test = test) }

    @Test
    fun everyWayInIsInTheAppAndNoneIsInTheBrowser() = both {
        for (text in listOf("Sign in to Nadi Bot", "Continue with Apple", "Continue with Google", "or", "Sign in", "Forgot password?", "Sign up")) onNodeWithText(text).assertExists()
        onNodeWithText("Continue in browser").assertDoesNotExist()
        onNodeWithText("Server:", substring = true).assertDoesNotExist()
    }

    @Test
    fun aDevelopmentBuildAlsoHasTheBrowser() = screen(Nadi2FormFactor.TOUCH, browser = true) { onNodeWithText("Continue in browser").assertExists() }

    @Test
    fun aNewAccountCanSayWhoInvitedThemWhereTheServerTakesIt() {
        both {
            onNodeWithText("Sign up").performClick()
            waitForIdle()
            onNodeWithContentDescription("Referral code (optional)").assertDoesNotExist()
        }
        referralCode = true
        both {
            onNodeWithContentDescription("Referral code (optional)").assertDoesNotExist()
            onNodeWithText("Sign up").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("You can also add a code within 30 days of signing up.")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Referral code (optional)").performScrollTo().performTextInput("no!")
            onNodeWithContentDescription("Email").performClick()
            onNodeWithText("A code has 4 to 20 letters or numbers.").assertExists()
        }
    }

    @Test
    fun anEmailAndPasswordSignIn() = both {
        onNodeWithContentDescription("Email").performTextInput("aina@example.com")
        onNodeWithContentDescription("Password").performTextInput("a password")
        // Return in the last field is the same as the button.
        onNodeWithContentDescription("Password").performImeAction()
        waitUntil(timeoutMillis = 5_000) { session.state.value is SessionState.SignedIn }
        assertIs<SessionState.SignedIn>(session.state.value)
        runBlocking { session.signOut() }
    }

    /** On a phone the keyboard would cover what went wrong. On a computer the field is kept, to type again. */
    @Test
    fun sendingTheFormPutsThePhonesKeyboardAway() {
        signIn = 401 to """{"code":"INVALID_EMAIL_OR_PASSWORD","status":401,"message":"x"}"""
        for (form in Nadi2FormFactor.entries) screen(form) {
            onNodeWithContentDescription("Email").performTextInput("aina@example.com")
            onNodeWithContentDescription("Password").performTextInput("a password")
            onNodeWithContentDescription("Password").performImeAction()
            waitForIdle()
            onNodeWithContentDescription("Password").run { if (form == Nadi2FormFactor.TOUCH) assertIsNotFocused() else assertIsFocused() }
        }
    }

    @Test
    fun aWrongPasswordIsSaidInPlainWords() {
        signIn = 401 to """{"code":"INVALID_EMAIL_OR_PASSWORD","status":401,"message":"x"}"""
        both {
            onNodeWithContentDescription("Email").performTextInput("aina@example.com")
            onNodeWithContentDescription("Password").performTextInput("a password")
            onNodeWithText("Sign in").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("That email and password don’t match an account.")).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun appleFailingIsSaidInPlainWordsAndCancellingSaysNothing() {
        val raw = "The operation couldn’t be completed. (com.apple.AuthenticationServices.AuthorizationError error 1000.)"
        val plain = "Apple sign-in didn’t finish. Try again or use another way to sign in."
        credential = Nadi2Result.Failure(Nadi2Error.Unexpected(raw))
        both {
            onNodeWithText("Continue with Apple").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(plain)).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText(raw, substring = true).assertDoesNotExist()
        }
        credential = Nadi2Result.Success(null)
        both {
            onNodeWithText("Continue with Apple").performClick()
            waitForIdle()
            onNodeWithText(plain).assertDoesNotExist()
        }
    }

    @Test
    fun thePasswordCanBeShown() = both {
        onNodeWithContentDescription("Show password").performClick()
        onNodeWithContentDescription("Hide password").assertExists()
    }

    @Test
    fun anAccountIsMadeAndItsEmailMayNeedVerifying() {
        signIn = 200 to """{"verificationRequired":true}"""
        both {
            onNodeWithText("Sign up").performClick()
            waitForIdle()
            onNodeWithText("By continuing, you accept the Terms of Service and Privacy Policy.").assertExists()
            onNodeWithText("Create account").performClick()
            onNodeWithText("Enter your name.").assertExists()
            onNodeWithContentDescription("Name").performTextInput("Aina")
            onNodeWithContentDescription("Email").performTextInput("aina@example.com")
            onNodeWithContentDescription("Password").performTextInput("a password")
            onNodeWithText("Create account").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Check your email")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("We sent a link to aina@example.com.", substring = true).assertExists()
        }
    }

    @Test
    fun aForgottenPasswordGetsALink() = both {
        onNodeWithText("Forgot password?").performClick()
        waitForIdle()
        onNodeWithText("Reset your password").assertExists()
        onNodeWithContentDescription("Email").performTextInput("aina@example.com")
        onNodeWithText("Send reset link").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Check your email")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("If aina@example.com has an account, a link to reset your password is on its way.").assertExists()
        val middle = onRoot().fetchSemanticsNode().boundsInRoot.center.x
        assertEquals(middle, onNodeWithText("Back to sign in").fetchSemanticsNode().boundsInRoot.center.x, 1f)
        onNodeWithText("Back to sign in").performClick()
        onNodeWithText("Sign in to Nadi Bot").assertExists()
    }

    @Test
    fun whatTheServerDoesNotHaveIsLeftOut() {
        options = """{"password":true,"signUp":false,"passwordReset":false,"apple":false}"""
        both {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Continue with Apple")).fetchSemanticsNodes().isEmpty() }
            for (gone in listOf("Continue with Google", "or", "Forgot password?", "Sign up")) onNodeWithText(gone).assertDoesNotExist()
            onNodeWithText("Sign in").assertExists()
        }
    }

    @Test
    fun onASmallPhoneTheLastLinkCanBeReached() = screen(Nadi2FormFactor.TOUCH) {
        onNodeWithText("Sign up").performScrollTo().assertIsDisplayed()
    }
}
