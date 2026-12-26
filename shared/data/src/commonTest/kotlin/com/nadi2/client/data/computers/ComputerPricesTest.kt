package com.nadi2.client.data.computers

import com.nadi2.client.data.onboarding.ComputerPricing
import com.nadi2.client.data.onboarding.ComputerRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json

class ComputerPricesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun computer(pricing: String) =
        json.decodeFromString(CloudComputer.serializer(), """{"computerId":"c1","scope":"team","configuredSize":"s","canManage":true,"enabledSizes":["s","m","l"]$pricing}""")

    private fun pricing(promo: Boolean, sizes: String = SIZES) = computer(
        ""","pricing":{"serverNow":"2027-02-01T15:59:00.000Z","promoEndsAt":"2027-02-01T16:00:00.000Z","promoActive":$promo,"lastPromoDay":"2027-02-01","sizes":{$sizes}}""",
    ).pricing!!

    @Test
    fun aPromotionLowersEveryPriceUntilItsLastDay() {
        val pricing = pricing(promo = true)
        assertEquals(listOf(HourPrice(100_000, 200_000), HourPrice(200_000, 400_000), HourPrice(400_000, 800_000)), MachineSize.entries.map { pricing.hourOf(it) })
        // The end is 00:00 on 2 February in Malaysia, so the last day is the one before.
        assertEquals(ComputerPromo(50, LocalDate(2027, 2, 1)), pricing.promo)
        assertEquals(61.seconds, pricing.changesIn)
    }

    @Test
    fun afterwardsOnlyTheUsualPriceIsLeft() {
        val pricing = pricing(promo = false)
        assertEquals(listOf(HourPrice(200_000), HourPrice(400_000), HourPrice(800_000)), MachineSize.entries.map { pricing.hourOf(it) })
        assertNull(pricing.promo)
        assertNull(pricing.changesIn)
    }

    @Test
    fun aServerThatRunsNoPromotionSaysSoWithNulls() {
        val pricing = computer(""","pricing":{"serverNow":"2026-12-27T00:00:00.000Z","promoEndsAt":null,"promoActive":false,"lastPromoDay":null,"sizes":{$SIZES}}""").pricing!!
        assertEquals(HourPrice(200_000), pricing.hourOf(MachineSize.S))
        assertNull(pricing.promo)
    }

    @Test
    fun aPriceThatIsNotSentIsNotMadeUp() {
        assertNull(computer("").pricing)
        assertNull(computer(""","pricing":null""").pricing)
        val empty = assertNotNull(computer(""","pricing":{}""").pricing)
        assertEquals(listOf(null, null, null), MachineSize.entries.map { empty.hourOf(it) })
        assertNull(empty.promo)

        val some = pricing(promo = true, sizes = """"s":{"listMicros":200000,"effectiveMicros":100000},"l":{"listMicros":0,"effectiveMicros":0}""")
        assertEquals(listOf(HourPrice(100_000, 200_000), null, null), MachineSize.entries.map { some.hourOf(it) })
    }

    @Test
    fun thePercentComesFromThePrices() {
        fun promo(list: Long, now: Long) = ComputerPricing(true, mapOf("s" to ComputerRate(list, now)), lastPromoDay = LocalDate(2027, 3, 31)).promo
        assertEquals(ComputerPromo(25, LocalDate(2027, 3, 31)), promo(200_000, 150_000))
        assertEquals(33, promo(300_000, 200_000)?.percentOff)
        assertNull(promo(200_000, 200_000), "nothing is off")
        assertEquals(HourPrice(200_000), ComputerPricing(true, mapOf("s" to ComputerRate(200_000, 200_000))).hourOf(MachineSize.S))
        assertNull(ComputerPricing(true, mapOf("s" to ComputerRate(200_000, 100_000))).promo, "the server names no last day")
    }

    private companion object {
        const val SIZES = """"s":{"listMicros":200000,"effectiveMicros":100000},"m":{"listMicros":400000,"effectiveMicros":200000},"l":{"listMicros":800000,"effectiveMicros":400000}"""
    }
}
