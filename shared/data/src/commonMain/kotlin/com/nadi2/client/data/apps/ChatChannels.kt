package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** How a chat app is set up. */
@Serializable
enum class ChannelConnect {
    /** The bot is added to a workspace (Slack). */
    @SerialName("workspace") WORKSPACE,

    /** The person sends a code from their own account (Telegram). */
    @SerialName("code") CODE,
}

/** A chat app the bots can be messaged from. */
@Serializable
data class ChatChannel(
    val provider: String,
    val name: String,
    val logo: String? = null,
    /** The person has a workspace or an account linked on it. */
    val linked: Boolean = false,
    /** Null when the server no longer offers it, and it can only be unlinked. */
    val connect: ChannelConnect? = null,
    /** A teammate connected it, and the person may link their own direct messages. */
    val directMessages: Boolean = false,
)

@Serializable
data class ChannelBot(val id: String, val name: String, val spaceName: String? = null)

/** A workspace the bot was added to. [bots] are those that may answer there. */
@Serializable
data class ChannelWorkspace(
    val id: String,
    val provider: String,
    val name: String,
    val botId: String,
    val botName: String = "",
    val bots: List<ChannelBot> = emptyList(),
    val directMessages: Boolean = false,
)

/** The person's own account on a chat app, answered by one bot. */
@Serializable
data class ChannelLink(
    val id: String,
    val provider: String,
    val name: String,
    val botId: String,
    val botName: String = "",
    val canChangeBot: Boolean = true,
)

@Serializable
data class ChatChannels(
    val channels: List<ChatChannel> = emptyList(),
    val workspaces: List<ChannelWorkspace> = emptyList(),
    val links: List<ChannelLink> = emptyList(),
    /** The bots of this space an account can be linked to. */
    val linkableBots: List<ChannelBot> = emptyList(),
    /** The person's own bots, which a workspace can be added for. */
    val workspaceBots: List<ChannelBot> = emptyList(),
) {
    fun channel(provider: String): ChatChannel? = channels.firstOrNull { it.provider == provider }

    fun workspacesOf(provider: String): List<ChannelWorkspace> = workspaces.filter { it.provider == provider }

    fun linksOf(provider: String): List<ChannelLink> = links.filter { it.provider == provider }

    /** The chat app [botId] answers already; a bot has one at a time. */
    fun linkedTo(botId: String): ChatChannel? = links.firstOrNull { it.botId == botId }?.let { link -> channel(link.provider) ?: ChatChannel(link.provider, link.provider) }
}

/** A code to send from the chat app, within ten minutes. */
@Serializable
data class ChannelCode(
    val code: String,
    val expiresAt: String,
    /** Others in the bot's space can read the chats it brings in. */
    val shared: Boolean = false,
    /** Where to send it: `@example_bot`. */
    val address: String? = null,
    /** Opens the chat app with the code ready. */
    val url: String? = null,
)

/** The page that adds the bot to a workspace, and the [state] its return must carry. */
@Serializable
data class WorkspaceInstall(val url: String, val state: String)

@Serializable
private data class LinkBody(val provider: String, val botId: String)

@Serializable
private data class ChannelBotBody(val botId: String)

@Serializable
private data class InstallBody(val botId: String, val loopbackPort: Int)

@Serializable
private data class InstallCompleteBody(val state: String, val code: String)

/** The chat apps the bots can be messaged from, on the App API. */
class ChatChannelsApi(private val transport: AppApiTransport) {
    suspend fun read(): Nadi2Result<ChatChannels> = transport.get("/channels", emptyList(), ChatChannels.serializer())

    /** Asks for a code that links the person's account on [provider] to [botId]. */
    suspend fun link(provider: String, botId: String): Nadi2Result<ChannelCode> =
        transport.send("POST", "/channels/link", emptyList(), LinkBody(provider, botId), LinkBody.serializer(), ChannelCode.serializer())

    suspend fun setLinkBot(linkId: String, botId: String): Nadi2Result<Unit> = change("/channels/links/${linkId.encodeURLPathPart()}/bot", ChannelBotBody(botId))

    suspend fun unlink(linkId: String): Nadi2Result<Unit> = remove("/channels/links/${linkId.encodeURLPathPart()}/remove")

    /** Starts adding [botId] to a Slack workspace; the browser comes back to [port] of this computer. */
    suspend fun installSlack(botId: String, port: Int): Nadi2Result<WorkspaceInstall> =
        transport.send("POST", "/channels/slack/install", emptyList(), InstallBody(botId, port), InstallBody.serializer(), WorkspaceInstall.serializer())

    suspend fun completeSlack(state: String, code: String): Nadi2Result<Unit> = transport.send(
        "POST", "/channels/slack/install/complete", emptyList(), InstallCompleteBody(state, code), InstallCompleteBody.serializer(), JsonElement.serializer(),
    ).map { }

    suspend fun setWorkspaceBot(id: String, botId: String): Nadi2Result<Unit> = change("/channels/workspaces/${id.encodeURLPathPart()}/bot", ChannelBotBody(botId))

    /** Disconnects a workspace. The conversations it brought in stay. */
    suspend fun removeWorkspace(id: String): Nadi2Result<Unit> = remove("/channels/workspaces/${id.encodeURLPathPart()}/remove")

    private suspend fun change(path: String, body: ChannelBotBody) =
        transport.send("POST", path, emptyList(), body, ChannelBotBody.serializer(), JsonElement.serializer()).map { }

    private suspend fun remove(path: String) =
        transport.send("POST", path, emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), JsonElement.serializer()).map { }
}
