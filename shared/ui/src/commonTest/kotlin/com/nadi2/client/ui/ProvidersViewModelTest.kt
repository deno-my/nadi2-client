package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.models.ConnectRequest
import com.nadi2.client.data.models.ConnectionKind
import com.nadi2.client.data.models.CreditStatus
import com.nadi2.client.data.models.DisconnectPreview
import com.nadi2.client.data.models.ModelLimits
import com.nadi2.client.data.models.ProviderCatalog
import com.nadi2.client.data.models.ProviderConnection
import com.nadi2.client.data.models.ProviderModel
import com.nadi2.client.data.models.ProviderOffer
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.models.ProviderSignIn
import com.nadi2.client.data.models.ServerHeader
import com.nadi2.client.data.models.ServerProtocol
import com.nadi2.client.data.models.SignInStatus
import com.nadi2.client.data.models.SignInStop
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal const val FAKE_KEY = "fake-key-for-tests"

/** Providers kept in memory, answering as the server would. */
internal class FakeProviderRepository : ProviderRepository {
    val openRouter = ProviderOffer("openrouter", "OpenRouter", models = listOf(ProviderModel("a", "Model A", contextWindow = 1_000, maxTokens = 100)))
    val claude = ProviderOffer("claude", "Claude", signsIn = true, signInLabel = "Sign in with Claude")
    val chatGpt = ProviderOffer("openai-codex", "ChatGPT subscription", takesKey = false, signsIn = true, signInLabel = "Sign in with ChatGPT")
    val server = ProviderOffer("openai-compatible", "OpenAI-compatible")

    val connections = mutableListOf(ProviderConnection("c1", "openrouter", "OpenRouter", "Work", ConnectionKind.API_KEY, modelId = "a", hasKey = true, catalog = openRouter.models))
    val requests = mutableListOf<ConnectRequest>()
    val codes = mutableListOf<String>()
    val cancels = mutableListOf<SignInStop>()
    val limits = mutableListOf<ModelLimits>()
    var refuse: Nadi2Error? = null
    var gate: CompletableDeferred<Unit>? = null
    var userCode: String? = "AB-CD"
    var status: SignInStatus = SignInStatus.Pending
    var served: List<String>? = listOf("m1", "m2")
    var firstConnection = false

