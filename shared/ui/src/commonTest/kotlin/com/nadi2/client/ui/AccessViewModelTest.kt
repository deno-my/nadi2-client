package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountAccessApi
import com.nadi2.client.data.auth.McpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class FakeAccess : AccountAccessApi {
    var sites = listOf("docs.example.com", "maps.example.com")
    var clients = listOf(McpClient("m1", "Claude Code"), McpClient("m2"))
    var refuse: Nadi2Error? = null

    private fun <T> answer(value: T): Nadi2Result<T> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value)

    override suspend fun trustedSites() = answer(sites)
    override suspend fun removeSite(site: String) = answer(Unit)
    override suspend fun mcpClients() = answer(clients)
    override suspend fun disconnect(clientId: String) = answer(Unit)
}

class AccessViewModelTest {
    private val api = FakeAccess()
    private val model = AccessViewModel(api, CoroutineScope(Dispatchers.Unconfined)).also { it.load() }

    @Test
    fun whatIsTakenBackLeavesItsList() {
        model.removeSite("docs.example.com")
        assertEquals(listOf("maps.example.com"), model.state.value.sites)
        model.open(AccessStep.Disconnect(api.clients[0]))
        model.disconnect(api.clients[0])
        assertEquals(listOf(McpClient("m2")), model.state.value.clients)
        assertNull(model.state.value.step)
    }

    @Test
    fun aRefusalKeepsTheRowAndTheQuestion() {
        val refusal = Nadi2Error.Http(503, "Not now")
        api.refuse = refusal
        val step = AccessStep.Disconnect(api.clients[0])
        model.open(step)
        model.disconnect(api.clients[0])
        assertEquals(refusal, model.state.value.issue)
        assertEquals(step, model.state.value.step)
        assertEquals(2, model.state.value.clients.size)
        // A read that fails does not empty the lists.
        model.load()
        assertEquals(2, model.state.value.sites.size)
    }
}
