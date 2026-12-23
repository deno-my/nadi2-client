package com.nadi2.client.ui

import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.UploadBody
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountDataApi
import com.nadi2.client.data.auth.ApiKey
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.auth.SignedInAgain
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A server that wants to know who is there until it was told. */
class FakeAccountData(var known: Boolean = false) : AccountDataApi {
    val done = mutableListOf<String>()
    var refuse: Nadi2Error? = null

    private fun <T> answer(what: String, value: T, asks: Boolean = false): Nadi2Result<T> {
        refuse?.let { return Nadi2Result.Failure(it) }
        if (asks && !known) return Nadi2Result.Failure(Nadi2Error.Http(403, "", "IDENTITY_CONFIRMATION_REQUIRED"))
        done += what
        return Nadi2Result.Success(value)
    }

    override suspend fun sendIdentityCode() = answer("send code", Unit)
    override suspend fun confirm(proof: IdentityProof) = answer("confirm ${proof::class.simpleName}", Unit).also { if (refuse == null) known = true }
    override suspend fun keys() = Nadi2Result.Success(listOf(ApiKey("k1", "Home server", "nk_7fQ2")))
    override suspend fun createKey(name: String) = answer("create $name", "nk_whole", asks = true)
    override suspend fun removeKey(id: String) = answer("remove $id", Unit)
    override suspend fun exportUrl() = answer("export", "https://example.test/api/account/export?token=t", asks = true)
    override suspend fun import(zip: UploadBody) = answer("import ${zip.length}", Unit)
}

class AccountDataViewModelTest {
    private val api = FakeAccountData()
    private val opened = mutableListOf<String>()

    private fun TestScope.model() =
        AccountDataViewModel(api, { Nadi2Result.Success(SignedInAgain("c", "v", "r")) }, { opened += it }, TestScope(UnconfinedTestDispatcher(testScheduler))).also { it.load() }

    @Test
    fun aKeyIsMadeOnceTheServerKnowsWhoIsThere() = runTest {
        val model = model()
        model.open(DataStep.NewKey)
        model.createKey(" Backup ")
        assertEquals(DataStep.ConfirmIdentity, model.state.value.step)
        assertNull(model.state.value.issue)

        api.refuse = Nadi2Error.Http(400, "", "INVALID_PASSWORD")
        model.confirm(IdentityProof.Password("wrong"))
        assertEquals(DataStep.ConfirmIdentity, model.state.value.step)
        assertNotNull(model.state.value.issue)

        api.refuse = null
        model.confirm(IdentityProof.Password("right"))
        val made = assertIs<DataStep.KeyMade>(model.state.value.step)
        assertEquals("Backup" to "nk_whole", made.name to made.key)
        model.createKey("Another")
        assertEquals(listOf("confirm Password", "create Backup", "create Another"), api.done)
    }

    @Test
    fun closingTheQuestionDropsWhatWaitedForIt() = runTest {
        val model = model()
        model.export()
        assertEquals(DataWork.EXPORT, model.state.value.moving)
        model.close()
        assertNull(model.state.value.moving)
        model.open(DataStep.ConfirmIdentity)
        model.confirm(IdentityProof.Code("123456"))
        assertEquals(emptyList(), opened)
        assertNull(model.state.value.step)
    }

    @Test
    fun anExportOpensInTheBrowserAfterSigningInAgainThere() = runTest {
        val model = model()
        model.export()
        model.signInAgain()
        assertEquals(listOf("confirm Browser", "export"), api.done)
        assertEquals(listOf("https://example.test/api/account/export?token=t"), opened)
        assertNull(model.state.value.moving)
    }

    @Test
    fun onlyAZipIsImported() = runTest {
        val model = model()
        var discarded = 0
        model.import("photo.png", BytesUploadBody(ByteArray(3))) { discarded++ }
        assertEquals(true, model.state.value.notAnExport)
        assertEquals(emptyList(), api.done)
        model.import("nadi.ZIP", BytesUploadBody(ByteArray(3))) { discarded++ }
        assertEquals(listOf("import 3"), api.done)
        assertEquals(true, model.state.value.imported)
        assertEquals(2, discarded)
    }
}
