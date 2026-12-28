package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.Serializable

/** An organization the person belongs to, with those of its spaces they are in. */
@Serializable
data class Organization(
    val id: String,
    val name: String,
    val defaultSpaceId: String,
    val spaceIds: List<String> = emptyList(),
    val pausedSpaceIds: List<String> = emptyList(),
    /** A chat in one of its spaces has something new. */
    val hasUnread: Boolean = false,
    /** The person owns it: they rename and delete it. */
    val canManage: Boolean = false,
    /** `owner`, `admin` or `member`. */
    val role: String = "member",
    val memberCount: Int = 0,
) {
    /** The person looks after its people and what everyone shares. */
    val administers: Boolean get() = canManage || role == "owner" || role == "admin"

    private fun opens(spaceId: String): Boolean = spaceId in spaceIds && spaceId !in pausedSpaceIds

    /** The space the organization opens at: the one [last] used there, or its default once that is gone or paused. */
    fun landing(last: String?): String = last?.takeIf(::opens) ?: defaultSpaceId

    /** The space that stands for the organization, which stays the same while the person moves about in it. */
    val home: String get() = if (opens(defaultSpaceId)) defaultSpaceId else spaceIds.firstOrNull(::opens) ?: defaultSpaceId
}

/** The person's organizations, and the one a request that names no space acts in. */
@Serializable
data class OrganizationList(
    val activeOrganizationId: String? = null,
    val organizations: List<Organization> = emptyList(),
    /** False on a server that keeps people from making more. */
    val canCreateOrganization: Boolean = true,
) {
    /** The organization of the space [spaceId], or else the server's active one. */
    fun active(spaceId: String?): Organization? =
        organizations.firstOrNull { spaceId != null && spaceId in it.spaceIds } ?: organizations.firstOrNull { it.id == activeOrganizationId }
}

/** `GET /organizations`. Every server with an App API has it. */
suspend fun AppApiTransport.organizations(): Nadi2Result<OrganizationList> = get("/organizations", emptyList(), OrganizationList.serializer())
