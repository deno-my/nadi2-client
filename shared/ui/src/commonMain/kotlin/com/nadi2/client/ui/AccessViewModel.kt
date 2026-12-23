package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountAccessApi
import com.nadi2.client.data.auth.McpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A question over the lists of what has access. */
sealed interface AccessStep {
    data class Disconnect(val client: McpClient) : AccessStep
}

/** What else may act for the account. A list that is empty, or that the server does not have, is not shown. */
data class AccessUiState(
    val sites: List<String> = emptyList(),
    val clients: List<McpClient> = emptyList(),
    val step: AccessStep? = null,
    val busy: Boolean = false,
    /** Why the last change was refused. */
    val issue: Nadi2Error? = null,
)

/** The trusted sites and MCP clients of the account. It runs in the [scope] of the page's view model. */
class AccessViewModel(private val api: AccountAccessApi, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(AccessUiState())

    val state: StateFlow<AccessUiState> = mutableState.asStateFlow()

    /** Reads the lists again. One that cannot be read stays as it was. */
    fun load() {
        scope.launch { (api.trustedSites() as? Nadi2Result.Success)?.let { read -> mutableState.update { it.copy(sites = read.value) } } }
        scope.launch { (api.mcpClients() as? Nadi2Result.Success)?.let { read -> mutableState.update { it.copy(clients = read.value) } } }
    }

    fun open(step: AccessStep) = mutableState.update { if (it.busy) it else it.copy(step = step, issue = null) }

    fun close() = mutableState.update { if (it.busy) it else it.copy(step = null, issue = null) }

    fun removeSite(site: String) = change({ api.removeSite(site) }) { it.copy(sites = it.sites - site) }

    fun disconnect(client: McpClient) = change({ api.disconnect(client.id) }) { it.copy(clients = it.clients - client, step = null) }

    /** One change at a time. [after] is what shows once the server took it. */
    private fun <T> change(send: suspend () -> Nadi2Result<T>, after: (AccessUiState) -> AccessUiState) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, issue = null) }
        scope.launch {
            val result = send()
            mutableState.update { if (result is Nadi2Result.Failure) it.copy(busy = false, issue = result.error) else after(it).copy(busy = false) }
        }
    }
}
