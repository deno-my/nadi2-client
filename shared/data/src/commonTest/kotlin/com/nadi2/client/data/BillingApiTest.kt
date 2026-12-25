package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.billing.AppApiBilling
import com.nadi2.client.data.billing.CancelReason
import com.nadi2.client.data.billing.CreditFilter
import com.nadi2.client.data.billing.CreditType
import com.nadi2.client.data.billing.UsageFilter
import com.nadi2.client.data.billing.UsageModel
import com.nadi2.client.data.billing.UsageRange
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.DatedCredit
import com.nadi2.client.data.onboarding.PlanInterval
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class BillingApiTest {
    private val sent = mutableListOf<String>()

    private suspend fun TestScope.api(answer: String): AppApiBilling {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "token")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer, headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        return AppApiBilling(SessionManager(tokens, { null }, config, engine).also { it.restore() }.appTransport())
    }

    @Test
    fun paysAndManagesOnPagesMeantForAComputer() = runTest {
        val api = api("""{"url":"https://pay.example.test/x"}""")
        assertEquals("https://pay.example.test/x", api.addCredit(20).getOrNull())
        api.portal()
        assertEquals(listOf("""POST /billing/credit {"client":"desktop","amountCents":2000}""", """POST /billing/portal {"client":"desktop"}"""), sent)
    }

    @Test
    fun readsTheAllowancesAndWhatAComputerCosts() = runTest {
        fun plan(promo: Boolean) = """{"access":true,"monthlyCredit":{"usd":3.4,"totalUsd":5,"expiresAt":"2027-01-16T00:00:00.000Z"},
            "allowances":{"voice":null,"computer":{"leftUsd":1.1,"limitUsd":2},"endsAt":"2027-01-16T00:00:00.000Z","oneTime":true},
            "computerPricing":{"serverNow":"2026-12-23T00:00:00.000Z","promoEndsAt":null,"promoActive":$promo,"lastPromoDay":null,"sizes":{"s":{"listMicros":200000,"effectiveMicros":100000}}}}"""
        val plan = api(plan(promo = true)).resume().getOrNull()!!
        assertEquals(DatedCredit(3.4, Instant.parse("2027-01-16T00:00:00Z")), plan.monthlyCredit)
        assertEquals(Allowances(null, AllowanceUsage(1.1, 2.0), Instant.parse("2027-01-16T00:00:00Z"), oneTime = true), plan.allowances)
        assertEquals(0.1, plan.computerPricing?.smallestHourUsd)
        assertEquals(0.2, api(plan(promo = false)).resume().getOrNull()!!.computerPricing?.smallestHourUsd)
    }

    @Test
    fun changesThePlanAndReadsItBack() = runTest {
        val api = api(
            """{"access":true,"state":"active","canManage":true,"interval":"year","subscriptionStore":"web","currentPeriodEndsAt":"2027-01-16T00:00:00.000Z","cancelAtPeriodEnd":true,"monthlyCredit":{"usd":3.4,"expiresAt":"2027-01-16T00:00:00.000Z"},"purchasedCreditUsd":15,"somethingNew":1}""",
        )
        val plan = api.switchTo(PlanInterval.YEAR).getOrNull()!!
        assertEquals(PlanInterval.YEAR, plan.billedEvery)
        assertEquals(3.4, plan.monthlyCredit?.usd)
        assertTrue(plan.cancelAtPeriodEnd)
        api.cancel(null)
        api.cancel(CancelReason.SWITCHED)
        api.resume()
        assertEquals(listOf("""POST /billing/switch {"interval":"year"}""", "POST /billing/cancel {}", """POST /billing/cancel {"reason":"switched_service"}""", "POST /billing/resume {}"), sent)
    }

    @Test
    fun readsTheUsageOfOneBotAndModel() = runTest {
        val usage = api(
            """{"bots":[{"id":"b1","name":"Writer","deleted":false,"runs":3,"totalTokens":10,"costUsd":0.5}],"modelOptions":[],"totals":{"runs":3,"totalTokens":null,"costUsd":0.5,"tokensPartial":true},
                "models":[{"provider":"openai","model":"gpt","hosted":true,"modelCalls":2,"inputTokens":5,"cachedTokens":null,"outputTokens":1,"costUsd":null}],"overTimeUnit":"day","overTime":[{"date":"2026-12-18","totalTokens":10}]}""",
        ).usage(UsageFilter(UsageRange.WEEK, "b1", UsageModel("openai", "gpt", hosted = true))).getOrNull()!!
        assertEquals(listOf("GET /usage?range=7d&botId=b1&provider=openai&model=gpt&hosted=true"), sent)
        assertEquals(UsageModel("openai", "gpt", hosted = true), usage.models.single().id)
        assertTrue(usage.totals.tokensPartial)
    }

    @Test
    fun readsTheCreditFromADateAndACursor() = runTest {
        val page = api(
            """{"live":[],"rows":[{"key":"g1","at":"2026-12-16T00:00:00.000Z","kind":"grant","amountMicros":5000000,"balanceAfterMicros":null,"botId":null,"botName":null,"monthlyCreditExpiresAt":"2027-01-16T00:00:00.000Z"}],
                "nextCursor":"n","totals":{"addedMicros":5000000,"computersMicros":0,"modelsMicros":0},"byBot":[],"balanceMicros":18400000}""",
        ).credit(CreditFilter(Instant.parse("2026-12-01T00:00:00Z"), type = CreditType.TOP_UP), cursor = "c", limit = 4).getOrNull()!!
        assertEquals(listOf("GET /usage/credit?from=2026-12-01T00%3A00%3A00Z&type=topup&cursor=c&limit=4"), sent)
        assertEquals(Instant.parse("2027-01-16T00:00:00Z"), page.rows.single().expiresAt)
        assertEquals("n", page.nextCursor)
    }
}
