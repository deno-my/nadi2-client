package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Made-up credit of [FakeAccount]: what `GET /usage/credit` and the calls behind a row answer. */
object FakeCredit {
    private fun at(day: Int, time: String) = LocalDateTime.parse("2026-12-%02dT$time:00".format(day)).atZone(ZoneId.systemDefault()).toInstant().toString()

    private fun row(key: String, at: String, kind: String, micros: Long, after: Long?, bot: String? = null, more: String = "") =
        """{"key":"$key","at":"$at","kind":"$kind","amountMicros":$micros,"balanceAfterMicros":$after,"botId":${bot?.let { "\"b-$it\"" }},"botName":${bot?.let { "\"$it\"" }},"teamComputer":false$more}"""

    private val live = row("live", at(21, "09:41"), "computer", -40_000, null, "Researcher", ""","size":"s","startedAt":"${at(21, "09:41")}","minutes":12,"live":true""")

    private val rows = listOf(
        row("m1", at(18, "09:12"), "model", -460_000, 18_440_000, "Travel planner", ""","model":"Claude Sonnet 5.5","calls":14"""),
        row("v1", at(17, "20:05"), "voice", -180_000, 18_900_000, "Nadi", ""","minutes":6"""),
        row("c1", at(17, "16:30"), "computer", -140_000, 19_080_000, "Researcher", ""","size":"s","startedAt":"${at(17, "16:30")}","endedAt":"${at(17, "17:12")}","minutes":42"""),
        row("t1", at(14, "11:20"), "topup", 10_000_000, 19_220_000),
        row("r1", at(12, "10:00"), "refund", -5_000_000, 9_220_000),
    )

    val PAGE = """{"live":[$live],"rows":[${rows.joinToString(",")}],"nextCursor":null,"totals":{"addedMicros":10000000,"computersMicros":-180000,"modelsMicros":-460000},
        "byBot":[{"botId":"b-Travel planner","botName":"Travel planner","spentMicros":-460000},{"botId":"b-Researcher","botName":"Researcher","spentMicros":-180000},{"botId":"b-Nadi","botName":"Nadi","spentMicros":-180000}],"balanceMicros":18400000}"""

    val CALLS = """{"calls":[{"id":"1","at":"${at(18, "09:12")}","inputTokens":1204,"outputTokens":310,"amountMicros":-8300},
        {"id":"2","at":"${at(18, "09:12")}","inputTokens":86,"outputTokens":12,"amountMicros":-400},{"id":"3","at":"${at(18, "09:13")}","inputTokens":18440,"outputTokens":2102,"amountMicros":-86900}],"total":14}"""

    /** The credit of [plan]'s sources together, as the server counts its balance. The allowance is not part of it. */
    fun leftOf(plan: String): Double {
        val fields = Json.parseToJsonElement(plan).jsonObject
        val dated = listOf("monthlyCredit", "bonusCredit").sumOf { (fields[it] as? JsonObject)?.get("usd")?.jsonPrimitive?.double ?: 0.0 }
        return dated + (fields["purchasedCreditUsd"]?.jsonPrimitive?.double ?: 0.0)
    }

    fun balance(usd: Double) = """{"access":true,"balanceUsd":$usd,"canManage":true}"""

    private val RUNS = listOf(18, 12, 0, 31, 6, 24, 37)

    /** Seven days, one of them with runs whose tokens the provider did not report. */
    val USAGE = listOf(412_000 to 1.1, 268_000 to 0.62, 0 to 0.0, 731_000 to 2.4, null to 0.31, 590_000 to 1.7, 845_000 to 2.79).mapIndexed { i, (tokens, cost) ->
        """{"date":"2026-12-${17 + i}","totalTokens":$tokens,"costUsd":$cost,"runs":${RUNS[i]}}"""
    }.joinToString(",").let { days ->
        """{"bots":[],"modelOptions":[],"totals":{"runs":128,"totalTokens":2846000,"costUsd":8.92,"tokensPartial":true},"models":[
            {"provider":"anthropic","model":"claude-sonnet-5-5","hosted":true,"modelCalls":214,"inputTokens":1910000,"cachedTokens":1204000,"outputTokens":186000,"costUsd":6.72},
            {"provider":"openai","model":"gpt-6-luna","modelCalls":61,"inputTokens":690000,"cachedTokens":120000,"outputTokens":60000,"costUsd":2.2}],"overTimeUnit":"day","overTime":[$days]}"""
    }

    val LIMITS = """[{"credentialId":"c1","name":"Claude","label":"Max","windows":[{"period":"session","usedPercent":34,"resetsAt":"${Instant.now().plusSeconds(8_000)}"},{"period":"week","usedPercent":81,"resetsAt":"${Instant.now().plusSeconds(260_000)}"}]}]"""

    /** For [plan]: credit from every source, the bonus expiring before the monthly credit. */
    const val CARDS = ""","monthlyCredit":{"usd":3.4,"expiresAt":"2027-01-16T04:00:00Z"},"bonusCredit":{"usd":0.99,"expiresAt":"2026-12-31T04:00:00Z"},
        "allowances":{"computer":{"leftUsd":1.1,"limitUsd":2},"endsAt":"2027-01-16T04:00:00Z","oneTime":false},
        "computerPricing":{"serverNow":"2026-12-23T00:00:00Z","promoEndsAt":null,"promoActive":false,"lastPromoDay":null,"sizes":{"s":{"listMicros":200000,"effectiveMicros":200000}}}"""

    /** A plan that runs, with [more] fields, each after a comma, over its own. */
    fun plan(more: String = ""): String {
        val own = Json.parseToJsonElement(PLAN).jsonObject
        return JsonObject(own + Json.parseToJsonElement("{${more.removePrefix(",")}}").jsonObject).toString()
    }

    /** [plan] in one of its states, by name. */
    fun planIn(state: String): String? = when (state) {
        "paid" -> plan()
        "sources" -> plan(CARDS)
        "trial" -> plan(""","state":"trialing","trialEndsAt":"${Instant.now().plusSeconds(4 * 86_400)}"""" )
        "free" -> plan(""","state":"none","freePlan":true,"interval":null,"subscriptionStore":null,"hasCustomer":false,"currentPeriodEndsAt":null,"monthlyCredit":null""")
        "ended" -> plan(""","access":false,"state":"canceled","lapsed":true,"interval":null,"currentPeriodEndsAt":null,"monthlyCredit":null""")
        "member" -> plan(""","canManage":false""")
        else -> null
    }

    private const val PLAN = """{"access":true,"state":"active","canManage":true,"freePlanOffered":true,"subscriptionPrices":{"month":500,"year":5000},"modelChoicePending":false,
        "storePurchasesEnabled":true,"seats":1,"interval":"month","subscriptionStore":"web","hasCustomer":true,"currentPeriodEndsAt":"2027-01-16T04:00:00Z","cancelAtPeriodEnd":false,
        "monthlyCredit":{"usd":3.4,"expiresAt":"2027-01-16T04:00:00Z"},"purchasedCreditUsd":15.0,"creditPurchasesEnabled":true,"processingFeeBps":550}"""
}
