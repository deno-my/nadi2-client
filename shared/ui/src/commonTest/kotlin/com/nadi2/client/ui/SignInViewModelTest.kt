package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.SignUpCode
import com.nadi2.client.data.auth.AccountApi
import com.nadi2.client.data.auth.DevicePasskeys
import com.nadi2.client.data.auth.EmailLinkAnswer
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.PasskeyChallenge
import com.nadi2.client.data.auth.PasskeyCreation
import com.nadi2.client.data.auth.PasskeyRequest
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SignInAnswer
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject

class SignInViewModelTest {
    private class FakeAccounts : AccountApi {
        val calls = mutableListOf<String>()
        var options: Nadi2Result<SignInOptions> = Nadi2Result.Success(SignInOptions(resetUrl = "https://example.test/reset"))
        var answer: Nadi2Result<SignInAnswer> = Nadi2Result.Success(SignInAnswer.Token("t"))
        var emails: Nadi2Result<Unit> = Nadi2Result.Success(Unit)
        var hold: CompletableDeferred<Unit>? = null

        override suspend fun options() = options
        override suspend fun signIn(email: String, password: String) = answer.also { calls += "in $email"; hold?.await() }
        override suspend fun signUp(name: String, email: String, password: String) = answer.also { calls += "up $name $email" }
        override suspend fun signInWith(credential: SocialCredential) = answer.also { calls += "social ${credential::class.simpleName}" }
        override suspend fun sendCode(email: String) = emails.also { calls += "code to $email" }
        override suspend fun signInWithCode(email: String, code: String) = answer.also { calls += "code $email $code" }
        override suspend fun passkeyChallenge() = Nadi2Result.Success(PasskeyChallenge("c1", PasskeyRequest("example.test", byteArrayOf(1))))
        override suspend fun signInWithPasskey(ceremony: String, response: JsonObject) = answer.also { calls += "passkey $ceremony $response" }
        override suspend fun requestPasswordReset(email: String, redirectTo: String?) = emails.also { calls += "reset $email $redirectTo" }
        override suspend fun resendVerification(email: String) = emails
        override suspend fun openEmailLink(token: String) = Nadi2Result.Success(EmailLinkAnswer.VERIFIED)
        override fun close() = Unit
    }

    private class FakeSocial(val answer: Nadi2Result<SocialCredential?>) : SocialSignIn {
        override val providers = SocialProvider.entries.toSet()
        override suspend fun credential(provider: SocialProvider, options: SignInOptions) = answer
    }

    /** A device with passkeys, whose sheet gives [signed]. */
    private class FakePasskeys(val signed: Nadi2Result<JsonObject?>) : SocialSignIn by SocialSignIn.None {
        override val passkeys = object : DevicePasskeys {
            override suspend fun create(options: PasskeyCreation) = signed
            override suspend fun sign(options: PasskeyRequest) = signed
        }
    }

    private val accounts = FakeAccounts()
    private lateinit var session: SessionManager

    private val preferences = InMemoryLocalPreferences()

