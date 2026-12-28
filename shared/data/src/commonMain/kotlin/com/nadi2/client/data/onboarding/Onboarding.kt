package com.nadi2.client.data.onboarding

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

enum class SurveyUse(val wire: String) { PERSONAL("personal"), WORK("work"), BOTH("both") }

enum class TeamSize(val wire: String) { ONE("1"), UP_TO_10("2-10"), UP_TO_50("11-50"), UP_TO_200("51-200"), MORE("201+") }

/** A new account's answers. Each may be left out. */
data class SurveyAnswers(val use: SurveyUse? = null, val teamSize: TeamSize? = null, val source: String = "", val reason: String = "")

enum class PlanInterval(val wire: String) { MONTH("month"), YEAR("year") }

/** The subscription's prices in US cents. */
@Serializable
data class PlanPrices(val month: Int, val year: Int) {
    fun of(interval: PlanInterval): Int = if (interval == PlanInterval.YEAR) year else month
}

/** Credit that is gone at [expiresAt]. */
@Serializable
data class DatedCredit(val usd: Double, val expiresAt: Instant)

/** What is left of one allowance, in dollars. */
@Serializable
data class AllowanceUsage(val leftUsd: Double, val limitUsd: Double)

/** What the plan includes, used before any credit. */
@Serializable
data class Allowances(
    /** Null where the server has no live voice. */
    val voice: AllowanceUsage? = null,
    val computer: AllowanceUsage,
    /** When they refill, or when Free's only period ends or ended. */
    val endsAt: Instant,
    /** Free's only period, which never refills. */
    val oneTime: Boolean = false,
)

/** An hour of a computer, in millionths of a dollar: the usual price, and the one during a promotion. */
@Serializable
data class ComputerRate(val listMicros: Long, val effectiveMicros: Long)

/** What computers cost now. [sizes] are by the server's name of the size. */
@Serializable
data class ComputerPricing(
    val promoActive: Boolean = false,
    val sizes: Map<String, ComputerRate> = emptyMap(),
    /** The time by the server's clock when it said this. */
    val serverNow: Instant? = null,
    val promoEndsAt: Instant? = null,
    /** The last day in Malaysia that the promotion covers. */
    val lastPromoDay: LocalDate? = null,
) {
    /** An hour of the smallest computer, which is also the credit a computer needs to start. */
    val smallestHourUsd: Double? get() = sizes["s"]?.let { (if (promoActive) it.effectiveMicros else it.listMicros) / 1_000_000.0 }
}

/** A web subscription left unpaid beside an app store's plan. It still bills. */
@Serializable
data class StuckSubscription(val cancelAtPeriodEnd: Boolean = false)

@Serializable
data class StarterModel(val provider: String, val modelId: String)

/** The workspace's plan. What an older server does not say keeps its default. */
@Serializable
data class PlanStatus(
    val access: Boolean,
    val state: String = "none",
    /** Only an owner chooses the plan. */
    val canManage: Boolean = false,
    val freePlanOffered: Boolean = false,
    val subscriptionPrices: PlanPrices? = null,
    /** The owner has not said yet how the workspace's AI runs. */
    val modelChoicePending: Boolean = false,
    /** The server takes purchases made in the App Store. */
    val storePurchasesEnabled: Boolean = false,
    /** On Free, which a paid plan replaces. */
    val freePlan: Boolean = false,
    /** The workspace was given its plan, so there is none to buy. */
    val complimentary: Boolean = false,
    /** People the subscription pays for. [subscriptionPrices] are for one. */
    val seats: Int = 1,
    /** `month` or `year`, of a subscription. */
    val interval: String? = null,
    /** Who sold the subscription: `web`, `app_store` or `google_play`. */
    val subscriptionStore: String? = null,
    /** The payment provider knows the workspace, so its card and invoices have a page. */
    val hasCustomer: Boolean = false,
    val trialEndsAt: Instant? = null,
    val currentPeriodEndsAt: Instant? = null,
    val cancelAtPeriodEnd: Boolean = false,
    /** The subscription ended, or its payment is no longer retried. */
    val lapsed: Boolean = false,
    val endedAt: Instant? = null,
    /** Comes with the plan. */
    val monthlyCredit: DatedCredit? = null,
    /** Given by Nadi Bot, on any plan. */
    val bonusCredit: DatedCredit? = null,
    val purchasedCreditUsd: Double? = null,
    /** Null without a plan, and from an older server. */
    val allowances: Allowances? = null,
    val computerPricing: ComputerPricing? = null,
    val creditPurchasesEnabled: Boolean = true,
    /** Added to a credit payment, in hundredths of a percent. */
    val processingFeeBps: Int = 0,
    /** Said of a store purchase: the workspace had a plan already, so both bill. */
    val doubleSubscription: Boolean = false,
    /** The model credit runs in a new workspace, which is offered first. */
    val starterModel: StarterModel? = null,
    /** The free credit a new workspace was given, in cents. */
    val welcomeCreditCents: Int? = null,
    /** Free days that the next payment page adds before the first charge. */
    val freeDays: Int = 0,
    /** How a subscription that ended was billed, to offer the same first. */
    val lastInterval: String? = null,
    /** Free months earned and not used yet, which renewals use before charging. */
    val freeMonthsBanked: Int = 0,
    val stuckWebSubscription: StuckSubscription? = null,
    /** When an earlier release took the credit left after the plan ended. */
    val creditForfeitedAt: Instant? = null,
    /** The owner may end the trial now and pay for the first period. */
    val canEndTrial: Boolean = false,
    /** Ending the trial gives up days an invitation added. */
    val trialHasBonusDays: Boolean = false,
) {
    val billedEvery: PlanInterval? get() = PlanInterval.entries.firstOrNull { it.wire == interval }

    /** The last payment failed for good or the plan is paused. Paying again on the same subscription is the way back, as a new one would bill twice. */
    val resumable: Boolean get() = state == "unpaid" || state == "paused"

    val soldByStore: Boolean get() = subscriptionStore == "app_store" || subscriptionStore == "google_play"

    /** The payment provider has a page to put this right on. */
    val fixableOnTheWeb: Boolean get() = canManage && hasCustomer && !soldByStore && (resumable || state == "past_due" || state == "incomplete" || state == "canceled")
}

