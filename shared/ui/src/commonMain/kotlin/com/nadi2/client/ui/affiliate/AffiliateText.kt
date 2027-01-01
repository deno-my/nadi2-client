package com.nadi2.client.ui.affiliate

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.affiliate.AFFILIATE_CODE_LENGTH
import com.nadi2.client.data.affiliate.AffiliateEarning
import com.nadi2.client.data.affiliate.AffiliatePayout
import com.nadi2.client.data.affiliate.AffiliateRefusal
import com.nadi2.client.data.affiliate.AffiliateTerms
import com.nadi2.client.data.affiliate.refusal
import com.nadi2.client.ui.day
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.affiliate_closed
import com.nadi2.client.ui.resources.affiliate_code_wrong
import com.nadi2.client.ui.resources.affiliate_for_month
import com.nadi2.client.ui.resources.affiliate_for_topup
import com.nadi2.client.ui.resources.affiliate_for_year
import com.nadi2.client.ui.resources.affiliate_paid
import com.nadi2.client.ui.resources.affiliate_plan_ended
import com.nadi2.client.ui.resources.affiliate_plan_max
import com.nadi2.client.ui.resources.affiliate_plan_none
import com.nadi2.client.ui.resources.affiliate_plan_other
import com.nadi2.client.ui.resources.affiliate_plan_pro
import com.nadi2.client.ui.resources.affiliate_plan_refunded
import com.nadi2.client.ui.resources.affiliate_plan_standard
import com.nadi2.client.ui.resources.affiliate_processing
import com.nadi2.client.ui.resources.affiliate_refused_account
import com.nadi2.client.ui.resources.affiliate_refused_balance
import com.nadi2.client.ui.resources.affiliate_refused_bank
import com.nadi2.client.ui.resources.affiliate_refused_code_added
import com.nadi2.client.ui.resources.affiliate_refused_code_invalid
import com.nadi2.client.ui.resources.affiliate_refused_code_late
import com.nadi2.client.ui.resources.affiliate_refused_code_own
import com.nadi2.client.ui.resources.affiliate_refused_code_recent
import com.nadi2.client.ui.resources.affiliate_refused_code_taken
import com.nadi2.client.ui.resources.affiliate_refused_owner
import com.nadi2.client.ui.resources.affiliate_refused_reused
import com.nadi2.client.ui.resources.affiliate_rejected
import com.nadi2.client.ui.resources.affiliate_status_available
import com.nadi2.client.ui.resources.affiliate_status_cashed
import com.nadi2.client.ui.resources.affiliate_status_cashing
import com.nadi2.client.ui.resources.affiliate_status_converted
import com.nadi2.client.ui.resources.affiliate_status_disputed
import com.nadi2.client.ui.resources.affiliate_status_hold
import com.nadi2.client.ui.resources.affiliate_status_part
import com.nadi2.client.ui.resources.affiliate_status_refunded
import com.nadi2.client.ui.resources.affiliate_status_used
import com.nadi2.client.ui.resources.affiliate_terms
import com.nadi2.client.ui.resources.affiliate_terms_plan
import com.nadi2.client.ui.resources.affiliate_terms_topup
import com.nadi2.client.ui.resources.affiliate_to_bank
import com.nadi2.client.ui.resources.affiliate_to_duitnow
import com.nadi2.client.ui.resources.affiliate_type_bank
import com.nadi2.client.ui.resources.affiliate_type_credit
import com.nadi2.client.ui.resources.affiliate_type_duitnow
import com.nadi2.client.ui.shortDay
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** "$25.00", or "−$5.00" below zero. */
internal fun money(cents: Long): String = (if (cents < 0) "−$" else "$") + "${abs(cents) / 100}.${(abs(cents) % 100).toString().padStart(2, '0')}"

/** Without the cents when there are none, as a minimum reads: "$5". */
internal fun shortMoney(cents: Long): String = if (cents % 100 == 0L) money(cents).removeSuffix(".00") else money(cents)

/** "20%", "2.5%" or "0.25%" from hundredths of a percent. */
internal fun percent(bps: Int): String {
    val part = (bps % 100).toString().padStart(2, '0').trimEnd('0')
    return "${bps / 100}" + (if (part.isEmpty()) "" else ".$part") + "%"
}

/** The day, on a phone without its year while that is clear. */
@Composable
internal fun Instant.affiliateDay(): String = if (Nadi2Theme.isDesktop || (Clock.System.now() - this).absoluteValue > YEAR_IS_CLEAR) day() else shortDay()

private val YEAR_IS_CLEAR = 300.days

/** What each new referral earns; null when that is nothing. */
@Composable
internal fun AffiliateTerms.line(): String? {
    val plan = percent(planRateBps)
    val topup = percent(topupRateBps)
    return when {
        earningMonths <= 0 || planRateBps <= 0 && topupRateBps <= 0 -> null
        topupRateBps <= 0 -> pluralStringResource(Res.plurals.affiliate_terms_plan, earningMonths, plan, earningMonths)
        planRateBps <= 0 -> pluralStringResource(Res.plurals.affiliate_terms_topup, earningMonths, topup, earningMonths)
        else -> pluralStringResource(Res.plurals.affiliate_terms, earningMonths, plan, topup, earningMonths)
    }
}

/** [text] with [strong] in bold, where it is in it. */
internal fun withStrong(text: String, strong: String, ink: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    val at = if (strong.isEmpty()) -1 else text.lastIndexOf(strong)
    if (at < 0) return@buildAnnotatedString append(text)
    append(text.substring(0, at))
    withStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold)) { append(strong) }
    append(text.substring(at + strong.length))
}

