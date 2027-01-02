package com.nadi2.client.desktop.fake

/** The affiliate program of [FakeAccount], with the made-up people of the mockups. What they earned is at the rates in the overview. */
class FakeAffiliate(private val availableCents: Int = 2_000, private val open: Boolean = true, private val canAddCode: Boolean = false, private val empty: Boolean = false) {
    fun answer(path: String): FakeAccount.Answer? = when (path) {
        "/api/app/affiliate", "/api/app/affiliate/code" -> ok(overview())
        "/api/app/affiliate/referrals" -> ok(page(REFERRALS))
        "/api/app/affiliate/earnings" -> ok(page(EARNINGS))
        "/api/app/affiliate/payouts" -> ok(page(PAYOUTS))
        "/api/app/affiliate/convert", "/api/app/affiliate/cash-out" -> FakeAccount.Answer(502, "")
        "/api/app/billing/referral/claim" -> ok("""{"ok":true}""")
        else -> null
    }

    private fun ok(body: String) = FakeAccount.Answer(200, body)

    private fun page(items: List<String>) = """{"items":[${if (empty) "" else items.joinToString(",")}],"nextCursor":null}"""

    private fun overview() = """{"code":"sample24","url":"https://nadi.bot/sign-up?ref=sample24","codeChangeAt":null,"availableCents":$availableCents,"onHoldCents":${if (empty) 0 else 2_300},
        "nextRelease":${if (empty) "null" else """{"at":"2027-01-24T04:00:00.000Z","amountCents":1500}"""},"open":$open,"terms":{"planRateBps":1500,"topupRateBps":500,"earningMonths":12},"holdDays":45,
        "credit":{"minimumCents":500,"bonusBps":1000},"cashOut":{"minimumCents":2000,"banks":[{"id":"maybank","name":"Maybank"},{"id":"cimb","name":"CIMB Bank"},{"id":"public-bank","name":"Public Bank"},{"id":"duitnow","name":"DuitNow ID"}]},
        "addCodeUntil":${if (canAddCode) "\"2027-01-09T04:00:00.000Z\"" else "null"}}"""

    private companion object {
        fun referral(id: String, name: String, day: String, plan: String? = null, past: String? = null) =
            """{"id":"$id","name":"$name","signedUpAt":"${day}T04:00:00.000Z","plan":${plan.json()},"pastPlan":${past.json()}}"""

        fun earning(day: String, name: String, person: String, plan: String?, status: String, cents: Int, releases: String? = null, payout: String? = null) =
            """{"id":"$day-$person","paidAt":"${day}T04:00:00.000Z","person":{"id":"$person","name":"$name"},"kind":"${if (plan == null) "topup" else "plan"}","plan":${plan.json()},"interval":${"month".takeIf { plan != null }.json()},
                "status":"$status","releasesAt":${releases?.let { "${it}T04:00:00.000Z" }.json()},"paymentCents":10000,"amountCents":$cents,"unusedCents":${if (payout == null) cents else 0},"payouts":[${payout?.let { "\"$it\"" }.orEmpty()}]}"""

        fun payout(number: String, day: String, type: String, cents: Int, bonus: Int, bank: String = "null") =
            """{"id":"$number","number":"$number","createdAt":"${day}T04:00:00.000Z","type":"$type","amountCents":$cents,"bonusCents":$bonus,"totalCents":${cents + bonus},"status":"paid","rejectReason":null,"bank":$bank}"""

        fun String?.json() = this?.let { "\"$it\"" } ?: "null"

        val REFERRALS = listOf(
            referral("9TRB", "farh****", "2026-12-31", "pro"), referral("2HPL", "haz****", "2026-12-22"), referral("C8WD", "sitn****", "2026-11-01", past = "refunded"),
            referral("M4QX", "dani****", "2026-10-02", "standard"), referral("7K2F", "aina****", "2026-09-09", "max"),
        )
        val EARNINGS = listOf(
            earning("2026-12-31", "farh****", "9TRB", "pro", "on_hold", 300, "2027-02-14"),
            earning("2026-12-28", "dani****", "M4QX", null, "on_hold", 500, "2027-02-11"),
            earning("2026-12-10", "aina****", "7K2F", "max", "on_hold", 1_500, "2027-01-24"),
            earning("2026-11-10", "aina****", "7K2F", "max", "available", 1_500),
            earning("2026-11-05", "dani****", "M4QX", null, "available", 500),
            earning("2026-11-02", "sitn****", "C8WD", "pro", "refunded", 0),
            earning("2026-10-10", "aina****", "7K2F", "max", "used", 1_500, payout = "P-1002"),
            earning("2026-10-03", "dani****", "M4QX", null, "used", 500, payout = "P-1002"),
            earning("2026-09-12", "aina****", "7K2F", null, "used", 500, payout = "P-1001"),
            earning("2026-09-10", "aina****", "7K2F", "max", "used", 1_500, payout = "P-1001"),
        )
        val PAYOUTS = listOf(payout("P-1002", "2026-11-26", "credit", 2_000, 200), payout("P-1001", "2026-10-28", "bank", 2_000, 0, """{"name":"Maybank","last4":"0042"}"""))
    }
}
