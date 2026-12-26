package com.nadi2.client.data.spaces

import kotlinx.serialization.Serializable

/** Someone in a space, or someone who could be added to it. */
@Serializable
data class SpaceMember(
    val userId: String,
    val name: String = "",
    val email: String = "",
    val image: String? = null,
    val role: String = "",
    /** In this space alone, not in its organization. */
    val guest: Boolean = false,
) {
    val isOwner: Boolean get() = role == "owner"

    /** The name to show, or the address of someone who has not given one. */
    val label: String get() = name.trim().ifEmpty { email }
}

/** The people of one space, and how it takes more. */
@Serializable
data class SpaceMembers(
    val members: List<SpaceMember> = emptyList(),
    /** The person may invite to the space. */
    val canManage: Boolean = false,
    /** Links nobody has used yet. */
    val openInvites: Int = 0,
    /** Others of its organization, who join without an invitation. */
    val addable: List<SpaceMember> = emptyList(),
    val organizationName: String? = null,
    /** False where the organization keeps its spaces to its own people. */
    val takesSpaceInvites: Boolean = true,
    /** The space's name, as the question about everyone joining says it. */
    val spaceName: String = "",
    /** Whether everyone who joins the organization joins the space. Null when the person cannot change it. */
    val enrollOrganizationMembers: Boolean? = null,
) {
    /**
     * Whose [address] was typed into an invitation. Null until it reads as an address. The rule is
     * the web's, so that both take the same ones.
     */
    fun invitee(address: String): SpaceInvitee? {
        val typed = address.trim().lowercase()
        val parts = typed.split('@')
        if (parts.size != 2 || parts[0].isEmpty() || typed.length > MAX_ADDRESS || typed.any(Char::isWhitespace)) return null
        val dot = parts[1].lastIndexOf('.')
        if (dot < 1 || dot == parts[1].lastIndex) return null
        if (members.any { it.email.lowercase() == typed }) return SpaceInvitee.Member
        return addable.firstOrNull { it.email.lowercase() == typed }?.let { SpaceInvitee.Addable(it.userId) } ?: SpaceInvitee.Outside
    }
}

/** The longest address mail can carry. */
private const val MAX_ADDRESS = 254

sealed interface SpaceInvitee {
    /** Already in the space. */
    data object Member : SpaceInvitee

    /** In its organization, to add directly. */
    data class Addable(val userId: String) : SpaceInvitee

    /** Someone else, who joins this space alone. */
    data object Outside : SpaceInvitee
}

/** A link for one person to join a space with; [emailed] when the server has sent it. */
@Serializable
data class SpaceInvite(val url: String, val emailed: Boolean = false)
