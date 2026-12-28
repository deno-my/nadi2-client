package com.nadi2.client.data.spaces

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add

/** The rules of a space that hold for every bot in it. */
@Serializable
data class SpacePolicy(
    /** The one model every bot runs on; null lets each bot have its own. */
    val model: Model? = null,
    val membersCreateBots: Boolean = true,
    /** The only tools the bots may use, by [Tool.key]; null allows them all. */
    val allowedTools: List<String>? = null,
    val canEdit: Boolean = false,
    /** What can be allowed. The server says it only to whoever may change it. */
    val tools: List<Tool> = emptyList(),
) {
    @Serializable
    data class Model(val provider: String, val modelId: String)

    /** An app, an MCP server or something the bots can do. */
    @Serializable
    data class Tool(val key: String, val kind: String, val name: String)

    /** Some rule is set. */
    val limits: Boolean get() = model != null || !membersCreateBots || allowedTools != null

    fun allows(tool: Tool): Boolean = allowedTools?.contains(tool.key) != false

    /** How many of [tools] no bot can use. */
    val toolsOff: Int get() = tools.count { !allows(it) }

    /** Limits the tools, with all of today's still allowed, or lifts the limit. */
    fun limitingTools(on: Boolean): SpacePolicy = copy(allowedTools = if (on) allowedTools ?: tools.map { it.key } else null)

    fun allowing(tool: Tool, on: Boolean): SpacePolicy {
        val now = allowedTools ?: return this
        return copy(allowedTools = if (on) now + (listOf(tool.key) - now.toSet()) else now - tool.key)
    }

    /** What a save sends: the rules alone, with every one of them said. */
    internal fun toSave(): JsonObject = buildJsonObject {
        if (model == null) put("model", JsonNull) else putJsonObject("model") {
            put("provider", model.provider)
            put("modelId", model.modelId)
        }
        put("membersCreateBots", membersCreateBots)
        if (allowedTools == null) put("allowedTools", JsonNull) else putJsonArray("allowedTools") { for (key in allowedTools) add(key) }
    }
}

/** How large the computers of a space's bots start. */
@Serializable
data class SpaceComputerSize(
    /** The size shown; null while the space follows its members' own. */
    val size: String? = null,
    /** What the plan allows. */
    val available: List<String> = emptyList(),
    val canManage: Boolean = false,
)
