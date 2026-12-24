package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * The messages of axp-cu-server 0.20.0 (AXP 1.0.0), checked against its source. The server refuses a
 * request with a field it does not know, so nothing extra may be sent.
 */

/** For cleaning up, where the reason for it is what matters and not that a step of it failed too. */
internal inline fun ignoringFailure(step: () -> Unit) {
    try {
        step()
    } catch (_: Exception) {
        // The caller has a better reason to report.
    }
}

internal val axpJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
internal data class RpcRequest(val id: Long, val method: String, val params: JsonObject, val jsonrpc: String = "2.0")

@Serializable
internal data class RpcResponse(val result: JsonElement? = null, val error: RpcError? = null)

@Serializable
internal data class RpcError(val code: Long, val message: String)

@Serializable
internal data class OpenSessionParams(
    val capabilities: List<String>,
    @SerialName("protocol_version") val protocolVersion: String = "1.0.0",
    val resources: List<String> = emptyList(),
    val profiles: Map<String, List<String>> = mapOf(
        "axp.execution" to listOf("1.0"),
        "axp.state" to listOf("1.0"),
        "x-axp-cu.desktop" to listOf("0.1"),
    ),
    @SerialName("sandbox_tier") val sandboxTier: String = "dev-none",
)

/** The id and the token of an open session. Not a data class, so printing one does not show the token. */
@Serializable
internal class AxpSession(
    @SerialName("session_id") val id: String,
    @SerialName("cap_token") val token: String,
)

@Serializable
internal data class JobResponse(
    @SerialName("job_id") val jobId: String,
    /** Absent while the job is still running. */
    val status: JobStatus? = null,
    val result: JsonElement? = null,
)

@Serializable
internal data class JobStatus(val status: String, val code: Int? = null, val reason: String? = null)

@Serializable
internal data class StateEntry(val revision: Long, val value: JsonObject)

@Serializable
internal data class WireNode(
    val id: String,
    val role: String,
    val name: String = "",
    val text: String = "",
    val bounds: List<Int>,
    val editable: Boolean = false,
    val focused: Boolean = false,
) {
    fun toControl(): UiControl {
        require(bounds.size == 4) { "a control has ${bounds.size} bounds, not 4" }
        return UiControl(id, role, name, text, ControlBounds(bounds[0], bounds[1], bounds[2], bounds[3]), editable, focused)
    }
}

@Serializable
internal data class WireTree(val seq: Long, val nodes: List<WireNode>, val truncated: Boolean = false) {
    fun toTree() = UiTree.Full(seq, nodes.map { it.toControl() }, truncated)
}

@Serializable
internal data class WireDelta(
    val seq: Long,
    @SerialName("full_reset") val fullReset: Boolean = false,
    val added: List<WireNode> = emptyList(),
    val changed: List<WireNode> = emptyList(),
    val removed: List<String> = emptyList(),
) {
    /** The server forgets old trees. Asked about one of those it sends everything, which is a whole tree. */
    fun toTree(): UiTree = if (fullReset) {
        UiTree.Full(seq, added.map { it.toControl() }, truncated = false)
    } else {
        UiTree.Changes(seq, added.map { it.toControl() }, changed.map { it.toControl() }, removed)
    }
}
