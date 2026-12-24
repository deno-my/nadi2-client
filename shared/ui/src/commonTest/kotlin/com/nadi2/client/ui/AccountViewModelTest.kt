package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.AccountSettingsApi
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.DevicePasskeys
import com.nadi2.client.data.auth.Passkey
import com.nadi2.client.data.auth.PasskeyChallenge
import com.nadi2.client.data.auth.PasskeyCreation
import com.nadi2.client.data.auth.PasskeyRequest
import com.nadi2.client.data.auth.SignedInAgain
import com.nadi2.client.data.auth.SingleSignOn
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SubscriptionStore
import kotlin.test.assertIs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

/** An account that takes every change; [refuse] makes the next ones fail. */
class FakeAccountSettings(
    var security: Nadi2Result<AccountSecurity> = Nadi2Result.Success(AccountSecurity(hasPassword = true, passwordChangeEnabled = true, linkedProviderIds = listOf("credential"), passkeys = true)),
    var keys: List<Passkey> = listOf(Passkey("k1", "Aina's iPhone"), Passkey("k2", "MacBook Air")),
    var store: SubscriptionStore? = null,
) : AccountSettingsApi {
    val done = mutableListOf<String>()
    var refuse: Nadi2Error? = null

    private fun <T> answer(what: String, value: T): Nadi2Result<T> {
        refuse?.let { return Nadi2Result.Failure(it) }
        done += what
        return Nadi2Result.Success(value)
    }

    override suspend fun security() = security
    override suspend fun rename(name: String) = answer("name $name", Unit)
    override suspend fun changePassword(current: String, new: String) = answer("password $current $new", "next-token")
    override suspend fun link(credential: SocialCredential) = answer(if (credential is SocialCredential.Google) "google ${credential.code}" else "apple", Unit)
    override suspend fun passkeyChallenge() = Nadi2Result.Success(PasskeyChallenge("c1", PasskeyCreation("example.test", byteArrayOf(1), byteArrayOf(1), "aina", emptyList())))
    override suspend fun addPasskey(ceremony: String, response: JsonObject) = answer("add passkey $ceremony", Passkey("k3"))
    override suspend fun passkeys() = Nadi2Result.Success(keys)
    override suspend fun renamePasskey(id: String, name: String) = answer("passkey $id $name", Unit)
    override suspend fun removePasskey(id: String) = answer("remove $id", Unit)
    override suspend fun storeSubscription() = Nadi2Result.Success(store)
    override suspend fun sendDeletionCode() = answer("code", Unit)
    override suspend fun delete(proof: DeletionProof) = answer(
        when (proof) {
            is DeletionProof.Password -> "delete with password ${proof.password}"
            is DeletionProof.Code -> "delete with code ${proof.code}"
            DeletionProof.SignedInAgain -> "delete signed in again"
        },
        Unit,
    )
}

class AccountViewModelTest {
    private val api = FakeAccountSettings()
    private var google: suspend () -> Nadi2Result<SocialCredential.Google?> = { Nadi2Result.Success(SocialCredential.Google("c", "v", "r", "i")) }
    private val data = FakeAccountData()
    private var signedIn: SignedInAgain? = SignedInAgain("c", "v", "r")
    private var made: Nadi2Result<JsonObject?> = Nadi2Result.Success(JsonObject(emptyMap()))
    private val device = object : DevicePasskeys {
        override suspend fun create(options: PasskeyCreation) = made
        override suspend fun sign(options: PasskeyRequest) = Nadi2Result.Success(null)
    }
    private var named = 0
    private val tokens = mutableListOf<String>()
    private var deleted = false

    private fun TestScope.model() = AccountViewModel(
        api, { SocialProvider.entries.toSet() }, { provider -> if (provider == SocialProvider.GOOGLE) google() else Nadi2Result.Success(SocialCredential.Apple("t", "n", null)) }, { named++ }, { tokens += it }, { deleted = true },
        devicePasskeys = device, dataApi = data, askToSignIn = { Nadi2Result.Success(signedIn) },
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
    ).also { it.load() }

    private val AccountViewModel.now get() = state.value

    @Test
    fun aNameIsSavedAndTheAccountReadAgain() = runTest {
        val model = model()
        model.open(AccountStep.Name)
        model.rename(" Aina R. ")
        assertEquals(listOf("name Aina R."), api.done)
        assertEquals(1, named)
        assertNull(model.now.step)
    }

    @Test
    fun aNewPasswordIsCheckedHereFirstAndItsTokenReplacesTheOldOne() = runTest {
        val model = model()
        model.open(AccountStep.Password)
        model.changePassword("old password", "short", "short")
        assertEquals(AccountIssue.ShortPassword, model.now.issue)
        model.changePassword("old password", "new password", "new passwort")
        assertEquals(AccountIssue.PasswordsDiffer, model.now.issue)
        assertTrue(api.done.isEmpty())
        val wrong = Nadi2Error.Http(400, "Invalid password", "INVALID_PASSWORD")
        api.refuse = wrong
        model.changePassword("wrong", "new password", "new password")
        assertEquals(AccountIssue.Refused(wrong), model.now.issue)
        assertTrue(tokens.isEmpty())
        api.refuse = null
        model.changePassword("old password", "new password", "new password")
        assertEquals(listOf("next-token"), tokens)
    }

