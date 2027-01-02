package com.nadi2.client.data.organizations

import kotlinx.serialization.Serializable

/** Whether an organization's plan takes members who are paid for, and what they cost. */
@Serializable
data class ExtraMembers(
    /** False where the plan has no say: the list is as it was before there were extra members. */
    val enabled: Boolean = false,
    /** The person may invite and remove people on this plan. */
    val canManage: Boolean = false,
    /** `store_billed`, `plan_required` or `not_owner`; null when nothing is in the way. */
    val blockedReason: String? = null,
    /** `app_store` or `google_play`, of a plan that a store bills. */
    val store: String? = null,
    /** As it is sold, such as Pro. */
    val planName: String? = null,
    /** Only for the owner of a plan that takes extra members. */
    val billing: Billing? = null,
) {
    /** As the server sends it. Anything may be missing. */
    @Serializable
    data class Billing(
        val count: Int? = null,
        val priceCents: Long? = null,
        val currency: String? = null,
        val monthlyTotalCents: Long? = null,
        val ifAccepted: IfAccepted? = null,
    )

    @Serializable
    data class IfAccepted(val count: Int? = null, val monthlyTotalCents: Long? = null)

    /** What the extra members cost; null for whoever is not told, and when a part is missing, so that no amount is made up. */
    val bill: ExtraMembersBill?
        get() {
            val told = billing?.takeIf { canManage } ?: return null
            return ExtraMembersBill(
                told.count ?: return null, told.priceCents ?: return null, told.currency?.lowercase() ?: return null, told.monthlyTotalCents ?: return null,
                told.ifAccepted?.let { after -> after.count?.let { count -> after.monthlyTotalCents?.let { ExtraMembersBill.After(count, it) } } },
            )
        }

    /** Why nobody can be invited; null when they can, for whoever looks after nobody, and for a reason this app does not know. */
    val blocked: MembersBlocked?
        get() = when {
            canManage -> null
            blockedReason == "plan_required" -> MembersBlocked.PLAN
            blockedReason != "store_billed" -> null
            store == "app_store" -> MembersBlocked.APPLE
            store == "google_play" -> MembersBlocked.GOOGLE
            else -> MembersBlocked.STORE
        }
}

/** Why a plan takes no extra members. */
enum class MembersBlocked {
    APPLE,
    GOOGLE,

    /** A store this app does not know. */
    STORE,

    /** Only dearer plans take them. */
    PLAN,
}

/** What the extra members of an organization cost each month, without its owner and guests. */
data class ExtraMembersBill(val count: Int, val priceCents: Long, val currency: String, val totalCents: Long, /** Once those who were asked about have joined. */ val ifAccepted: After? = null) {
    data class After(val count: Int, val totalCents: Long)

    /** Without one of them. */
    val afterRemoval: After get() = (count - 1).coerceAtLeast(0).let { After(it, it * priceCents) }
}

/** How a person counts on the bill. */
enum class MemberCost(private val wire: String) {
    INCLUDED("included"),
    PAID("paid"),
    FREE("free"),
    AFTER_JOINING("after_joining"),
    ;

    internal companion object {
        fun of(wire: String?): MemberCost? = entries.firstOrNull { it.wire == wire }
    }
}

/** What the server says when it refuses a change of the members, or a person who would join. */
object MembersRefusal {
    /** The plan takes no members. */
    const val PLAN: String = "TEAM_PLAN_REQUIRED"

    /** This device shows the members and changes none. */
    const val VIEW_ONLY: String = "MEMBERS_VIEW_ONLY"

    /** Nobody joined, and only the organization's owner can change that. */
    const val JOIN_NEEDS_OWNER: String = "JOIN_NEEDS_OWNER"

    /** Nobody joined, and trying again is safe. */
    const val JOIN_TRY_AGAIN: String = "JOIN_TRY_AGAIN"
}
