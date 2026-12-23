package com.nadi2.client.data.thread

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** How a skill someone taught is done. The server takes it back whole. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SkillPlaybook(
    @EncodeDefault val whenToUse: String = "",
    @EncodeDefault val inputs: List<String> = emptyList(),
    @EncodeDefault val steps: List<String> = emptyList(),
    @EncodeDefault val howToCheck: String = "",
    @EncodeDefault val whatToReturn: String = "",
    @EncodeDefault val approvalBoundaries: String = "",
    @EncodeDefault val failureHandling: String = "",
)

/** A ready-made skill a bot can offer in the chat. */
@Serializable
data class CuratedSkill(val name: String, val mark: String = "", val line: String = "", val added: Boolean = false)

enum class ServerCardStatus { PENDING, CONNECTED, DISMISSED }

/** How a request to use the bot's computer stands. [state] of the block says it in the server's words. */
enum class ComputerRequest { WAITING, DONE, SKIPPED, OTHER }

/** What a routine that runs the skill is asked to do, as the web writes it for the bot. */
fun skillRunPrompt(name: String, playbook: SkillPlaybook): String = listOfNotNull(
    "Run taught skill: $name",
    "When to use: ${playbook.whenToUse}",
    playbook.inputs.takeIf { it.isNotEmpty() }?.let { "Inputs: ${it.joinToString("; ")}" },
    "Steps:",
    *playbook.steps.mapIndexed { i, step -> "${i + 1}. $step" }.toTypedArray(),
    "How to check: ${playbook.howToCheck}",
    "Return: ${playbook.whatToReturn}",
    "Approval boundaries: ${playbook.approvalBoundaries}",
    "Failure handling: ${playbook.failureHandling}",
).joinToString("\n")

/** The part of a `skill_draft`, `skill_install`, `mcp_approval` or `computer` block; null when it lacks what the card needs. */
internal fun chatCardPart(o: JsonObject): MessagePart? = when (o.str("kind")) {
    "skill_install" -> o.str("name")?.let { MessagePart.SkillInstall(it) }
    "skill_draft" -> {
        val playbook = o["playbook"] as? JsonObject ?: JsonObject(emptyMap())
        fun text(key: String) = playbook.str(key).orEmpty()
        fun lines(key: String) = (playbook[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        o.str("skillId")?.let { id ->
            MessagePart.SkillDraft(
                id, o.str("name").orEmpty(), o.str("goal").orEmpty(),
                SkillPlaybook(text("whenToUse"), lines("inputs"), lines("steps"), text("howToCheck"), text("whatToReturn"), text("approvalBoundaries"), text("failureHandling")),
                saved = o.str("status") == "saved",
            )
        }
    }
    "mcp_approval" -> o.str("serverId")?.let { id ->
        MessagePart.ServerApproval(
            id, o.str("name").orEmpty(), o.str("endpoint") ?: "stdio (${o.str("transport").orEmpty()})", signIn = o.bool("needsOAuth"),
            status = when (o.str("status")) {
                "connected" -> ServerCardStatus.CONNECTED
                "dismissed" -> ServerCardStatus.DISMISSED
                else -> ServerCardStatus.PENDING
            },
        )
    }
    "computer" -> {
        val state = o.str("state").orEmpty()
        val request = when (state) {
            "Needs you" -> ComputerRequest.WAITING
            "Done" -> ComputerRequest.DONE
            "Skipped" -> ComputerRequest.SKIPPED
            else -> ComputerRequest.OTHER
        }
        MessagePart.Computer(request, state, o.str("text").orEmpty())
    }
    else -> null
}
