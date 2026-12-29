package com.nadi2.client.ui.vault

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.vault.BotAddress
import com.nadi2.client.data.vault.ImportFileProblem
import com.nadi2.client.data.vault.ImportResult
import com.nadi2.client.data.vault.ImportRow
import com.nadi2.client.data.vault.LoginField
import com.nadi2.client.data.vault.VaultApi
import com.nadi2.client.data.vault.VaultAuth
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.vault.VaultDrop
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultPreview
import com.nadi2.client.data.vault.VaultSave
import com.nadi2.client.data.vault.VaultSecret
import com.nadi2.client.data.vault.VaultUse
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.DataStep
import com.nadi2.client.ui.FakeAccountData
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val SHOP = VaultItem("shop", "https://shop.example", VaultAuth("login"), "Shop", preview = VaultPreview("me", otp = true), policy = "allow", allBots = true, alsoOn = emptyList())
private val TOKEN = VaultItem("deploy-token", auth = VaultAuth("command"), title = "Token", policy = "allow", allBots = false, botIds = listOf("b1"))

internal class FakeVaultApi(private val account: FakeAccountData, vararg items: VaultItem) : VaultApi {
    val held = items.toMutableList()
    val saved = mutableListOf<VaultSave>()
    val sent = mutableListOf<List<ImportRow>>()
    var refuse: Nadi2Error? = null
    var reveals = 0
    var keeps: (VaultSave) -> VaultItem = { VaultItem(it.name ?: "new", it.origin, it.auth, it.title ?: "New", policy = it.policy ?: "allow", allBots = it.allBots ?: true, alsoOn = it.alsoOn.orEmpty()) }

    private fun <T> answer(value: T): Nadi2Result<T> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value)

    override suspend fun items() = Nadi2Result.Success(held.toList())
    override suspend fun save(item: VaultSave): Nadi2Result<VaultItem> {
        refuse?.let { return Nadi2Result.Failure(it) }
        saved += item
        return Nadi2Result.Success(keeps(item).also { row -> held.removeAll { it.name == row.name }; held += row })
    }
    override suspend fun remove(name: String) = answer(Unit).also { if (refuse == null) held.removeAll { it.name == name } }
    override suspend fun reveal(name: String): Nadi2Result<VaultSecret> {
        if (!account.known) return Nadi2Result.Failure(Nadi2Error.Http(403, "", "IDENTITY_CONFIRMATION_REQUIRED"))
        reveals++
        return answer(VaultSecret(fields = listOf(LoginField("Username", "me", false), LoginField("Password", "made-up", true)), otp = "JBSWY3DPEHPK3PXP"))
    }
    override suspend fun uses(name: String) = answer(listOf(VaultUse("2026-12-10T01:20:00Z", "Writer")))
    override suspend fun bots() = answer(listOf(VaultBot("b1", "Writer"), VaultBot("b2", "Old", archived = true)))
    override suspend fun botAddresses() = answer(emptyList<BotAddress>())
    override suspend fun import(rows: List<ImportRow>) = answer(ImportResult(rows.size)).also { sent += rows }
}

class VaultViewModelTest {
    private val account = FakeAccountData(known = true)
    private val api = FakeVaultApi(account, SHOP, TOKEN)

    private fun TestScope.model() = VaultViewModel(
        api, { AccountDataViewModel(account, { Nadi2Result.Success(null) }, {}, it) }, StandardTestDispatcher(testScheduler), backgroundScope,
    ).also {
        it.load()
        runCurrent()
    }

    @Test
    fun aValueIsShownOnceThePersonSaidWhoTheyAreAndGoesAfterAWhile() = runTest {
        account.known = false
        val vm = model()
        vm.open(SHOP)
        vm.reveal()
        runCurrent()
        assertEquals(DataStep.ConfirmIdentity, vm.identity.state.value.step)
        assertNull(vm.state.value.secret)
        vm.identity.confirm(IdentityProof.Password("right"))
        runCurrent()
        assertNotNull(vm.state.value.secret)
        advanceTimeBy(VaultViewModel.SHOWN_MS + 1)
        assertNull(vm.state.value.secret)
    }

    @Test
    fun nothingProtectedStaysWhenTheSectionCloses() = runTest {
        val vm = model()
        vm.open(SHOP)
        vm.edit("Shop")
        runCurrent()
        val editor = assertNotNull(vm.state.value.editor)
        assertEquals("made-up", editor.login[1].value.text.toString())
        vm.leave()
        assertNull(vm.state.value.editor)
        assertNull(vm.state.value.secret)
        assertNull(vm.state.value.opened)
        assertEquals("", editor.login[1].value.text.toString())
    }

    @Test
    fun anItemClosedWhileItWasAskedForShowsNothing() = runTest {
        val vm = model()
        vm.open(SHOP)
        vm.reveal()
        vm.back()
        runCurrent()
        assertNull(vm.state.value.secret)
        assertNull(vm.identity.state.value.step)
    }

    @Test
    fun aSaveSendsOnlyWhatChangedAndKeepsNoPassword() = runTest {
        val vm = model()
        vm.open(SHOP)
        vm.edit("Shop")
        runCurrent()
        val editor = vm.state.value.editor!!
        editor.login[1].value.setTextAndPlaceCursorAtEnd("other")
        vm.save()
        assertEquals("", editor.login[1].value.text.toString())
        runCurrent()
        val sent = api.saved.single()
        // The authenticator key was not touched, so the saved one stays.
        assertEquals("""{"fields":[{"label":"Username","value":"me","hidden":false},{"label":"Password","value":"other","hidden":true}]}""", sent.value)
        assertNull(sent.title)
        assertNull(sent.allBots)
        assertNull(sent.alsoOn)
        assertNull(vm.state.value.editor)
        assertEquals("shop", vm.state.value.opened)
    }

