package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject

/** An app the person let use their bots over MCP. [label] is null when it gave no name. */
@Serializable
data class McpClient(val id: String, val label: String? = null)

/** What else may act for the account or open without asking: trusted sites and MCP clients. */
interface AccountAccessApi {
    /** The sites whose links open without asking. */
    suspend fun trustedSites(): Nadi2Result<List<String>>
    suspend fun removeSite(site: String): Nadi2Result<Unit>
    suspend fun mcpClients(): Nadi2Result<List<McpClient>>
    suspend fun disconnect(clientId: String): Nadi2Result<Unit>
}

class AppApiAccountAccess(private val transport: AppApiTransport) : AccountAccessApi {
    override suspend fun trustedSites() = transport.get("/trusted-sites", emptyList(), ListSerializer(String.serializer()))

    override suspend fun removeSite(site: String) =
        transport.send("POST", "/trusted-sites/remove", emptyList(), Site(site), Site.serializer(), JsonObject.serializer()).map { }

    override suspend fun mcpClients() = transport.get("/mcp-clients", emptyList(), ListSerializer(McpClient.serializer()))

    override suspend fun disconnect(clientId: String) =
        transport.send("POST", "/mcp-clients/$clientId/disconnect", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), JsonObject.serializer()).map { }

    @Serializable
    private class Site(val site: String)
}