    private suspend fun TestScope.model(social: SocialSignIn = SocialSignIn.None): SignInViewModel {
        session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config("https://example.test"), accounts = { accounts })
        session.restore()
        return SignInViewModel(session, social, preferences, TestScope(UnconfinedTestDispatcher(testScheduler)))
    }

    private fun SignInViewModel.fill(email: String = "aina@example.com", password: String = "a password", name: String = "Aina") {
        this.name.setTextAndPlaceCursorAtEnd(name)
        this.email.setTextAndPlaceCursorAtEnd(email)
        this.password.setTextAndPlaceCursorAtEnd(password)
    }

    @Test
    fun anEmailAndPasswordSignIn() = runTest {
        val model = model()
        model.fill()
        model.submit()
        assertEquals(listOf("in aina@example.com"), accounts.calls)
        assertIs<SessionState.SignedIn>(session.state.value)
    }

    @Test
    fun emptyFieldsAreAskedForAndNothingIsSent() = runTest {
        val model = model()
        model.submit()
        assertEquals(SignInError.Field(FieldProblem.EMAIL), model.state.value.error)
        model.fill(password = "")
        model.submit()
        assertEquals(SignInError.Field(FieldProblem.PASSWORD), model.state.value.error)
        model.open(SignInPage.SIGN_UP)
        assertNull(model.state.value.error)
        model.fill(name = " ")
        model.submit()
        assertEquals(SignInError.Field(FieldProblem.NAME), model.state.value.error)
        model.fill(password = "short")
        model.submit()
        assertEquals(SignInError.Field(FieldProblem.SHORT_PASSWORD), model.state.value.error)
        assertEquals(emptyList(), accounts.calls)
    }

    @Test
    fun aReferralCodeIsKeptUntilTheAccountExists() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(referralCodeDays = 30))
        accounts.answer = Nadi2Result.Success(SignInAnswer.VerifyEmail)
        val model = model()
        model.open(SignInPage.SIGN_UP)
        model.fill()
        model.referralCode.setTextAndPlaceCursorAtEnd("FARID20")
        model.submit()
        // The address is verified first. Signing in afterwards leaves the code as it is, also after a restart.
        assertEquals("farid20", SignUpCode(preferences).typed)
        model.open(SignInPage.SIGN_IN)
        accounts.answer = Nadi2Result.Success(SignInAnswer.Token("t"))
        model.submit()
        assertEquals("farid20", SignUpCode(preferences).typed)
        // Who opens the form next may be someone else, and is not shown it.
        assertEquals("", model().referralCode.text.toString())
        assertEquals("farid20", SignUpCode(preferences).typed)
    }

    @Test
    fun aReferralCodeIsKeptForAppleAndGoogleAndNeverStopsAnyone() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(referralCodeDays = 30))
        val model = model(FakeSocial(Nadi2Result.Success(SocialCredential.Apple("i", "n", null))))
        model.open(SignInPage.SIGN_UP)
        model.referralCode.setTextAndPlaceCursorAtEnd("no!")
        model.signInWith(SocialProvider.APPLE)
        assertIs<SessionState.SignedIn>(session.state.value)
        assertEquals("no!", SignUpCode(preferences).typed)
    }

    @Test
    fun aReferralCodeIsDroppedWhenAppleOrGoogleMadeNoAccount() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(referralCodeDays = 30))
        for (answer in listOf(Nadi2Result.Success(null), Nadi2Result.Failure(Nadi2Error.Unexpected("No")))) {
            val model = model(FakeSocial(answer))
            model.open(SignInPage.SIGN_UP)
            model.referralCode.setTextAndPlaceCursorAtEnd("farid20")
            model.signInWith(SocialProvider.APPLE)
            assertEquals("", SignUpCode(preferences).typed)
            // It is still in the form for the next try.
            assertEquals("farid20", model.referralCode.text.toString())
        }
        // The app was closed while Apple asked.
        SignUpCode(preferences).keep("farid20", 30, null)
        model()
        assertEquals("", SignUpCode(preferences).typed)
    }

    @Test
    fun aServerWithoutReferralCodesKeepsNone() = runTest {
        val model = model()
        model.open(SignInPage.SIGN_UP)
        model.fill()
        model.referralCode.setTextAndPlaceCursorAtEnd("farid20")
        model.submit()
        assertEquals("", SignUpCode(preferences).typed)
    }

    @Test
    fun aLikelyTypoInANewAccountsEmailIsAskedAboutOnce() = runTest {
        val model = model()
        model.open(SignInPage.SIGN_UP)
        model.fill(email = "aina@gmial.com")
        model.submit()
        assertEquals("aina@gmail.com", model.state.value.emailSuggestion)
        assertEquals(emptyList(), accounts.calls)
        // Pressed again as it is, the address is meant.
        model.submit()
        assertEquals(listOf("up Aina aina@gmial.com"), accounts.calls)
    }

    @Test
    fun theSuggestedAddressIsTakenWithAPress() = runTest {
        val model = model()
        model.open(SignInPage.SIGN_UP)
        model.fill(email = "aina@gmail.con")
        model.checkEmail(typed = true)
        model.acceptSuggestion()
        assertEquals("aina@gmail.com", model.email.text.toString())
        assertNull(model.state.value.emailSuggestion)
        // An account that exists has the address it has.
        model.open(SignInPage.SIGN_IN)
        model.fill(email = "aina@gmail.con")
        model.checkEmail(typed = true)
        assertNull(model.state.value.emailSuggestion)
    }

    @Test
    fun theWayInThatWorkedIsRememberedAndOneThatFailedIsNot() = runTest {
        accounts.answer = Nadi2Result.Failure(Nadi2Error.Unauthorized("x"))
        model().apply { fill() }.submit()
        assertNull(model().state.value.lastUsed)
        accounts.answer = Nadi2Result.Success(SignInAnswer.Token("t"))
        model(FakeSocial(Nadi2Result.Success(SocialCredential.Apple("i", "n", null)))).signInWith(SocialProvider.APPLE)
        assertEquals(SignInWork.APPLE, model().state.value.lastUsed)
    }

    @Test
    fun aWrongPasswordStaysOnThePage() = runTest {
        accounts.answer = Nadi2Result.Failure(Nadi2Error.Unauthorized("x"))
        val model = model()
        model.fill()
        model.submit()
        assertIs<SignInError.Refused>(model.state.value.error)
        assertEquals(SignInPage.SIGN_IN, model.state.value.page)
        assertNull(model.state.value.busy)
    }

    @Test
    fun aNewAccountMayHaveToVerifyItsEmail() = runTest {
        accounts.answer = Nadi2Result.Success(SignInAnswer.VerifyEmail)
        val model = model()
        model.open(SignInPage.SIGN_UP)
        model.fill()
        model.submit()
        assertEquals(SignInPage.VERIFY_SENT, model.state.value.page)
        assertEquals("aina@example.com", model.state.value.sentTo)
        // The password does not wait in memory on a page that does not ask for it.
        assertEquals("", model.password.text.toString())
    }

    @Test
    fun aResetLinkIsAskedForWithTheEmailTypedSoFar() = runTest {
        val model = model()
        model.fill()
        model.open(SignInPage.FORGOT)
        model.submit()
        assertEquals(listOf("reset aina@example.com https://example.test/reset"), accounts.calls)
        assertEquals(SignInPage.RESET_SENT, model.state.value.page)
        model.back()
        assertEquals(SignInPage.SIGN_IN, model.state.value.page)
    }

    @Test
    fun appleSignsInAndCancellingSaysNothing() = runTest {
        model(FakeSocial(Nadi2Result.Success(SocialCredential.Apple("i", "n", null)))).signInWith(SocialProvider.APPLE)
        assertEquals(listOf("social Apple"), accounts.calls)
        assertIs<SessionState.SignedIn>(session.state.value)
        val cancelled = model(FakeSocial(Nadi2Result.Success(null)))
        cancelled.signInWith(SocialProvider.GOOGLE)
        assertNull(cancelled.state.value.error)
        assertNull(cancelled.state.value.busy)
        assertEquals(1, accounts.calls.size)
    }

    @Test
    fun onlyTheWaysInThatBothSidesHaveAreShown() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(providers = setOf(SocialProvider.GOOGLE)))
        assertEquals(listOf(SocialProvider.GOOGLE), model(FakeSocial(Nadi2Result.Success(null))).state.value.providers)
        assertEquals(emptyList(), model().state.value.providers)
        // A server that cannot be asked hides nothing.
        accounts.options = Nadi2Result.Failure(Nadi2Error.Network("x"))
        assertEquals(SocialProvider.entries, model(FakeSocial(Nadi2Result.Success(null))).state.value.providers)
    }

    @Test
    fun aSecondPressWhileWorkingSendsNothing() = runTest {
        accounts.hold = CompletableDeferred()
        val model = model()
        model.fill()
        model.submit()
        model.submit()
        assertEquals(SignInWork.EMAIL, model.state.value.busy)
        assertEquals(1, accounts.calls.size)
    }

    @Test
    fun anEmptyPasswordAsksForACodeWhichThenSignsIn() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(emailCode = true))
        val model = model()
        model.fill(password = "")
        model.submit()
        assertEquals(SignInPage.CODE, model.state.value.page)
        assertEquals("aina@example.com", model.state.value.sentTo)

        model.code.setTextAndPlaceCursorAtEnd("41")
        model.submit()
        assertEquals(listOf("code to aina@example.com"), accounts.calls)
        accounts.answer = Nadi2Result.Failure(Nadi2Error.Http(400, "", "INVALID_OTP"))
        model.code.setTextAndPlaceCursorAtEnd("418205")
        model.submit()
        assertIs<SignInError.Refused>(model.state.value.error)

        model.sendNewCode()
        assertEquals("", model.code.text.toString())
        assertNull(model.state.value.error)
        accounts.answer = Nadi2Result.Success(SignInAnswer.Token("t"))
        model.code.setTextAndPlaceCursorAtEnd("418206")
        model.submit()
        assertIs<SessionState.SignedIn>(session.state.value)
    }

    @Test
    fun aServerWithoutCodesStillAsksForThePassword() = runTest {
        val model = model()
        model.fill(password = "")
        model.submit()
        assertEquals(SignInError.Field(FieldProblem.PASSWORD), model.state.value.error)
        assertEquals(emptyList(), accounts.calls)
    }

    @Test
    fun aPasskeySignsInAndCancellingItSaysNothing() = runTest {
        accounts.options = Nadi2Result.Success(SignInOptions(passkeys = true))
        assertEquals(false, model().state.value.passkeys)

        val cancelled = model(FakePasskeys(Nadi2Result.Success(null)))
        assertEquals(true, cancelled.state.value.passkeys)
        cancelled.signInWithPasskey()
        assertNull(cancelled.state.value.error)
        assertNull(cancelled.state.value.busy)
        assertEquals(emptyList(), accounts.calls)

        accounts.answer = Nadi2Result.Failure(Nadi2Error.Unauthorized(""))
        val refused = model(FakePasskeys(Nadi2Result.Success(JsonObject(emptyMap()))))
        refused.signInWithPasskey()
        assertEquals(SignInError.PasskeyFailed, refused.state.value.error)

        accounts.answer = Nadi2Result.Success(SignInAnswer.Token("t"))
        refused.signInWithPasskey()
        assertEquals("passkey c1 {}", accounts.calls.last())
        assertIs<SessionState.SignedIn>(session.state.value)
    }
}