/** What a new account goes through once it is signed in. */
interface OnboardingApi {
    suspend fun saveSurvey(answers: SurveyAnswers): Nadi2Result<Unit>
    suspend fun plan(): Nadi2Result<PlanStatus>

    /** [plan], after the server asked the payment provider for news. */
    suspend fun refreshPlan(): Nadi2Result<PlanStatus>
    suspend fun startFree(): Nadi2Result<PlanStatus>

    /** The page where a computer pays for a plan, and for [creditDollars] of credit with it. */
    suspend fun checkout(interval: PlanInterval, creditDollars: Int? = null): Nadi2Result<String>

    /** The id a store purchase carries, which ties it to this workspace. */
    suspend fun storeAccountToken(): Nadi2Result<String>
    suspend fun storePurchase(signedTransaction: String): Nadi2Result<PlanStatus>

    /** Runs the workspace's AI on credit, with the model a new workspace starts on. */
    suspend fun useCredit(): Nadi2Result<Unit>

    /** Puts off how the AI runs, so it is not asked again. */
    suspend fun decideLater(): Nadi2Result<Unit>

    /** Makes and greets the first bot, in a space that never had a chat; null in any other. */
    suspend fun firstBot(): Nadi2Result<String?>

    /** Answers the first bot's question with one of its options. Only the first answer counts, from any device. */
    suspend fun chooseFocus(botId: String, optionId: String): Nadi2Result<Unit>

    /** Closes the first bot's question without an answer. */
    suspend fun dismissFocus(botId: String): Nadi2Result<Unit>
}

/** [OnboardingApi] on the App API. These routes are in [com.nadi2.client.data.ServerRoute]; ask only a server that has them. */
class AppApiOnboarding(private val transport: AppApiTransport) : OnboardingApi {
    override suspend fun saveSurvey(answers: SurveyAnswers) = post(
        "/onboarding/survey",
        SurveyBody(
            use = answers.use?.wire,
            teamSize = answers.teamSize?.wire.takeIf { answers.use == SurveyUse.WORK || answers.use == SurveyUse.BOTH },
            source = answers.source.trim().take(SOURCE_MAX).ifEmpty { null },
            reason = answers.reason.trim().take(REASON_MAX).ifEmpty { null },
        ),
        SurveyBody.serializer(), JsonObject.serializer(),
    ).map { }

    override suspend fun plan() = transport.get("/billing/plan", emptyList(), PlanStatus.serializer())

    override suspend fun refreshPlan() = post("/billing/refresh", PlanStatus.serializer())

    override suspend fun startFree() = post("/billing/start-free", PlanStatus.serializer())

    override suspend fun checkout(interval: PlanInterval, creditDollars: Int?) =
        post("/billing/checkout", CheckoutBody("desktop", interval.wire, creditDollars?.times(100)), CheckoutBody.serializer(), CheckoutAnswer.serializer()).map { it.url }

    override suspend fun storeAccountToken() = post("/billing/store-account", StoreAccountAnswer.serializer()).map { it.appAccountToken }

    override suspend fun storePurchase(signedTransaction: String) =
        post("/billing/store-purchase", StorePurchaseBody(signedTransaction, "app_store"), StorePurchaseBody.serializer(), PlanStatus.serializer())

    override suspend fun useCredit() = post("/onboarding/use-credit", JsonObject.serializer()).map { }

    override suspend fun decideLater() = post("/onboarding/skip-ai", JsonObject.serializer()).map { }

    override suspend fun firstBot() = post("/onboarding/first-bot", FirstBotAnswer.serializer()).map { it.botId }

    override suspend fun chooseFocus(botId: String, optionId: String) =
        post("/onboarding/choose", FocusBody(botId, optionId), FocusBody.serializer(), JsonObject.serializer()).map { }

    override suspend fun dismissFocus(botId: String) =
        post("/onboarding/dismiss-focus", FocusBody(botId), FocusBody.serializer(), JsonObject.serializer()).map { }

    private suspend fun <T> post(path: String, answer: DeserializationStrategy<T>) = post(path, JsonObject(emptyMap()), JsonObject.serializer(), answer)

    private suspend fun <B, T> post(path: String, body: B, serializer: KSerializer<B>, answer: DeserializationStrategy<T>) =
        transport.send("POST", path, emptyList(), body, serializer, answer)

    @Serializable
    private class SurveyBody(val use: String? = null, val teamSize: String? = null, val source: String? = null, val reason: String? = null)

    @Serializable
    private class CheckoutBody(val client: String, val interval: String, val creditCents: Int? = null)

    @Serializable
    private class CheckoutAnswer(val url: String)

    @Serializable
    private class StoreAccountAnswer(val appAccountToken: String)

    @Serializable
    private class StorePurchaseBody(val signedTransaction: String, val store: String)

    @Serializable
    private class FocusBody(val botId: String, val optionId: String? = null)

    @Serializable
    private class FirstBotAnswer(val botId: String? = null)

    private companion object {
        const val SOURCE_MAX = 500
        const val REASON_MAX = 2_000
    }
}
