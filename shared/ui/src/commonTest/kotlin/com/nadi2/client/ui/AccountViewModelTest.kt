package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.AccountSettingsApi
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.Passkey
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SubscriptionStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    override suspend fun linkGoogle(credential: SocialCredential.Google) = answer("google ${credential.code}", Unit)
    override suspend fun passkeys() = Nadi2Result.Success(keys)
    override suspend fun renamePasskey(id: String, name: String) = answer("passkey $id $name", Unit)
    override suspend fun removePasskey(id: String) = answer("remove $id", Unit)
    override suspend fun storeSubscription() = Nadi2Result.Success(store)
    override suspend fun sendDeletionCode() = answer("code", Unit)
    override suspend fun delete(proof: DeletionProof) = answer(
        when (proof) {
            is DeletionProof.Password -> "delete with password ${proof.password}"
            is DeletionProof.Code -> "delete with code ${proof.code}"
        },
        Unit,
    )
}

class AccountViewModelTest {
    private val api = FakeAccountSettings()
    private var google: suspend () -> Nadi2Result<SocialCredential.Google?> = { Nadi2Result.Success(SocialCredential.Google("c", "v", "r", "i")) }
    private var named = 0
    private val tokens = mutableListOf<String>()
    private var deleted = false

    private fun TestScope.model() = AccountViewModel(
        api, { true }, { google() }, { named++ }, { tokens += it }, { deleted = true },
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
        model.linkGoogle()
        assertTrue(model.now.linking)
        // The rest of the page works meanwhile.
        model.open(AccountStep.Name)
        assertEquals(AccountStep.Name, model.now.step)
        google = { Nadi2Result.Success(null) }
        model.linkGoogle()
        assertFalse(model.now.linking)
        assertTrue(api.done.isEmpty())
        google = { Nadi2Result.Success(SocialCredential.Google("c", "v", "r", "i")) }
        api.security = Nadi2Result.Success(AccountSecurity(hasPassword = true, linkedProviderIds = listOf("google")))
        model.linkGoogle()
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
}
