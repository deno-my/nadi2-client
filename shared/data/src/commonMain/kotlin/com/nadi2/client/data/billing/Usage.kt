package com.nadi2.client.data.billing

import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

enum class UsageRange(val wire: String) { TODAY("today"), WEEK("7d"), MONTH("30d"), ALL("all") }

/** A model as the usage names it. */
@Serializable
data class UsageModel(val provider: String, val model: String, /** Paid with credit. */ val hosted: Boolean = false)

data class UsageFilter(val range: UsageRange = UsageRange.MONTH, val botId: String? = null, val model: UsageModel? = null)

@Serializable
data class UsageTotals(val runs: Int = 0, val totalTokens: Long? = null, val costUsd: Double? = null, /** Some use had no count, so there were more tokens. */ val tokensPartial: Boolean = false)

@Serializable
data class UsageBot(val id: String, val name: String? = null, val deleted: Boolean = false, val runs: Int = 0, val costUsd: Double? = null)

@Serializable
data class ModelUsage(
    val provider: String,
    val model: String,
    val hosted: Boolean = false,
    val modelCalls: Int = 0,
    val inputTokens: Long? = null,
    val cachedTokens: Long? = null,
    val outputTokens: Long? = null,
    val costUsd: Double? = null,
) {
    val id: UsageModel get() = UsageModel(provider, model, hosted)
}

/** One bar of the chart: the day it starts on, such as `2026-12-18`, and what was used. */
@Serializable
data class UsagePoint(
    val date: String,
    /** Null when there were runs whose tokens the provider did not report. */
    val totalTokens: Long? = null,
    /** Null when there were runs whose cost is not known. */
    val costUsd: Double? = null,
    /** Null from a server that does not count them by day. */
    val runs: Int? = null,
)

/** What the person's bots used. [bots] and [modelOptions] are the choices to narrow it by. */
@Serializable
data class Usage(
    val bots: List<UsageBot> = emptyList(),
    val modelOptions: List<UsageModel> = emptyList(),
    val totals: UsageTotals = UsageTotals(),
    val models: List<ModelUsage> = emptyList(),
    /** `day` or `month`. */
    val overTimeUnit: String = "day",
    val overTime: List<UsagePoint> = emptyList(),
)

/** How much of an allowance is used. [period] is `session`, `week` or `month`. */
@Serializable
data class PlanWindow(val period: String, val usedPercent: Double, val resetsAt: Instant? = null)

/** A linked AI subscription's allowances. */
@Serializable
data class PlanLimits(
    val credentialId: String,
    val name: String,
    val label: String = "",
    val windows: List<PlanWindow> = emptyList(),
    /** When the provider was read; null from a server that does not say. */
    val fetchedAt: Instant? = null,
)

/** A reading this old no longer says what is left. */
private val TOO_OLD = 30.minutes

/** The allowances that still hold at [now]: not from a reading that is too old, nor from before their own reset. */
fun List<PlanLimits>.validAt(now: Instant): List<PlanLimits> = mapNotNull { plan ->
    if (plan.fetchedAt != null && now - plan.fetchedAt >= TOO_OLD) return@mapNotNull null
    plan.copy(windows = plan.windows.filter { it.resetsAt == null || it.resetsAt > now }).takeIf { it.windows.isNotEmpty() }
}

/** When the first of these allowances stops being valid, see [validAt]. */
fun List<PlanLimits>.validUntil(): Instant? = flatMap { plan -> plan.windows.mapNotNull { it.resetsAt } + listOfNotNull(plan.fetchedAt?.plus(TOO_OLD)) }.minOrNull()