    private fun <T> answer(value: T): Nadi2Result<T> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value)

    override suspend fun load() = Nadi2Result.Success(ProviderCatalog(connections.toList(), listOf(openRouter, claude, chatGpt, server), CreditStatus(12.4), firstConnection))

    override suspend fun connect(request: ConnectRequest): Nadi2Result<String> {
        requests += request
        gate?.await()
        refuse?.let { return Nadi2Result.Failure(it) }
        request.connectionId?.let { return Nadi2Result.Success(it) }
        connections += ProviderConnection("new", request.provider, request.label.orEmpty(), null, ConnectionKind.API_KEY)
        return Nadi2Result.Success("new")
    }

    override suspend fun probe(baseUrl: String, connectionId: String?, apiKey: String?, headers: List<ServerHeader>?, protocol: ServerProtocol) =
        served?.let { Nadi2Result.Success(it) } ?: Nadi2Result.Failure(Nadi2Error.Http(400, "No answer"))

    override suspend fun beginSignIn(provider: String, connectionId: String?, label: String?, modelId: String?, makeDefault: Boolean) =
        answer(ProviderSignIn("l1", "https://example.test/device", 900, userCode))

    override suspend fun signInStatus(id: String) = Nadi2Result.Success(status)

    override suspend fun submitCode(id: String, code: String): Nadi2Result<Unit> {
        codes += code
        return answer(Unit)
    }

    override suspend fun finishSignIn(id: String): Nadi2Result<String> {
        connections += ProviderConnection("signed-in", "openai-codex", "ChatGPT subscription", "aina@example.com", ConnectionKind.SIGN_IN)
        return Nadi2Result.Success("signed-in")
    }

    override suspend fun cancelSignIn(id: String, reason: SignInStop): Nadi2Result<Unit> {
        cancels += reason
        return Nadi2Result.Success(Unit)
    }

    override suspend fun rename(connectionId: String, name: String) = answer(Unit).also { if (refuse == null) change(connectionId) { copy(label = name) } }

    override suspend fun disconnectPreview(connection: ProviderConnection) = Nadi2Result.Success(DisconnectPreview(listOf("Writer", "Researcher"), 2, mainModel = false, otherChoice = true))

    override suspend fun disconnect(connection: ProviderConnection) = answer(Unit).also { if (refuse == null) connections.removeAll { it.id == connection.id } }

    override suspend fun saveLimits(connectionId: String, modelId: String, limits: ModelLimits): Nadi2Result<Unit> {
        this.limits += limits
        return answer(Unit)
    }

    private fun change(id: String, change: ProviderConnection.() -> ProviderConnection) = connections.replaceAll { if (it.id == id) it.change() else it }

    private fun MutableList<ProviderConnection>.replaceAll(change: (ProviderConnection) -> ProviderConnection) = indices.forEach { this[it] = change(this[it]) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersViewModelTest {
    private val providers = FakeProviderRepository()

    private fun TestScope.loaded(root: ProviderPage = ProviderPage.Connected) = ProvidersViewModel(providers, root, this).also {
        it.load()
        advanceUntilIdle()
    }

    private val ProvidersViewModel.page get() = state.value.page

    private fun ProvidersViewModel.openForm(offer: ProviderOffer): ProviderForm {
        openChoose()
        choose(offer)
        return assertIs<ProviderPage.Connect>(page).form
    }

    @Test
    fun aKeyIsConnectedAndForgotten() = runTest {
        val vm = loaded()
        val form = vm.openForm(providers.openRouter)
        assertFalse(form.ready)
        form.key.setTextAndPlaceCursorAtEnd(" $FAKE_KEY\n")
        assertTrue(form.ready)
        vm.save(form)
        advanceUntilIdle()
        val request = providers.requests.single()
        assertEquals(FAKE_KEY, request.apiKey)
        assertNull(request.connectionId)
        assertFalse(request.makeDefault)
        assertEquals("", form.key.text.toString())
        assertEquals(ProviderPage.Connected, vm.page)
        assertEquals("new", vm.state.value.connected?.id)
    }

    @Test
    fun onlyTheFirstConnectionBecomesTheMainModel() = runTest {
        providers.firstConnection = true
        val vm = loaded()
        val form = vm.openForm(providers.openRouter)
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        vm.save(form)
        advanceUntilIdle()
        assertTrue(providers.requests.single().makeDefault)
    }

    @Test
    fun firstStepsConnectTheMainModelEvenWhenTheServerHasOne() = runTest {
        providers.firstConnection = false
        val vm = ProvidersViewModel(providers, ProviderPage.Choose, this, setsMainModel = true).also { it.load() }
        advanceUntilIdle()
        val form = vm.openForm(providers.openRouter)
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        vm.save(form)
        advanceUntilIdle()
        assertTrue(providers.requests.single().makeDefault)
    }

    @Test
    fun aRefusedKeyStaysInItsField() = runTest {
        val vm = loaded()
        val form = vm.openForm(providers.openRouter)
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        providers.refuse = Nadi2Error.Http(400, "API key was rejected by the provider.")
        vm.save(form)
        advanceUntilIdle()
        assertEquals(BotMessage.Server("API key was rejected by the provider."), form.error)
        assertEquals(FAKE_KEY, form.key.text.toString())
        assertIs<ProviderPage.Connect>(vm.page)
    }

    @Test
    fun aSaveThatEndsLateDoesNotMoveThePerson() = runTest {
        val vm = loaded()
        val form = vm.openForm(providers.openRouter)
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        providers.gate = CompletableDeferred()
        vm.save(form)
        runCurrent()
        vm.back()
        vm.choose(providers.claude)
        providers.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("claude", assertIs<ProviderPage.Connect>(vm.page).form.provider)
        assertNull(vm.state.value.connected)
        assertNotNull(vm.state.value.connection("new"))
    }

    @Test
    fun goingBackForgetsTheKey() = runTest {
        val vm = loaded()
        val form = vm.openForm(providers.openRouter)
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        assertTrue(vm.back())
        assertEquals("", form.key.text.toString())
        assertTrue(vm.back())
        assertFalse(vm.back())
    }

    @Test
    fun aCodeTypedAtTheProviderIsNoticed() = runTest {
        val vm = loaded()
        vm.openForm(providers.chatGpt)
        vm.startSignIn(providers.chatGpt)
        runCurrent()
        assertEquals("AB-CD", vm.state.value.signIn.attempt?.userCode)
        // The person opens the page when the code was read.
        assertNull(vm.pageToOpen())
        providers.status = SignInStatus.Ready
        advanceTimeBy(6_000)
        runCurrent()
        assertEquals("signed-in", vm.state.value.signIn.done)
        vm.signInSeen()
        assertEquals("signed-in", vm.state.value.connected?.id)
        assertEquals(ProviderPage.Connected, vm.page)
        assertTrue(providers.cancels.isEmpty())
    }

    @Test
    fun aPastedCodeIsSentAndAWrongOneCanBeTriedAgain() = runTest {
        providers.userCode = null
        val vm = loaded()
        vm.openForm(providers.claude)
        vm.startSignIn(providers.claude)
        runCurrent()
        assertEquals("https://example.test/device", vm.pageToOpen())
        assertNull(vm.pageToOpen())
        vm.pastedCode.setTextAndPlaceCursorAtEnd("wrong")
        providers.refuse = Nadi2Error.Http(400, "Wrong code")
        vm.submitCode()
        runCurrent()
        assertEquals(BotMessage.Server("Wrong code"), vm.state.value.signIn.error)
        assertNotNull(vm.state.value.signIn.attempt)
        providers.refuse = null
        providers.status = SignInStatus.Ready
        vm.pastedCode.setTextAndPlaceCursorAtEnd(" right ")
        vm.submitCode()
        runCurrent()
        assertEquals(listOf("wrong", "right"), providers.codes)
        assertEquals("signed-in", vm.state.value.signIn.done)
        assertEquals("", vm.pastedCode.text.toString())
    }

    @Test
    fun aCodeNobodyUsedExpires() = runTest {
        val vm = loaded()
        vm.openForm(providers.chatGpt)
        vm.startSignIn(providers.chatGpt)
        advanceUntilIdle()
        assertNull(vm.state.value.signIn.attempt)
        assertNotNull(vm.state.value.signIn.error)
        assertTrue(vm.state.value.signIn.begun)
        assertEquals(listOf(SignInStop.INTERRUPTED), providers.cancels)
    }

    @Test
    fun leavingThePageCancelsTheSignIn() = runTest {
        val vm = loaded()
        vm.openForm(providers.chatGpt)
        vm.startSignIn(providers.chatGpt)
        runCurrent()
        vm.back()
        advanceUntilIdle()
        assertEquals(listOf(SignInStop.LEFT), providers.cancels)
        assertEquals(ProviderSignInState(), vm.state.value.signIn)
    }

    @Test
    fun aServerListsItsModelsAndAnotherAddressGetsNoKey() = runTest {
        val vm = loaded()
        vm.openChoose()
        vm.choose(providers.server)
        val form = assertIs<ProviderPage.Server>(vm.page).form
        assertFalse(form.canProbe)
        form.url.setTextAndPlaceCursorAtEnd("https://one.example.test/v1")
        form.addressChanged()
        form.key.setTextAndPlaceCursorAtEnd(FAKE_KEY)
        vm.probe(form)
        advanceUntilIdle()
        assertEquals(listOf("m1", "m2"), form.found)
        assertEquals("m1", form.serverModel)
        assertTrue(form.ready)
        form.url.setTextAndPlaceCursorAtEnd("https://two.example.test/v1")
        form.addressChanged()
        assertEquals("", form.key.text.toString())
        providers.served = null
        vm.probe(form)
        advanceUntilIdle()
        assertNotNull(form.unreachable)
    }

    @Test
    fun disconnectingSaysWhatStopsAndGoesBackToTheList() = runTest {
        val vm = loaded()
        val connection = vm.state.value.connection("c1")!!
        vm.openConnection(connection)
        vm.askDisconnect(connection)
        advanceUntilIdle()
        assertEquals(listOf("Writer", "Researcher"), vm.state.value.disconnecting?.preview?.usedBy)
        vm.disconnect()
        advanceUntilIdle()
        assertTrue(vm.state.value.catalog!!.connections.isEmpty())
        assertNull(vm.state.value.disconnecting)
        assertEquals(ProviderPage.Connected, vm.page)
    }

    @Test
    fun aConnectionIsRenamed() = runTest {
        val vm = loaded()
        val connection = vm.state.value.connection("c1")!!
        vm.openConnection(connection)
        vm.startRename(connection)
        vm.newName.setTextAndPlaceCursorAtEnd("Home")
        vm.rename(connection)
        advanceUntilIdle()
        assertEquals("OpenRouter (Home)", vm.state.value.connection("c1")?.name)
        assertFalse(vm.state.value.renaming)
    }

    @Test
    fun limitsAreCheckedBeforeTheyAreSaved() = runTest {
        val vm = loaded()
        val connection = vm.state.value.connection("c1")!!
        vm.openConnection(connection)
        vm.openModel(connection, connection.models.single())
        val page = assertIs<ProviderPage.Limits>(vm.page)
        page.form.output.setTextAndPlaceCursorAtEnd("5000")
        vm.saveLimits(page)
        assertNotNull(page.form.error)
        assertTrue(providers.limits.isEmpty())
        page.form.output.setTextAndPlaceCursorAtEnd("50")
        vm.saveLimits(page)
        advanceUntilIdle()
        assertEquals(50, providers.limits.single().maxTokens)
        assertIs<ProviderPage.Detail>(vm.page)
    }
}
