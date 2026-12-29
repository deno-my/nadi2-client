package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.billing.BillingApi
import com.nadi2.client.data.billing.CancelReason
import com.nadi2.client.data.billing.CreditCall
import com.nadi2.client.data.billing.CreditCalls
import com.nadi2.client.data.billing.CreditCsv
import com.nadi2.client.data.billing.CreditFilter
import com.nadi2.client.data.billing.CreditPage
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.billing.CreditTotals
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.Referral
import com.nadi2.client.data.billing.SwitchPreview
import com.nadi2.client.data.billing.Usage
import com.nadi2.client.data.billing.UsageFilter
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import kotlin.time.Instant

/** A server's billing in memory: [changed] is the plan after any change, and [done] what was asked. */
class FakeBilling(var changed: PlanStatus = PlanStatus(true, "active"), var usage: Usage = Usage()) : BillingApi {
    val done = mutableListOf<String>()
    var refusal: Nadi2Error? = null
    var redeemed: Nadi2Result<Int> = Nadi2Result.Success(1000)
    override suspend fun redeem(code: String) = redeemed.also { done += "redeem $code" }

    var pages: Map<String?, CreditPage> = mapOf(null to CreditPage(rows = listOf(top), totals = CreditTotals(addedMicros = 20_000_000), balanceMicros = 18_400_000))

    private fun <T> answer(what: String, value: T): Nadi2Result<T> {
        done += what
        return refusal?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value)
    }

    override suspend fun addCredit(dollars: Int) = answer("add $dollars", "https://pay.example.test/credit")
    override suspend fun portal() = answer("portal", "https://pay.example.test/portal")
    override suspend fun previewSwitch(to: PlanInterval) = answer("preview ${to.wire}", SwitchPreview(5000, 290, 4710))
    override suspend fun switchTo(interval: PlanInterval) = answer("switch ${interval.wire}", changed)
    override suspend fun cancel(reason: CancelReason?) = answer("cancel ${reason?.wire}", changed)
    override suspend fun resume() = answer("resume", changed)
    override suspend fun endTrial() = answer("end trial", changed)
    override suspend fun referral() = answer("referral", null as Referral?)
    override suspend fun usage(filter: UsageFilter) = answer("usage ${filter.range.wire} ${filter.botId}", usage)

    /** What reading the linked subscriptions answers. */
    var limits: suspend () -> Nadi2Result<List<PlanLimits>> = { Nadi2Result.Success(emptyList()) }
    override suspend fun planLimits() = limits()
    override suspend fun credit(filter: CreditFilter, cursor: String?, limit: Int?) = answer("credit ${filter.type?.wire} $cursor", pages.getValue(cursor))
    override suspend fun creditCalls(key: String) = answer("calls $key", CreditCalls(listOf(CreditCall("c1", at, 1200, 300, -50_000)), 1))
    override suspend fun creditCsv(filter: CreditFilter) = answer("csv", CreditCsv("credit.csv", "When,What\n"))

    companion object {
        val at = Instant.parse("2026-12-03T05:15:00Z")
        val top = CreditRow("t1", at, "topup", 20_000_000, 20_000_000)
        val models = CreditRow("m1", at, "model", -460_000, 18_440_000, botId = "b1", botName = "Travel planner", model = "Claude Sonnet 5.5", calls = 14)
    }
}
