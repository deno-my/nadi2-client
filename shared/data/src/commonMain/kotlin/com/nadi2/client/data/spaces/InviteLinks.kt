package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.links.LinkTarget
import com.nadi2.client.data.onboarding.InvitationsApi
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What an invitation link leads to. */
sealed interface InviteLink {
    /** One space, for whoever opens the link first. */
    data class Space(val token: String) : InviteLink

    /** An organization, for the person it was sent to. */
    data class Organization(val invitationId: String) : InviteLink

    companion object {
        private val PATH = Regex("""/(invite|join)/([A-Za-z0-9_-]{1,200})/?""")

        /** Reads [url], or null for one that is not an invitation of [server], the root the app talks to. */
        fun of(url: String, server: String): InviteLink? {
            val own = (LinkTarget.of(url, server) as? LinkTarget.Direct)?.url ?: return null
            if (!own.startsWith("http")) return null
            val path = "/" + own.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
            val (kind, id) = PATH.matchEntire(path)?.destructured ?: return null
            return if (kind == "invite") Space(id) else Organization(id)
        }
    }
}

/** What an invitation says before it is accepted. */
data class InvitePreview(
    /** The space or organization to join. */
    val name: String,
    val inviterName: String,
    /** The space the person is already in, which there is nothing to join. */
    val alreadyIn: String? = null,
)

/** Reading and accepting invitation links. [transport] names no space, since the person is not in it yet. */
class InviteLinksApi(private val transport: AppApiTransport) {
    /** Fails with status 404 for a link that was used, cancelled or has run out. */
    suspend fun preview(link: InviteLink): Nadi2Result<InvitePreview> = when (link) {
        is InviteLink.Space -> post("/space-invites/preview", link, SpacePreview.serializer()).map {
            InvitePreview(it.spaceName, it.inviterName, it.spaceId.takeIf { _ -> it.alreadyMember })
        }
        is InviteLink.Organization ->
            transport.get("/invitations/${link.invitationId.encodeURLPathPart()}", emptyList(), OrganizationPreview.serializer()).map { InvitePreview(it.organizationName, it.inviterName) }
    }

    /** Answers the space to open. */
    suspend fun accept(link: InviteLink): Nadi2Result<String> = when (link) {
        is InviteLink.Space -> post("/space-invites/accept", link, Joined.serializer()).map { it.spaceId }
        is InviteLink.Organization -> InvitationsApi(transport).accept(link.invitationId)
    }

    private suspend fun <T> post(path: String, link: InviteLink.Space, answer: KSerializer<T>) =
        transport.send("POST", path, emptyList(), buildJsonObject { put("token", link.token) }, JsonObject.serializer(), answer)

    @Serializable
    private class SpacePreview(val spaceId: String, val spaceName: String, val inviterName: String = "", val alreadyMember: Boolean = false)

    @Serializable
    private class OrganizationPreview(val organizationName: String, val inviterName: String = "")

    @Serializable
    private class Joined(val spaceId: String)
}