internal fun planName(plan: String?): StringResource? = when (plan) {
    null -> null
    "max" -> Res.string.affiliate_plan_max
    "pro" -> Res.string.affiliate_plan_pro
    "standard" -> Res.string.affiliate_plan_standard
    else -> Res.string.affiliate_plan_other
}

/** Why someone on no paid plan is on none. */
@Composable
internal fun withoutPlan(pastPlan: String?): String = stringResource(
    when (pastPlan) {
        "refunded" -> Res.string.affiliate_plan_refunded
        "ended" -> Res.string.affiliate_plan_ended
        else -> Res.string.affiliate_plan_none
    },
)

@Composable
internal fun AffiliateEarning.paidFor(): String {
    if (kind == "topup") return stringResource(Res.string.affiliate_for_topup, shortMoney(paymentCents))
    val plan = stringResource(planName(plan) ?: Res.string.affiliate_plan_other)
    return when (interval) {
        "year" -> stringResource(Res.string.affiliate_for_year, plan)
        "month" -> stringResource(Res.string.affiliate_for_month, plan)
        else -> plan
    }
}

/** A status in words, and the colour that goes with it. */
internal class StatusText(val text: String, val ink: Color)

/** [payouts] are those read so far, by their number. They say how an earning was used. */
@Composable
internal fun AffiliateEarning.statusText(payoutsByNumber: Map<String, AffiliatePayout>): StatusText {
    val colors = Nadi2Theme.colors
    val quiet = colors.mutedForeground
    return when (status) {
        "refunded" -> StatusText(stringResource(Res.string.affiliate_status_refunded), colors.destructive)
        "disputed" -> StatusText(stringResource(Res.string.affiliate_status_disputed), quiet)
        "on_hold" -> StatusText(stringResource(Res.string.affiliate_status_hold, releasesAt?.affiliateDay().orEmpty()), quiet)
        "available" -> StatusText(if (unusedCents < amountCents) stringResource(Res.string.affiliate_status_part, money(unusedCents)) else stringResource(Res.string.affiliate_status_available), colors.success)
        else -> {
            val uses = payouts.map { payoutsByNumber[it] }
            val said = when {
                uses.isNotEmpty() && uses.all { it?.type == "credit" } -> Res.string.affiliate_status_converted
                uses.isEmpty() || uses.any { it?.type != "bank" } -> Res.string.affiliate_status_used
                uses.any { it?.status == "processing" } -> Res.string.affiliate_status_cashing
                else -> Res.string.affiliate_status_cashed
            }
            StatusText(stringResource(said, payouts.joinToString(", ") { "#$it" }), quiet)
        }
    }
}

@Composable
internal fun AffiliatePayout.statusText(): StatusText = when (status) {
    "paid" -> StatusText(stringResource(Res.string.affiliate_paid), Nadi2Theme.colors.success)
    "rejected" -> StatusText(stringResource(Res.string.affiliate_rejected), Nadi2Theme.colors.destructive)
    else -> StatusText(stringResource(Res.string.affiliate_processing), Nadi2Theme.colors.mutedForeground)
}

/** The name the server gives a cash out to a DuitNow ID, where a bank's would be. */
private const val DUITNOW_NAME = "DuitNow ID"

@Composable
internal fun AffiliatePayout.typeText(): String = stringResource(
    when {
        type == "credit" -> Res.string.affiliate_type_credit
        bank?.name == DUITNOW_NAME -> Res.string.affiliate_type_duitnow
        else -> Res.string.affiliate_type_bank
    },
)

/** Where it went, by the last four characters only. */
@Composable
internal fun AffiliatePayout.destinationText(): String? = bank?.let { if (it.name == DUITNOW_NAME) stringResource(Res.string.affiliate_to_duitnow, it.last4) else stringResource(Res.string.affiliate_to_bank, it.name, it.last4) }

/** Why the server refused, in plain words. */
@Composable
internal fun Nadi2Error.affiliateText(): String = affiliateRefusalText(this)?.let { stringResource(it) } ?: userText()

internal fun affiliateRefusalText(error: Nadi2Error): StringResource? = when (error.refusal) {
    AffiliateRefusal.ACCOUNT_INVALID -> Res.string.affiliate_refused_account
    AffiliateRefusal.BANK_UNSUPPORTED -> Res.string.affiliate_refused_bank
    AffiliateRefusal.CODE_INVALID -> Res.string.affiliate_refused_code_invalid
    AffiliateRefusal.CODE_OWN -> Res.string.affiliate_refused_code_own
    AffiliateRefusal.CODE_ALREADY_ADDED -> Res.string.affiliate_refused_code_added
    AffiliateRefusal.CODE_WINDOW_CLOSED -> Res.string.affiliate_refused_code_late
    AffiliateRefusal.CODE_TAKEN -> Res.string.affiliate_refused_code_taken
    AffiliateRefusal.CODE_CHANGED_RECENTLY -> Res.string.affiliate_refused_code_recent
    AffiliateRefusal.BALANCE_TOO_LOW -> Res.string.affiliate_refused_balance
    AffiliateRefusal.PROGRAM_CLOSED -> Res.string.affiliate_closed
    AffiliateRefusal.REQUEST_REUSED -> Res.string.affiliate_refused_reused
    "FORBIDDEN" -> Res.string.affiliate_refused_owner
    else -> null
}

@Composable
internal fun CodeProblem.text(): String = when (this) {
    CodeProblem.Shape -> stringResource(Res.string.affiliate_code_wrong, AFFILIATE_CODE_LENGTH.first, AFFILIATE_CODE_LENGTH.last)
    is CodeProblem.Refused -> error.affiliateText()
}
