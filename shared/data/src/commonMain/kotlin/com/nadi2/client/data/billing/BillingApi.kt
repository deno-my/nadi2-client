package com.nadi2.client.data.billing

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

/** What switching between monthly and yearly costs today, in cents. Below zero, [totalCents] is kept for later bills. */
@Serializable
data class SwitchPreview(val priceCents: Int, val unusedCents: Int, val totalCents: Int)

/** The person's own link to give a friend free days, and the free months it earned so far. */
@Serializable
data class Referral(val url: String, val rewards: Int = 0)

enum class CancelReason(val wire: String) {
    TOO_EXPENSIVE("too_expensive"),
    MISSING_FEATURES("missing_features"),
    SWITCHED("switched_service"),
    UNUSED("unused"),
    SERVICE("customer_service"),
    COMPLEX("too_complex"),
    QUALITY("low_quality"),
    OTHER("other"),
}

/** Changing the plan, paying for credit, and what was used. */
interface BillingApi {
    /** The page where a computer pays for [dollars] of credit. */
    suspend fun addCredit(dollars: Int): Nadi2Result<String>

    /** The page with the card and the invoices. */
    suspend fun portal(): Nadi2Result<String>
    suspend fun previewSwitch(to: PlanInterval): Nadi2Result<SwitchPreview>
    suspend fun switchTo(interval: PlanInterval): Nadi2Result<PlanStatus>
    suspend fun cancel(reason: CancelReason?): Nadi2Result<PlanStatus>
    suspend fun resume(): Nadi2Result<PlanStatus>

    /** Ends the trial and charges the first period today. */
    suspend fun endTrial(): Nadi2Result<PlanStatus>

    /** Null when this server or account has no friends to invite. */
    suspend fun referral(): Nadi2Result<Referral?>

    /** Adds the credit of a credit code; answers how much, in cents. */
    suspend fun redeem(code: String): Nadi2Result<Int>

    suspend fun usage(filter: UsageFilter): Nadi2Result<Usage>
    suspend fun planLimits(): Nadi2Result<List<PlanLimits>>

    /** Only an owner may read the credit. [cursor] is where the page before ended. */
    suspend fun credit(filter: CreditFilter, cursor: String? = null, limit: Int? = null): Nadi2Result<CreditPage>
    suspend fun creditCalls(key: String): Nadi2Result<CreditCalls>
    suspend fun creditCsv(filter: CreditFilter): Nadi2Result<CreditCsv>
}

class AppApiBilling(private val transport: AppApiTransport) : BillingApi {
    override suspend fun addCredit(dollars: Int) = post("/billing/credit", AddCredit("desktop", dollars * 100), AddCredit.serializer(), Page.serializer()).map { it.url }

    override suspend fun portal() = post("/billing/portal", Client("desktop"), Client.serializer(), Page.serializer()).map { it.url }

    override suspend fun previewSwitch(to: PlanInterval) = transport.get("/billing/switch-preview", listOf("interval" to to.wire), SwitchPreview.serializer())

    override suspend fun switchTo(interval: PlanInterval) = post("/billing/switch", Switch(interval.wire), Switch.serializer(), PlanStatus.serializer())

    override suspend fun cancel(reason: CancelReason?) = post("/billing/cancel", Cancel(reason?.wire), Cancel.serializer(), PlanStatus.serializer())

    override suspend fun resume() = post("/billing/resume", JsonObject(emptyMap()), JsonObject.serializer(), PlanStatus.serializer())

    override suspend fun endTrial() = post("/billing/end-trial", JsonObject(emptyMap()), JsonObject.serializer(), PlanStatus.serializer())

    override suspend fun referral() = transport.get("/billing/referral", emptyList(), Invite.serializer()).map { it.referral }

    override suspend fun redeem(code: String) = post("/billing/redeem", CreditCode(code), CreditCode.serializer(), Redeemed.serializer()).map { it.creditCents }

    override suspend fun usage(filter: UsageFilter) = transport.get(
        "/usage",
        listOf("range" to filter.range.wire, "botId" to filter.botId, "provider" to filter.model?.provider, "model" to filter.model?.model, "hosted" to filter.model?.hosted?.toString()),
        Usage.serializer(),
    )

    override suspend fun planLimits() = transport.get("/usage/limits", emptyList(), ListSerializer(PlanLimits.serializer()))

    override suspend fun credit(filter: CreditFilter, cursor: String?, limit: Int?) =
        transport.get("/usage/credit", filter.query() + listOf("cursor" to cursor, "limit" to limit?.toString()), CreditPage.serializer())

    override suspend fun creditCalls(key: String) = transport.get("/usage/credit/calls", listOf("key" to key), CreditCalls.serializer())

    override suspend fun creditCsv(filter: CreditFilter) = transport.get("/usage/credit/csv", filter.query(), CreditCsv.serializer())

    private fun CreditFilter.query() = listOf("from" to from?.toString(), "to" to to?.toString(), "botId" to botId, "type" to type?.wire)

    private suspend fun <B, T> post(path: String, body: B, serializer: KSerializer<B>, answer: DeserializationStrategy<T>) =
        transport.send("POST", path, emptyList(), body, serializer, answer)

    @Serializable
    private class Client(val client: String)

    @Serializable
    private class AddCredit(val client: String, val amountCents: Int)

    @Serializable
    private class Page(val url: String)

    @Serializable
    private class Invite(val referral: Referral? = null)

    @Serializable
    private class CreditCode(val code: String)

    @Serializable
    private class Redeemed(val creditCents: Int)

    @Serializable
    private class Switch(val interval: String)

    @Serializable
    private class Cancel(val reason: String? = null)
}
