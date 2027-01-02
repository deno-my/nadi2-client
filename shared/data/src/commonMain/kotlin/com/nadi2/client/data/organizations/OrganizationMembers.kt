package com.nadi2.client.data.organizations

import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

/** Someone in an organization. */
@Serializable
data class OrganizationMember(
    val userId: String,
    val name: String = "",
    val email: String = "",
    val image: String? = null,
    /** `owner`, `admin` or `member`. */
    val role: String = "member",
    /** In some of its spaces alone. */
    val guest: Boolean = false,
    /** The person may remove them. */
    val manageable: Boolean = false,
    /** The person may make them an admin, or no longer one. */
    val roleChangeable: Boolean = false,
    /** What they have used this month; null for whoever may not see it. */
    val monthlyUsage: MonthlyUsage? = null,
    /** `included`, `paid` or `free`; only the owner is told. */
    val costKind: String? = null,
) {
    val cost: MemberCost? get() = MemberCost.of(costKind)
    val label: String get() = name.trim().ifEmpty { email }
    val isOwner: Boolean get() = role == "owner"
    val isAdmin: Boolean get() = role == "admin"
}

/** What one person has used of an organization's credit this month (UTC), and how much they may. */
@Serializable
data class MonthlyUsage(
    /** The person may change the budget. */
    val editable: Boolean = false,
    val calls: Long = 0,
    val tokens: Long = 0,
    /** The calls whose tokens nobody counted. */
    val missingTokens: Long = 0,
    val measuredUsd: Double = 0.0,
    val estimatedUsd: Double = 0.0,
    /** The calls whose cost is not known. */
    val unpriced: Long = 0,
    /** What counts towards the budget: paid already, and set aside for work going on. */
    val settledUsd: Double = 0.0,
    val reservedUsd: Double = 0.0,
    /** Null for no limit. */
    val budgetCents: Long? = null,
) {
    val usedCents: Long get() = ((settledUsd + reservedUsd) * 100).roundToLong()

    /** How much of the budget is used, up to 1; null without one. */
    val share: Float?
        get() = when {
            budgetCents == null -> null
            budgetCents <= 0L -> 1f
            else -> (usedCents.toFloat() / budgetCents).coerceIn(0f, 1f)
        }
}

/** A budget as it is typed. */
sealed interface TypedBudget {
    /** Nothing: no limit. */
    data object None : TypedBudget

    data class Cents(val cents: Long) : TypedBudget

    /** Not an amount. It must never count as no limit. */
    data object Unreadable : TypedBudget

    companion object {
        private val AMOUNT = Regex("""\d+(\.\d{1,2})?""")

        /** The largest the server keeps. */
        private const val MAX_CENTS = 2_147_483_647L

        /** Reads "30", "30.5" or "30,50" as dollars. */
        fun of(text: String): TypedBudget {
            val typed = text.trim().removePrefix("$").trim().replace(',', '.')
            if (text.isBlank()) return None
            if (!AMOUNT.matches(typed)) return Unreadable
            val (dollars, cents) = typed.split('.').let { it[0] to it.getOrElse(1) { "" }.padEnd(2, '0') }
            val whole = dollars.toLongOrNull()?.takeIf { it <= MAX_CENTS } ?: return Unreadable
            return (whole * 100 + cents.toLong()).takeIf { it <= MAX_CENTS }?.let(::Cents) ?: Unreadable
        }
    }
}

/** An invitation nobody has accepted yet. */
@Serializable
data class OrganizationInvitation(
    val id: String,
    val email: String,
    val url: String? = null,
    val expiresAt: String? = null,
    /** `after_joining`; only the owner is told. */
    val costKind: String? = null,
) {
    val cost: MemberCost? get() = MemberCost.of(costKind)
}

/** The people of an organization, and those invited to it. */
@Serializable
data class OrganizationPeople(
    val members: List<OrganizationMember> = emptyList(),
    val invitations: List<OrganizationInvitation> = emptyList(),
    /** The person looks after the people: they invite, remove and set budgets. */
    val canManage: Boolean = false,
    /** Only addresses on these can join; empty for any. */
    val allowedDomains: List<String> = emptyList(),
    /** Null from an older server. */
    val extraMembers: ExtraMembers? = null,
) {
    /** The plan decides about extra members; null where everything stays as it was without them. */
    val extra: ExtraMembers? get() = extraMembers?.takeIf { it.enabled }

    /** The person may invite, cancel and remove people and change their role, on a device that offers it. */
    val changesPeople: Boolean get() = extra?.canManage ?: canManage

    /** Those of [filter] whose name or address has [words] in it. */
    fun members(filter: PeopleFilter, words: String): List<OrganizationMember> = members.filter {
        val asked = words.trim()
        (it.name.contains(asked, ignoreCase = true) || it.email.contains(asked, ignoreCase = true)) && when (filter) {
            PeopleFilter.EVERYONE -> true
            PeopleFilter.OWNER -> it.isOwner
            PeopleFilter.ADMIN -> it.isAdmin
            PeopleFilter.MEMBER -> it.role == "member" && !it.guest
            PeopleFilter.GUEST -> it.guest
            PeopleFilter.INVITED -> false
        }
    }

    fun invited(filter: PeopleFilter, words: String): List<OrganizationInvitation> =
        if (filter != PeopleFilter.EVERYONE && filter != PeopleFilter.INVITED) emptyList() else invitations.filter { it.email.contains(words.trim(), ignoreCase = true) }

    /** What a list can be narrowed to. Guests and invitations are for those who look after them. */
    val filters: List<PeopleFilter> get() = PeopleFilter.entries.filter { canManage || it != PeopleFilter.GUEST && it != PeopleFilter.INVITED }
}

enum class PeopleFilter { EVERYONE, OWNER, ADMIN, MEMBER, GUEST, INVITED }

/** What became of a set of invitations. */
@Serializable
data class InvitationsSent(
    /** The addresses that could not be invited. */
    val failed: List<String> = emptyList(),
    /** Those the server could not mail, with the link to hand over. */
    val manual: List<ByHand> = emptyList(),
) {
    @Serializable
    data class ByHand(val email: String, val url: String)
}

/** The most addresses one invitation takes. */
const val MAX_INVITED: Int = 50

/** The addresses typed into an invitation, once each; null when one of them is not an address, or there are too many. */
fun typedAddresses(text: String): List<String>? {
    val typed = text.split(',', ';', '\n', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    return typed.takeIf { all -> all.isNotEmpty() && all.size <= MAX_INVITED && all.all(::isAddress) }
}

private fun isAddress(text: String): Boolean {
    val parts = text.split('@')
    return parts.size == 2 && parts[0].isNotEmpty() && isDomain(parts[1]) && text.length <= 254
}

/** Whether [text] reads as a domain such as `example.com`. */
fun isDomain(text: String): Boolean {
    val dot = text.lastIndexOf('.')
    return dot > 0 && dot < text.lastIndex && text.none { it.isWhitespace() || it == '@' || it == '/' } && ".." !in text && text.first() != '.'
}
