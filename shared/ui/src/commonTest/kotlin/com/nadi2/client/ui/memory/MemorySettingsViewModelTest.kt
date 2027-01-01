package com.nadi2.client.ui.memory

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.memory.MemoryProviderApi
import com.nadi2.client.data.memory.MemoryProviderConfig
import com.nadi2.client.data.memory.MemoryProviderOption
import com.nadi2.client.data.memory.ProviderSetting
import com.nadi2.client.data.memory.ProviderSubmission
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val KEY = ProviderSetting("key", "API key", "secret", required = true)
private val NOTEBOOK = MemoryProviderOption("notebook", "Notebook", listOf(KEY))

private class FakeProvider(var config: MemoryProviderConfig? = null) : MemoryProviderApi {
    var refuse: Nadi2Error? = null
    val sent = mutableListOf<Any>()

    private fun answer(next: MemoryProviderConfig?): Nadi2Result<MemoryProviderConfig?> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(next).also { config = next }

    override suspend fun options(): Nadi2Result<List<MemoryProviderOption>> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(listOf(NOTEBOOK))

    override suspend fun connected() = answer(config)

    override suspend fun connect(provider: String, form: ProviderSubmission, scope: String) = answer(MemoryProviderConfig(provider, form.settings, scope)).also { sent += form }

    override suspend fun update(form: ProviderSubmission) = answer(config).also { sent += form }

    override suspend fun setScope(scope: String) = answer(config?.copy(defaultMemoryScope = scope))

    override suspend fun disconnect(): Nadi2Result<Unit> = answer(null).let { if (it is Nadi2Result.Failure) it else Nadi2Result.Success(Unit) }
}

class MemorySettingsViewModelTest {
    private fun TestScope.model(provider: FakeProvider = FakeProvider(), onChanged: () -> Unit = {}) =
        MemorySettingsViewModel(provider, this, onChanged).also {
            it.loadProvider()
            advanceUntilIdle()
        }

    @Test
    fun aProviderIsConnectedChangedAndLetGo() = runTest {
        val provider = FakeProvider()
        var changed = 0
        val vm = model(provider) { changed++ }
        vm.openForm()
        assertTrue(vm.back())
        assertFalse(vm.back())
        vm.openForm()
        vm.submit()
        assertEquals(emptyList<Any>(), provider.sent)
        val form = assertNotNull(vm.state.value.form)
        form.text(KEY).setTextAndPlaceCursorAtEnd("k")
        vm.setScope(MemoryProviderConfig.SHARED)
        vm.submit()
        advanceUntilIdle()
        assertNull(vm.state.value.form)
        assertEquals("", form.text(KEY).text.toString())
        assertEquals(MemoryProviderConfig.SHARED, vm.state.value.config?.defaultMemoryScope)

        provider.refuse = Nadi2Error.Network("offline")
        vm.setScope(MemoryProviderConfig.ISOLATED)
        assertEquals(MemoryProviderConfig.ISOLATED, vm.state.value.config?.defaultMemoryScope)
        advanceUntilIdle()
        assertEquals(MemoryProviderConfig.SHARED, vm.state.value.config?.defaultMemoryScope)
        assertNotNull(vm.state.value.problem)

        provider.refuse = null
        vm.askToDisconnect()
        vm.disconnect()
        advanceUntilIdle()
        assertNull(vm.state.value.config)
        assertFalse(vm.state.value.askingToDisconnect)
        // Once connected and once let go, what is remembered is another.
        assertEquals(2, changed)
    }

    @Test
    fun aServerWithoutProvidersOffersNone() = runTest {
        val vm = model(provider = FakeProvider().apply { refuse = Nadi2Error.Http(404, "Not found") })
        assertEquals(emptyList(), vm.state.value.options)
        assertNull(vm.state.value.loadError)
    }
}
