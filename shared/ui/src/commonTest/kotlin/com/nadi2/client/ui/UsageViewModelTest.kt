package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.billing.BillingApi
import com.nadi2.client.data.billing.CreditPage
import com.nadi2.client.data.billing.CreditType
import com.nadi2.client.data.billing.Usage
import com.nadi2.client.data.billing.UsageBot
import com.nadi2.client.data.billing.UsageFilter
import com.nadi2.client.data.billing.UsageRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class UsageViewModelTest {
    private val api = FakeBilling(usage = Usage(bots = listOf(UsageBot("b1", "Writer", runs = 3))))

    private fun TestScope.model() = UsageViewModel(api, { 18.4 }, { null }, TestScope(UnconfinedTestDispatcher(testScheduler)))

    @Test
    fun narrowsTheActivityAndDropsABotTheNewRangeDoesNotHave() = runTest {
        val model = model()
        model.open()
        model.narrow(UsageFilter(UsageRange.WEEK, botId = "b1"))
        assertEquals("b1", model.state.value.filter.botId)
        api.usage = Usage()
        model.narrow(UsageFilter(UsageRange.TODAY, botId = "b1"))
        assertNull(model.state.value.filter.botId)
        assertEquals(listOf("usage 30d null", "usage 7d b1", "usage today b1", "usage today null"), api.done)
        assertFalse(model.state.value.usageStale)
    }

    @Test
    fun anOlderServerHasNoUsage() = runTest {
        api.refusal = Nadi2Error.Http(404, "Not found", "NOT_FOUND")
        val model = model()
        model.open()
        assertTrue(model.state.value.unavailable)
    }

    @Test
    fun readsTheCreditPageByPageAndStartsOverForAnotherFilter() = runTest {
        api.pages = mapOf(null to CreditPage(rows = listOf(FakeBilling.models), nextCursor = "2"), "2" to CreditPage(rows = listOf(FakeBilling.top)))
        val model = model()
        model.open(UsagePage.CREDIT)
        model.loadMore()
        assertEquals(listOf("m1", "t1"), model.state.value.credit?.rows?.map { it.key })
        assertNull(model.state.value.credit?.nextCursor)
        model.toggle(FakeBilling.models)
        assertEquals(1, model.state.value.calls["m1"]?.total)
        model.toggle(FakeBilling.models)
        assertTrue(model.state.value.calls.isEmpty())
        // The row of a shared computer says itself who started it.
        val asked = api.done.size
        model.toggle(FakeBilling.top.copy(key = "c1", kind = "computer", teamComputer = true))
        assertEquals(setOf("c1"), model.state.value.calls.keys)
        assertEquals(asked, api.done.size)
        model.narrowCredit(type = CreditType.MODEL)
        assertEquals("credit model null", api.done.last())
        assertEquals(1, model.state.value.credit?.rows?.size)
        assertTrue(model.back())
        assertFalse(model.back())
    }

    @Test
    fun exportsTheFilteredCreditOnce() = runTest {
        val model = model()
        model.exportCredit()
        assertEquals("credit.csv", model.state.value.export?.filename)
        model.exported()
        assertNull(model.state.value.export)
    }

    @Test
    fun monthsStartInThePersonsOwnZone() {
        val zone = TimeZone.of("Asia/Kuala_Lumpur")
        // Already January there.
        val now = Instant.parse("2026-12-31T17:00:00Z")
        assertEquals(Instant.parse("2026-12-31T16:00:00Z") to null, CreditRange.THIS_MONTH.filter(now, zone).let { it.from to it.to })
        assertEquals(Instant.parse("2026-11-30T16:00:00Z") to Instant.parse("2026-12-31T16:00:00Z"), CreditRange.LAST_MONTH.filter(now, zone).let { it.from to it.to })
        assertEquals(Instant.parse("2026-10-31T16:00:00Z"), CreditRange.LAST_3_MONTHS.filter(now, zone).from)
    }

    @Test
    fun writesMoneyAndCounts() {
        assertEquals(listOf("−$0.46", "+$20.00", "<$0.01", "$0.00"), listOf(-460_000L, 20_000_000L, -500L, 0L).map { creditMoney(it) })
        assertEquals("$18.40", creditMoney(18_400_000, signed = false))
        assertEquals(listOf("7", "999", "1,000", "3,626,200"), listOf(7L, 999L, 1_000L, 3_626_200L).map(::grouped))
        assertEquals(listOf("999", "1K", "1.2K", "905K", "3.6M"), listOf(999L, 1_000L, 1_250L, 905_200L, 3_626_200L).map(::compact))
        assertEquals(listOf("$5", "$5.50"), listOf(500, 550).map(::priceText))
    }

    @Test
    fun creditIsSoldInWholeDollarsWithTheServersFee() {
        assertEquals(listOf(10, 100, 37), listOf("10", " $100 ", "37").map(::creditAmount))
        for (wrong in listOf("", "9", "101", "12.50", "ten")) assertNull(creditAmount(wrong))
        assertEquals(listOf(110, 0), listOf(creditFeeCents(20, 550), creditFeeCents(20, 0)))
    }

    @Test
    fun eachSpaceHasItsOwnActivity() = runTest {
        val answers = mapOf("home" to CompletableDeferred<Usage>(), "work" to CompletableDeferred())
        val model = UsageViewModel(
            api, { 18.4 }, { null }, TestScope(UnconfinedTestDispatcher(testScheduler)),
            activityIn = { space ->
                object : BillingApi by api {
                    override suspend fun usage(filter: UsageFilter) = Nadi2Result.Success(answers.getValue(space!!).await())
                }
            },
        )
        val home = Usage(bots = listOf(UsageBot("b1", "Writer", runs = 3)))
        model.showSpace("home")
        model.open()
        answers.getValue("home").complete(home)
        assertEquals(home, model.state.value.usage)
        model.narrow(UsageFilter(UsageRange.WEEK, botId = "b1"))

        // Before the model is told, what it has is already not shown for the other Space.
        assertNull(model.state.value.inSpace("work").usage)
        model.showSpace("work")
        assertNull(model.state.value.usage)
        assertEquals(UsageFilter(UsageRange.WEEK), model.state.value.filter)
        model.open()
        // Back before Work answered: its answer is for nobody.
        model.showSpace("home")
        answers.getValue("work").complete(Usage(bots = listOf(UsageBot("b2", "Clerk"))))
        assertNull(model.state.value.usage)
        assertEquals(18.4, model.state.value.balanceUsd)
        model.open()
        assertEquals(home, model.state.value.usage)
    }
}
