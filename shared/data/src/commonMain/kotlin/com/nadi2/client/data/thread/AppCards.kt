package com.nadi2.client.data.thread

import com.nadi2.client.data.thread.ChatFileCache.Companion.isCacheKey
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val MAX_NAME = 200
private val SPACES = Regex("\\s+")
private val NAME_BREAKS = Regex("[_\\-./:\\s]+")
private val CAMEL = Regex("(?<=[a-z0-9])(?=[A-Z])")
private val UNNAMED = Regex("\\s*\\(default\\)$", RegexOption.IGNORE_CASE)

/** The `app` block [o]; null when it does not say which document it shows, or neither app nor tool. */
internal fun appCard(o: JsonObject): MessagePart.AppCard? {
    val artifactId = o.line("artifactId")?.takeIf(::isCacheKey) ?: return null
    val toolInfo = o["toolInfo"] as? JsonObject
    val tool = toolInfo?.get("tool") as? JsonObject
    val action = tool?.line("title") ?: (tool?.get("annotations") as? JsonObject)?.line("title") ?: o.line("tool")?.let(::toolWords).orEmpty()
    // An account still named "default" says nothing about itself.
    val app = o.line("server")?.replace(UNNAMED, "")?.takeUnless { it.equals("default", ignoreCase = true) }.orEmpty()
    if (app.isEmpty() && action.isEmpty()) return null
    return MessagePart.AppCard(
        artifactId = artifactId,
        app = app,
        action = action,
        serverId = o.line("serverId"),
        arguments = o["toolArguments"] as? JsonObject ?: JsonObject(emptyMap()),
        result = o["toolResult"] as? JsonObject ?: JsonObject(emptyMap()),
        csp = o["csp"] as? JsonObject,
        toolInfo = toolInfo?.takeIf { tool != null },
    )
}

/** A tool's name in words: `generate_speech` and `generateSpeech` are "Generate speech". */
internal fun toolWords(name: String): String =
    name.replace(CAMEL, " ").split(NAME_BREAKS).filter { it.isNotEmpty() }
        .joinToString(" ") { word -> if (word.length > 1 && word.none { it.isLowerCase() }) word else word.lowercase() }
        .replaceFirstChar { it.uppercase() }

/** A short text on one line. */
private fun JsonObject.line(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.replace(SPACES, " ")?.trim()?.take(MAX_NAME)?.ifEmpty { null }