    @Test
    fun aFailedSaveKeepsTheFormAndTheKeyButNotThePassword() = runTest {
        val vm = model()
        vm.open(SHOP)
        vm.edit("Shop")
        runCurrent()
        api.refuse = Nadi2Error.Network("offline")
        vm.save()
        runCurrent()
        val editor = assertNotNull(vm.state.value.editor)
        assertNotNull(vm.state.value.problem)
        assertEquals("JBSWY3DPEHPK3PXP", editor.key.text.toString())
        assertEquals("", editor.login[1].value.text.toString())
        assertNull(editor.result())
    }

    @Test
    fun aVariableKeepsItsValueWhenTheFieldIsLeftEmpty() = runTest {
        val vm = model()
        vm.open(TOKEN)
        vm.edit("Token")
        val editor = vm.state.value.editor!!
        assertEquals(0, api.reveals)
        editor.title.setTextAndPlaceCursorAtEnd("Deploys")
        editor.turnAllBots(true, vm.state.value.bots.orEmpty())
        vm.save()
        runCurrent()
        val sent = api.saved.single()
        assertNull(sent.value)
        assertEquals("deploy-token", sent.name)
        assertEquals("Deploys", sent.title)
        assertEquals(true to emptyList<String>(), sent.allBots to sent.botIds)
    }

    @Test
    fun onlyBotsInUseAreChosenAndOnlyALoginAsksFirst() = runTest {
        val vm = model()
        vm.add(VaultKind.API_KEY, "Username" to "Password")
        val key = vm.state.value.editor!!
        assertEquals(listOf("allow", "off"), key.policies)
        assertEquals(listOf("b1"), key.choices(vm.state.value.bots.orEmpty()).map { it.id })
        key.turnAllBots(false, vm.state.value.bots.orEmpty())
        assertEquals(listOf("b1"), key.botIds)
        vm.back()
        vm.add(VaultKind.LOGIN, "Username" to "Password")
        assertEquals(listOf("allow", "ask", "off"), vm.state.value.editor!!.policies)
        vm.back()
        vm.add(VaultKind.CONTACT, "Username" to "Password")
        assertTrue(vm.state.value.editor!!.policies.isEmpty())
    }

    @Test
    fun whatAnOlderServerLeftOutOpensTheItemAndSaysSo() = runTest {
        api.keeps = { VaultItem("new", it.origin, it.auth, "New") }
        val vm = model()
        vm.chooseNew()
        vm.add(VaultKind.LOGIN, "Username" to "Password")
        val editor = vm.state.value.editor!!
        editor.origin.setTextAndPlaceCursorAtEnd("https://new.example")
        editor.login.forEach { it.value.setTextAndPlaceCursorAtEnd("x") }
        editor.policy = VaultItem.ASK
        vm.save()
        runCurrent()
        assertEquals("new", vm.state.value.opened)
        assertEquals(listOf(VaultDrop.ASK), vm.state.value.drops)
        assertFalse(vm.state.value.adding)
    }

    @Test
    fun aRemovedItemClosesAndAFailedRemovalStays() = runTest {
        val vm = model()
        vm.open(SHOP)
        vm.askToRemove()
        api.refuse = Nadi2Error.Network("offline")
        vm.remove()
        runCurrent()
        assertEquals("shop", vm.state.value.opened)
        assertNotNull(vm.state.value.problem)
        api.refuse = null
        vm.remove()
        runCurrent()
        assertNull(vm.state.value.opened)
        assertEquals(listOf(TOKEN), vm.state.value.items)
    }

    @Test
    fun anExportIsReadHereReviewedAndSent() = runTest {
        val vm = model()
        vm.chooseNew()
        var discarded = false
        vm.review(BytesUploadBody("url,username,password\nhttps://a.example,me,1\nhttps://shop.example,me,2".encodeToByteArray())) { discarded = true }
        runCurrent()
        assertTrue(discarded)
        assertEquals(1, vm.state.value.import!!.plan!!.adds(null))
        assertTrue(api.sent.isEmpty())
        vm.import()
        runCurrent()
        assertEquals("https://a.example", api.sent.single().single().origin)
        assertNotNull(vm.state.value.import!!.result)
        vm.back()
        assertFalse(vm.state.value.adding)
        vm.chooseNew()
        vm.review(BytesUploadBody("nothing".encodeToByteArray())) { }
        runCurrent()
        assertEquals(ImportFileProblem.NO_LOGINS, vm.state.value.import!!.problem)
    }

    @Test
    fun anExportReadBeforeTheItemsStillFindsTheOnesSaved() = runTest {
        val vm = VaultViewModel(api, { AccountDataViewModel(account, { Nadi2Result.Success(null) }, {}, it) }, StandardTestDispatcher(testScheduler), backgroundScope)
        vm.chooseNew()
        vm.review(BytesUploadBody("url,username,password\nhttps://a.example,me,1\nhttps://shop.example,me,2".encodeToByteArray())) { }
        runCurrent()
        assertEquals(1, vm.state.value.import!!.plan!!.adds(null))
    }
}
