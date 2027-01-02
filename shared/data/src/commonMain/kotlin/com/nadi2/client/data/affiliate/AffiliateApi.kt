package com.nadi2.client.data.affiliate

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The affiliate program, for an owner of the organization the requests are made in. */
interface AffiliateApi {
    suspend fun overview(): Nadi2Result<AffiliateOverview>

    /** Changes the code. The old one keeps working. */
    suspend fun setCode(code: String): Nadi2Result<AffiliateOverview>

    /** Adds the code of who invited this account. */
    suspend fun addCode(code: String): Nadi2Result<Unit>
    suspend fun referrals(cursor: String? = null): Nadi2Result<AffiliatePage<AffiliateReferral>>
    suspend fun earnings(cursor: String? = null): Nadi2Result<AffiliatePage<AffiliateEarning>>
    suspend fun payouts(cursor: String? = null): Nadi2Result<AffiliatePage<AffiliatePayout>>

    /** Turns earnings into credit, for good. The same [requestId] sent again counts once. */
    suspend fun convert(amountCents: Long, requestId: String): Nadi2Result<AffiliatePayout>

    /** Asks for a transfer to [to]. The same [requestId] sent again counts once. */
    suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount): Nadi2Result<AffiliatePayout>
}

/** What a refused request names, in [Nadi2Error.Http.code]. */
object AffiliateRefusal {
    const val ACCOUNT_INVALID = "AFFILIATE_ACCOUNT_INVALID"
    const val BANK_UNSUPPORTED = "AFFILIATE_BANK_UNSUPPORTED"
    const val CODE_INVALID = "AFFILIATE_CODE_INVALID"
    const val CODE_OWN = "AFFILIATE_CODE_OWN"
    const val CODE_ALREADY_ADDED = "AFFILIATE_CODE_ALREADY_ADDED"
    const val CODE_WINDOW_CLOSED = "AFFILIATE_CODE_WINDOW_CLOSED"
    const val CODE_TAKEN = "AFFILIATE_CODE_TAKEN"
    const val CODE_CHANGED_RECENTLY = "AFFILIATE_CODE_CHANGED_RECENTLY"
    const val BALANCE_TOO_LOW = "AFFILIATE_BALANCE_TOO_LOW"
    const val PROGRAM_CLOSED = "AFFILIATE_PROGRAM_CLOSED"
    const val REQUEST_REUSED = "AFFILIATE_REQUEST_REUSED"
}

/** The code the server gave for a refusal. */
val Nadi2Error.refusal: String? get() = (this as? Nadi2Error.Http)?.code

/**
 * Whether the server may have done what was asked although this is its answer: nothing came back, what
 * came back could not be read, or the server failed on the way. Anything else is its final word.
 */
val Nadi2Error.mayHaveGoneThrough: Boolean
    get() = when (this) {
        is Nadi2Error.Network, is Nadi2Error.Unexpected -> true
        is Nadi2Error.Unauthorized -> false
        is Nadi2Error.Http -> status >= 500 || status == 408 || status == 429
    }

class AppApiAffiliate(private val transport: AppApiTransport) : AffiliateApi {
    override suspend fun overview() = transport.get("/affiliate", emptyList(), AffiliateOverview.serializer())

    override suspend fun setCode(code: String) = post("/affiliate/code", Code(code), Code.serializer(), AffiliateOverview.serializer())

    override suspend fun addCode(code: String) = post("/billing/referral/claim", Code(code), Code.serializer(), JsonObject.serializer()).map { }

    override suspend fun referrals(cursor: String?) = page("referrals", cursor, AffiliateReferral.serializer())

    override suspend fun earnings(cursor: String?) = page("earnings", cursor, AffiliateEarning.serializer())

    override suspend fun payouts(cursor: String?) = page("payouts", cursor, AffiliatePayout.serializer())

    override suspend fun convert(amountCents: Long, requestId: String) = post("/affiliate/convert", Convert(amountCents, requestId), Convert.serializer(), AffiliatePayout.serializer())

    override suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount) =
        post("/affiliate/cash-out", CashOut(amountCents, requestId, Bank(to.bankId, to.accountName, to.accountNumber)), CashOut.serializer(), AffiliatePayout.serializer())

    private suspend fun <T> page(list: String, cursor: String?, item: KSerializer<T>) = transport.get("/affiliate/$list", listOf("cursor" to cursor), AffiliatePage.serializer(item))

    private suspend fun <B, T> post(path: String, body: B, serializer: KSerializer<B>, answer: KSerializer<T>) = transport.send("POST", path, emptyList(), body, serializer, answer)

    @Serializable
    private class Code(val code: String)

    @Serializable
    private class Convert(val amountCents: Long, val requestId: String)

    @Serializable
    private class CashOut(val amountCents: Long, val requestId: String, val bank: Bank)

    @Serializable
    private class Bank(val bankId: String, val accountName: String, val accountNumber: String)
}
