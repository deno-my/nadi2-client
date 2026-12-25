package com.nadi2.client.data.bots

import com.nadi2.client.data.models.OPENAI_COMPATIBLE

/**
 * A name to read for a model the catalog does not list: "DeepSeek V4.1 Flash 1017" for
 * `deepseek/deepseek-v4.1-flash-1017`. The id of a model on the person's own server stays as it is,
 * as that is the name they gave it.
 */
fun readableModelName(provider: String?, id: String): String {
    if (provider == OPENAI_COMPATIBLE) return id
    // Bedrock writes the region and maker with dots, and a revision after the name.
    val model = id.substringAfterLast('/').replace(bedrockMaker, "").replace(bedrockRevision, "")
    val name = StringBuilder()
    var before = ""
    for (part in model.split('-', '_', ':').filter { it.isNotEmpty() }) {
        name.append(
            when {
                name.isEmpty() -> ""
                // "sonnet-5-5" is 5.5.
                before.isVersionDigit() && part.isVersionDigit() -> "."
                before == "gpt" && part[0].isDigit() -> "-"
                else -> " "
            },
        )
        name.append(modelWords[part.lowercase()] ?: if (openAiReasoning.matches(part)) part else part.replaceFirstChar(Char::uppercaseChar))
        before = part.lowercase()
    }
    return name.toString().ifEmpty { id }
}

/** The catalog's name for a model, or one made from its id. */
fun ModelCatalog.nameOf(provider: String?, id: String): String = find(provider, id)?.name ?: readableModelName(provider, id)

private fun String.isVersionDigit() = length == 1 && this[0].isDigit()

private val bedrockMaker = Regex("^(?:[a-z]+\\.)+(?=[a-z])")
private val bedrockRevision = Regex("-v\\d+:\\d+$")
private val openAiReasoning = Regex("o\\d.*")

private val modelWords = mapOf(
    "ai" to "AI",
    "chatgpt" to "ChatGPT",
    "deepseek" to "DeepSeek",
    "glm" to "GLM",
    "gpt" to "GPT",
    "minimax" to "MiniMax",
    "mimo" to "MiMo",
    "oss" to "OSS",
    "vl" to "VL",
)
