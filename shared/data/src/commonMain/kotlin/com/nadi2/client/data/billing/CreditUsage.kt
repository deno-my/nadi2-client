package com.nadi2.client.data.billing

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** What the credit list can be narrowed to. */
enum class CreditType(val wire: String) { TOP_UP("topup"), REFUND("refund"), FORFEIT("forfeit"), COMPUTER("computer"), MODEL("model") }

/** Which credit changes to list: since [from], which is the month's start when null, and before [to]. */
data class CreditFilter(val from: Instant? = null, val to: Instant? = null, val botId: String? = null, val type: CreditType? = null)

/** One change of the credit. Amounts are in millionths of a dollar, and below zero when credit was used. */
@Serializable
data class CreditRow(
    val key: String,
    val at: Instant,
    /** A [CreditType], `grant` or `voice`. */
    val kind: String,
    val amountMicros: Long,
    val balanceAfterMicros: Long? = null,
    val botId: String? = null,
    val botName: String? = null,
    val teamComputer: Boolean = false,
    val model: String? = null,
    val calls: Int = 0,
    val size: String? = null,
    /** When a computer ran; it has no end while it is [live]. */
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    /** How long a computer ran or a live voice call lasted. */
    val minutes: Int? = null,
    /** Still going on. */
    val live: Boolean = false,
    val welcomeCreditExpiresAt: Instant? = null,
    val monthlyCreditExpiresAt: Instant? = null,
    val expired: Boolean = false,
) {
    val expiresAt: Instant? get() = welcomeCreditExpiresAt ?: monthlyCreditExpiresAt
}

@Serializable
data class CreditTotals(val addedMicros: Long = 0, val computersMicros: Long = 0, val modelsMicros: Long = 0)

@Serializable
data class CreditBot(val botId: String? = null, val botName: String? = null, val spentMicros: Long = 0)

/** Credit changes, the newest first, with what they add up to. */
@Serializable
data class CreditPage(
    val live: List<CreditRow> = emptyList(),
    val rows: List<CreditRow> = emptyList(),
    val nextCursor: String? = null,
    val totals: CreditTotals = CreditTotals(),
    val byBot: List<CreditBot> = emptyList(),
    val balanceMicros: Long = 0,
)

@Serializable
data class CreditCall(val id: String, val at: Instant, val inputTokens: Long? = null, val outputTokens: Long? = null, val amountMicros: Long = 0)

/** The calls behind one row of model use; [total] counts those left out too. */
@Serializable
data class CreditCalls(val calls: List<CreditCall> = emptyList(), val total: Int = 0)

/** A file of the listed changes. [truncated] when there were more than fit. */
@Serializable
data class CreditCsv(val filename: String, val csv: String, val truncated: Boolean = false)

/** The [CreditBot.botId] of the computer the bots share. */
const val TEAM_COMPUTER = "team"
