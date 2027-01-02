package com.nadi2.client.data.onboarding

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

/** An invitation to an organization that waits for the signed-in person. */
@Serializable
data class OrganizationInvitation(val id: String, val organizationName: String, val inviterName: String = "")

/** Joining an organization that someone else set up, and maybe pays for. */
class InvitationsApi(private val transport: AppApiTransport) {
    suspend fun pending() = transport.get("/invitations", emptyList(), ListSerializer(OrganizationInvitation.serializer()))

    /** Answers the space to open. The organization may pay for the person first, which takes a while. */
    suspend fun accept(id: String) =
        transport.send("POST", "/invitations/${id.encodeURLPathPart()}/accept", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Joined.serializer(), once = true).map { it.spaceId }

    @Serializable
    private class Joined(val spaceId: String)
}