    @Test
    fun passkeysAreRenamedAndRemovedInTheList() = runTest {
        val model = model()
        val (phone, mac) = model.now.passkeys
        model.renamePasskey(phone, "Aina's iPhone 17")
        model.open(AccountStep.RemovePasskey(mac))
        model.removePasskey(mac)
        assertEquals(listOf("Aina's iPhone 17"), model.now.passkeys.map { it.name })
        assertEquals(listOf("passkey k1 Aina's iPhone 17", "remove k2"), api.done)
        assertNull(model.now.step)
    }

    @Test
    fun googleCanBeTriedAgainWhenItsPageNeverAnswers() = runTest {
        google = { CompletableDeferred<Nothing>().await() }
        val model = model()
        model.link(SocialProvider.GOOGLE)
        assertEquals(SocialProvider.GOOGLE, model.now.linking)
        // The rest of the page works meanwhile.
        model.open(AccountStep.Name)
        assertEquals(AccountStep.Name, model.now.step)
        google = { Nadi2Result.Success(null) }
        model.link(SocialProvider.GOOGLE)
        assertNull(model.now.linking)
        assertTrue(api.done.isEmpty())
        google = { Nadi2Result.Success(SocialCredential.Google("c", "v", "r", "i")) }
        api.security = Nadi2Result.Success(AccountSecurity(hasPassword = true, linkedProviderIds = listOf("google")))
        model.link(SocialProvider.GOOGLE)
        assertEquals(listOf("google c"), api.done)
        assertTrue(model.now.security!!.googleLinked)
    }

    @Test
    fun deletingSaysWhichStoreKeepsBillingAndSignsOutOnlyOnceItIsDone() = runTest {
        api.store = SubscriptionStore.APP_STORE
        val model = model()
        model.open(AccountStep.Delete)
        assertEquals(SubscriptionStore.APP_STORE, model.now.store)
        api.refuse = Nadi2Error.Http(400, "Invalid password", "INVALID_PASSWORD")
        model.delete(DeletionProof.Password("wrong"))
        assertFalse(deleted)
        assertEquals(AccountStep.Delete, model.now.step)
        api.refuse = null
        model.delete(DeletionProof.Password("right"))
        assertTrue(deleted)
    }

    @Test
    fun anAccountWithoutAPasswordIsDeletedWithACode() = runTest {
        api.security = Nadi2Result.Success(AccountSecurity(hasPassword = false, emailDeletion = true))
        val model = model()
        model.open(AccountStep.Delete)
        model.sendDeletionCode()
        assertTrue(model.now.codeSent)
        model.delete(DeletionProof.Code("123456"))
        assertEquals(listOf("code", "delete with code 123456"), api.done)
    }

    @Test
    fun anOlderServerShowsNothingAndALostConnectionIsSaid() = runTest {
        api.security = Nadi2Result.Failure(Nadi2Error.Http(404, "Not found"))
        assertEquals(AccountUiState(), model().now)
        val offline = Nadi2Error.Network("offline")
        api.security = Nadi2Result.Failure(offline)
        assertEquals(offline, model().now.loadError)
    }

    @Test
    fun appleIsLinkedToo() = runTest {
        val model = model()
        model.link(SocialProvider.APPLE)
        assertEquals(listOf("apple"), api.done)
        assertNull(model.now.linkIssue)
        assertNull(model.now.linking)
    }

    @Test
    fun aPasskeyIsAddedWhereTheServerAndTheAppCan() = runTest {
        assertEquals(false, model().now.canAddPasskey)
        api.security = Nadi2Result.Success(AccountSecurity(hasPassword = true, passkeys = true, addPasskeys = true, offerPasskey = true))
        val model = model()
        assertEquals(true, model.now.canAddPasskey)
        assertEquals(false, model.now.offersPasskey)

        made = Nadi2Result.Success(null)
        model.addPasskey()
        assertEquals(emptyList(), api.done)
        assertNull(model.now.passkeyIssue)
        made = Nadi2Result.Failure(Nadi2Error.Unexpected("developer words"))
        model.addPasskey()
        assertEquals(AccountIssue.PasskeyFailed, model.now.passkeyIssue)
        made = Nadi2Result.Success(JsonObject(emptyMap()))
        model.addPasskey()
        assertEquals("k3", model.now.passkeys.last().id)
        assertNull(model.now.passkeyIssue)

        api.keys = emptyList()
        assertEquals(true, model().now.offersPasskey)
    }

    @Test
    fun anOrganizationsAccountSignsInAgainBeforeItIsDeleted() = runTest {
        api.security = Nadi2Result.Success(AccountSecurity(hasPassword = false, sso = SingleSignOn("Acme"), ssoLinked = true))
        val model = model()
        model.open(AccountStep.Delete)
        signedIn = null
        model.signInAgain()
        assertEquals(false, model.now.signedInAgain)
        signedIn = SignedInAgain("c", "v", "r")
        data.refuse = Nadi2Error.Http(403, "", "DIFFERENT_ACCOUNT")
        model.signInAgain()
        assertIs<AccountIssue.Refused>(model.now.issue)
        data.refuse = null
        model.signInAgain()
        assertEquals(true, model.now.signedInAgain)
        model.delete(DeletionProof.SignedInAgain)
        assertEquals(true, deleted)
    }
}
