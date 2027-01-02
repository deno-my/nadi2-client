package com.nadi2.client.data.affiliate

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** What a new referral earns: the shares in hundredths of a percent, for so many months from the first payment. */
@Serializable
data class AffiliateTerms(val planRateBps: Int = 0, val topupRateBps: Int = 0, val earningMonths: Int = 0)

/** Every amount is in US cents. */
@Serializable
data class AffiliateOverview(
    val code: String,
    val url: String,
    /** When the code can be changed next; null when it can be now. */
    val codeChangeAt: Instant? = null,
    /** Below zero after a refund of an earning that was already used. Later earnings pay it back. */
    val availableCents: Long,
    val onHoldCents: Long,
    val nextRelease: Release? = null,
    /** New referrals are accepted. */
    val open: Boolean = true,
    val terms: AffiliateTerms = AffiliateTerms(),
    val holdDays: Int = 0,
    val credit: Credit,
    /** Null where money cannot be cashed out, and then nothing offers it. */
    val cashOut: CashOut? = null,
    /** Until when this account can add the code of who invited it; null once it cannot. */
    val addCodeUntil: Instant? = null,
) {
    @Serializable
    data class Release(val at: Instant, val amountCents: Long)

    @Serializable
    data class Credit(val minimumCents: Long, val bonusBps: Int = 0)

    @Serializable
    data class CashOut(val minimumCents: Long, val banks: List<Bank> = emptyList())

    /** Where money can be sent: a bank, or a [DUITNOW] ID. */
    @Serializable
    data class Bank(val id: String, val name: String)

    val canConvert: Boolean get() = availableCents >= credit.minimumCents
    val canCashOut: Boolean get() = cashOut != null && availableCents >= cashOut.minimumCents
}

/** The referred person as their referrer sees them: never a full name or an address. */
@Serializable
data class AffiliatePerson(val id: String, val name: String)

@Serializable
data class AffiliateReferral(
    val id: String,
    val name: String,
    val signedUpAt: Instant,
    /** `standard`, `pro` or `max`; null while on no paid plan. */
    val plan: String? = null,
    /** On no paid plan now but on one before: `refunded` or `ended`. */
    val pastPlan: String? = null,
)

@Serializable
data class AffiliateEarning(
    val id: String,
    val paidAt: Instant,
    val person: AffiliatePerson,
    /** `plan` or `topup`. */
    val kind: String,
    val plan: String? = null,
    /** `month` or `year`. */
    val interval: String? = null,
    /** `on_hold`, `available`, `used`, `refunded` or `disputed`. */
    val status: String,
    val releasesAt: Instant? = null,
    val paymentCents: Long = 0,
    /** What it is worth now, after refunds and disputes. */
    val amountCents: Long,
    /** The part of [amountCents] no payout has used. */
    val unusedCents: Long = amountCents,
    /** The numbers of the payouts that used it. */
    val payouts: List<String> = emptyList(),
)

/** Earnings turned into credit, or sent to a bank. */
@Serializable
data class AffiliatePayout(
    val id: String,
    /** Such as `P-1002`. */
    val number: String,
    val createdAt: Instant,
    /** `credit` or `bank`. */
    val type: String,
    val amountCents: Long,
    val bonusCents: Long = 0,
    val totalCents: Long,
    /** `processing`, `paid` or `rejected`. */
    val status: String,
    val rejectReason: String? = null,
    val bank: Destination? = null,
) {
    @Serializable
    data class Destination(val name: String, val last4: String)
}

/** A part of a list, newest first. [nextCursor] is where the next part starts; null at the end. */
@Serializable
data class AffiliatePage<T>(val items: List<T>, val nextCursor: String? = null)

/** The one of [AffiliateOverview.CashOut.banks] that is not a bank: an ID a phone, identity or business number is registered with. */
const val DUITNOW = "duitnow"

/**
 * Where a cash out goes. Not a data class, so the account never lands in a log with the rest of what
 * holds it. It is only ever in memory, until the server has it.
 */
class BankAccount(val bankId: String, val accountName: String, val accountNumber: String)

/** The digits of an account number, or the DuitNow ID as it is kept, or null when [typed] cannot be one. Always text, so leading zeros stay. */
fun accountNumber(bankId: String, typed: String): String? {
    if (bankId != DUITNOW) return typed.trim().takeIf { it.length in 8..17 && it.all { c -> c in '0'..'9' } }
    val id = typed.filterNot { it.isWhitespace() || it == '-' }.uppercase()
    return id.takeIf { it.length in 5..20 && it.removePrefix("+").let { rest -> rest.isNotEmpty() && rest.all { c -> c in '0'..'9' || c in 'A'..'Z' } } }
}

/** A code as the server keeps it, or null when [typed] cannot be one. */
fun affiliateCode(typed: String): String? = typed.trim().lowercase().takeIf { it.length in AFFILIATE_CODE_LENGTH && it.all { c -> c in '0'..'9' || c in 'a'..'z' } }

val AFFILIATE_CODE_LENGTH = 4..20

/** The server counts a change of the code against this many days. */
const val AFFILIATE_CODE_CHANGE_DAYS = 30

/** What converting [cents] adds, rounded down to a whole cent as the server does. */
fun bonusCents(cents: Long, bonusBps: Int): Long = cents * bonusBps / 10_000
