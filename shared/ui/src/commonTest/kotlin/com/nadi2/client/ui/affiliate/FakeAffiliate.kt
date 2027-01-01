package com.nadi2.client.ui.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AffiliateApi
import com.nadi2.client.data.affiliate.AffiliateEarning
import com.nadi2.client.data.affiliate.AffiliateOverview
import com.nadi2.client.data.affiliate.AffiliatePage
import com.nadi2.client.data.affiliate.AffiliatePayout
import com.nadi2.client.data.affiliate.AffiliatePerson
import com.nadi2.client.data.affiliate.AffiliateReferral
import com.nadi2.client.data.affiliate.AffiliateTerms
import com.nadi2.client.data.affiliate.BankAccount
import com.nadi2.client.data.affiliate.DUITNOW
import kotlin.time.Instant

internal val someOverview = AffiliateOverview(
    "aina24", "https://nadi.example/?ref=aina24", availableCents = 4_250, onHoldCents = 1_200, terms = AffiliateTerms(1_500, 500, 12), holdDays = 30,
    credit = AffiliateOverview.Credit(500, 1_000), cashOut = AffiliateOverview.CashOut(2_500, listOf(AffiliateOverview.Bank("maybank", "Maybank"), AffiliateOverview.Bank("cimb", "CIMB Bank"), AffiliateOverview.Bank(DUITNOW, "DuitNow ID"))),
)

/**
 * A server that counts a request id once, as the real one does. [answers] are given in turn to what moves
 * money, and [lost] ones are done although their answer never comes.
 */
internal class FakeAffiliate(var overview: AffiliateOverview = someOverview) : AffiliateApi {
    /** Each request to move money: its id, the cents and the account. */
    val moves = mutableListOf<Triple<String, Long, String?>>()

    /** What was really taken, by request id. */
    val taken = mutableMapOf<String, Long>()
    val failures = ArrayDeque<Nadi2Error>()

    /** The next failures come after the money moved. */
    var lost = false
    var overviewFails: Nadi2Error? = null
    var codeAnswer: Nadi2Error? = null
    var overviews = 0
    var lists = 0
    val codes = mutableListOf<String>()
    val added = mutableListOf<String>()

    override suspend fun overview(): Nadi2Result<AffiliateOverview> {
        overviews++
        return overviewFails?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(overview)
    }

    override suspend fun setCode(code: String): Nadi2Result<AffiliateOverview> {
        codes += code
        codeAnswer?.let { return Nadi2Result.Failure(it) }
        overview = overview.copy(code = code, url = "https://nadi.example/?ref=$code", codeChangeAt = Instant.parse("2027-02-01T00:00:00Z"))
        return Nadi2Result.Success(overview)
    }

    override suspend fun addCode(code: String): Nadi2Result<Unit> {
        added += code
        codeAnswer?.let { return Nadi2Result.Failure(it) }
        overview = overview.copy(addCodeUntil = null)
        return Nadi2Result.Success(Unit)
    }

    override suspend fun referrals(cursor: String?) = Nadi2Result.Success(AffiliatePage(listOf(AffiliateReferral("K7", "Mei L.", at, "pro")))).also { lists++ }
    override suspend fun earnings(cursor: String?) = Nadi2Result.Success(AffiliatePage(listOf(AffiliateEarning("e1", at, AffiliatePerson("K7", "Mei L."), "plan", "pro", "month", "available", amountCents = 300)))).also { lists++ }
    override suspend fun payouts(cursor: String?) = Nadi2Result.Success(AffiliatePage(emptyList<AffiliatePayout>())).also { lists++ }
    override suspend fun convert(amountCents: Long, requestId: String) = move(amountCents, requestId, null)
    override suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount) = move(amountCents, requestId, "${to.bankId} ${to.accountName} ${to.accountNumber}")

    private fun move(cents: Long, id: String, to: String?): Nadi2Result<AffiliatePayout> {
        moves += Triple(id, cents, to)
        val failure = failures.removeFirstOrNull()
        if ((failure == null || lost) && id !in taken) {
            if (cents > overview.availableCents) return Nadi2Result.Failure(Nadi2Error.Http(409, "Low", "AFFILIATE_BALANCE_TOO_LOW"))
            taken[id] = cents
            overview = overview.copy(availableCents = overview.availableCents - cents)
        }
        return failure?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(AffiliatePayout("p1", "P-1001", at, if (to == null) "credit" else "bank", cents, totalCents = cents, status = "processing"))
    }

    companion object {
        val at = Instant.parse("2026-12-28T00:00:00Z")
    }
}
