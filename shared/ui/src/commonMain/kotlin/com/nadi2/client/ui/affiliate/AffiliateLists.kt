package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.affiliate.AffiliateEarning
import com.nadi2.client.data.affiliate.AffiliatePayout
import com.nadi2.client.data.affiliate.AffiliateReferral
import com.nadi2.client.ui.Cell
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.StatusMark
import com.nadi2.client.ui.TableRow
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.organization.PartsRow
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.affiliate_col_amount
import com.nadi2.client.ui.resources.affiliate_col_bonus
import com.nadi2.client.ui.resources.affiliate_col_date
import com.nadi2.client.ui.resources.affiliate_col_earn
import com.nadi2.client.ui.resources.affiliate_col_paid_for
import com.nadi2.client.ui.resources.affiliate_col_paid_on
import com.nadi2.client.ui.resources.affiliate_col_payout
import com.nadi2.client.ui.resources.affiliate_col_person
import com.nadi2.client.ui.resources.affiliate_col_plan
import com.nadi2.client.ui.resources.affiliate_col_signed_up
import com.nadi2.client.ui.resources.affiliate_col_status
import com.nadi2.client.ui.resources.affiliate_col_total
import com.nadi2.client.ui.resources.affiliate_col_type
import com.nadi2.client.ui.resources.affiliate_earnings_detail
import com.nadi2.client.ui.resources.affiliate_earnings_failed
import com.nadi2.client.ui.resources.affiliate_earnings_none
import com.nadi2.client.ui.resources.affiliate_line_date
import com.nadi2.client.ui.resources.affiliate_no_bonus
import com.nadi2.client.ui.resources.affiliate_payouts_detail
import com.nadi2.client.ui.resources.affiliate_payouts_failed
import com.nadi2.client.ui.resources.affiliate_payouts_none
import com.nadi2.client.ui.resources.affiliate_plan_starter
import com.nadi2.client.ui.resources.affiliate_referrals_detail
import com.nadi2.client.ui.resources.affiliate_referrals_failed
import com.nadi2.client.ui.resources.affiliate_referrals_none
import com.nadi2.client.ui.resources.affiliate_show_all
import com.nadi2.client.ui.resources.affiliate_show_all_of
import com.nadi2.client.ui.resources.affiliate_show_more
import com.nadi2.client.ui.resources.affiliate_signed_up_on
import com.nadi2.client.ui.resources.affiliate_with_bonus
import com.nadi2.client.ui.rowButton
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What a list says of itself, when it is empty and when it could not be read. */
private class ListWords(val detail: StringResource, val none: StringResource, val failed: StringResource)

private val AffiliateList.words: ListWords
    get() = when (this) {
        AffiliateList.REFERRALS -> ListWords(Res.string.affiliate_referrals_detail, Res.string.affiliate_referrals_none, Res.string.affiliate_referrals_failed)
        AffiliateList.EARNINGS -> ListWords(Res.string.affiliate_earnings_detail, Res.string.affiliate_earnings_none, Res.string.affiliate_earnings_failed)
        AffiliateList.PAYOUTS -> ListWords(Res.string.affiliate_payouts_detail, Res.string.affiliate_payouts_none, Res.string.affiliate_payouts_failed)
    }

/** How many of a list a computer's page shows before "Show all". */
private val AffiliateList.shownFirst: Int get() = if (this == AffiliateList.REFERRALS) 3 else 4

/** A computer's page has the newest of each list. */
@Composable
internal fun AffiliateTables(model: AffiliateViewModel) {
    for (list in AffiliateList.entries) OfList(model, list) { paged, state, heads, row -> FirstRows(list, paged, state, { model.openList(list) }, heads, row) }
}

/** One whole list, read on as far as the person asks. */
@Composable
internal fun AffiliateListPage(model: AffiliateViewModel, list: AffiliateList) = OfList(model, list) { paged, state, heads, row -> WholeList(list, paged, state, heads, row) }

/** Calls [content] with what [list] holds and how it is drawn: a table's heading and a row. */
@Composable
private fun OfList(model: AffiliateViewModel, list: AffiliateList, content: @Composable (PagedList<*>, ListState<*>, @Composable RowScope.() -> Unit, @Composable (Any) -> Unit) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    when (list) {
        AffiliateList.REFERRALS -> {
            val state by model.referrals.state.collectAsStateWithLifecycle()
            content(model.referrals, state, { ReferralHeads() }) { row -> if (desktop) ReferralCells(row as AffiliateReferral) else PhoneReferral(row as AffiliateReferral) }
        }
        AffiliateList.EARNINGS -> {
            val state by model.earnings.state.collectAsStateWithLifecycle()
            val payouts by model.payouts.state.collectAsStateWithLifecycle()
            val byNumber = payouts.items.orEmpty().associateBy { it.number }
            content(model.earnings, state, { EarningHeads() }) { row -> if (desktop) EarningCells(row as AffiliateEarning, byNumber) else PhoneEarning(row as AffiliateEarning, byNumber) }
        }
        AffiliateList.PAYOUTS -> {
            val state by model.payouts.state.collectAsStateWithLifecycle()
            content(model.payouts, state, { PayoutHeads() }) { row -> if (desktop) PayoutCells(row as AffiliatePayout) else PhonePayout(row as AffiliatePayout) }
        }
    }
}

@Composable
private fun FirstRows(list: AffiliateList, paged: PagedList<*>, state: ListState<*>, onShowAll: () -> Unit, heads: @Composable RowScope.() -> Unit, row: @Composable (Any) -> Unit) {
    val colors = Nadi2Theme.colors
    val title = stringResource(list.title)
    val all = stringResource(Res.string.affiliate_show_all_of, title)
    val items = state.items
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            if (items != null && (items.size > list.shownFirst || state.next != null)) {
                Text(stringResource(Res.string.affiliate_show_all), Modifier.rowButton(onShowAll).semantics { contentDescription = all }.padding(vertical = 2.dp), color = colors.link, style = Nadi2Theme.type.secondary)
            }
        }
        if (items == null) Waiting(list, paged, state) else {
            Rows(list, items.take(list.shownFirst), heads, row)
            if (state.error != null) RetryLine(stringResource(list.words.failed), paged::retry)
        }
    }
}

@Composable
private fun WholeList(list: AffiliateList, paged: PagedList<*>, state: ListState<*>, heads: @Composable RowScope.() -> Unit, row: @Composable (Any) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(stringResource(list.words.detail), Modifier.padding(horizontal = if (desktop) 0.dp else Nadi2Spacing.xs), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        val items = state.items
        if (items == null) return@Column Waiting(list, paged, state)
        Rows(list, items, heads, row)
        when {
            state.error != null -> RetryLine(stringResource(list.words.failed), paged::retry)
            state.next != null -> Nadi2Button(
                stringResource(Res.string.affiliate_show_more), paged::more, if (desktop) Modifier else Modifier.fillMaxWidth(),
                variant = ButtonVariant.SECONDARY, size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT, busy = state.loading,
            )
        }
    }
}

/** Nothing was read yet. */
@Composable
private fun Waiting(list: AffiliateList, paged: PagedList<*>, state: ListState<*>) {
    if (state.error != null) RetryLine(stringResource(list.words.failed), paged::retry) else Spinner()
}

@Composable
private fun Rows(list: AffiliateList, items: List<*>, heads: @Composable RowScope.() -> Unit, row: @Composable (Any) -> Unit) {
    val none = stringResource(list.words.none)
    val desktop = Nadi2Theme.isDesktop
    SettingsSection(null) {
        if (items.isEmpty()) {
            custom { Text(none, Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = 12.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary) }
            return@SettingsSection
        }
        if (desktop) custom { TableRow(content = heads) }
        for (item in items.filterNotNull()) custom { row(item) }
    }
}

// ---------- A computer's tables ----------

@Composable
private fun RowScope.Head(text: StringResource, weight: Float? = null, width: Dp? = null, end: Boolean = false) = Cell(stringResource(text), weight, width, end, ink = Nadi2Theme.colors.mutedForeground)

/** Holds the longest day, as "28 Dec 2026". */
private val DayWidth = 92.dp

/** The name, and the id that tells two alike apart. */
@Composable
private fun person(name: String, id: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(name) }
    withStyle(SpanStyle(color = Nadi2Theme.colors.mutedForeground)) { append(" #$id") }
}

@Composable
private fun plan(referral: AffiliateReferral): AnnotatedString {
    val name = planName(referral.plan)?.let { stringResource(it) }
    val starter = stringResource(Res.string.affiliate_plan_starter)
    val why = withoutPlan(referral.pastPlan)
    val quiet = Nadi2Theme.colors.mutedForeground
    return buildAnnotatedString {
        append(name ?: starter)
        if (name == null) withStyle(SpanStyle(color = quiet)) { append(" $why") }
    }
}

@Composable
private fun RowScope.RichCell(text: AnnotatedString, weight: Float, end: Boolean = false) =
    Text(text, Modifier.weight(weight), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary, textAlign = if (end) TextAlign.End else TextAlign.Start, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun RowScope.ReferralHeads() {
    Head(Res.string.affiliate_col_signed_up, weight = 0.35f)
    Head(Res.string.affiliate_col_person, weight = 0.5f)
    Head(Res.string.affiliate_col_plan, weight = 0.5f, end = true)
}

@Composable
private fun ReferralCells(row: AffiliateReferral) = TableRow {
    Cell(row.signedUpAt.affiliateDay(), weight = 0.35f)
    RichCell(person(row.name, row.id), 0.5f)
    RichCell(plan(row), 0.5f, end = true)
}

@Composable
private fun RowScope.EarningHeads() {
    Head(Res.string.affiliate_col_paid_on, width = DayWidth)
    Head(Res.string.affiliate_col_person, weight = 1f)
    Head(Res.string.affiliate_col_paid_for, weight = 1.1f)
    Head(Res.string.affiliate_col_status, weight = 1.5f)
    Head(Res.string.affiliate_col_earn, width = 84.dp, end = true)
}

@Composable
private fun EarningCells(row: AffiliateEarning, payouts: Map<String, AffiliatePayout>) = TableRow {
    Cell(row.paidAt.affiliateDay(), width = DayWidth)
    RichCell(person(row.person.name, row.person.id), 1f)
    Cell(row.paidFor(), weight = 1.1f)
    Box(Modifier.weight(1.5f)) { row.statusText(payouts).let { StatusMark(it.text, it.ink) } }
    Cell(money(row.amountCents), width = 84.dp, end = true)
}

@Composable
private fun RowScope.PayoutHeads() {
    Head(Res.string.affiliate_col_date, width = DayWidth)
    Head(Res.string.affiliate_col_payout, width = 64.dp)
    Head(Res.string.affiliate_col_type, weight = 1.4f)
    Head(Res.string.affiliate_col_status, weight = 0.8f)
    Head(Res.string.affiliate_col_amount, weight = 0.6f)
    Head(Res.string.affiliate_col_bonus, weight = 0.5f)
    Head(Res.string.affiliate_col_total, width = 84.dp, end = true)
}

@Composable
private fun PayoutCells(row: AffiliatePayout) = TableRow {
    Cell(row.createdAt.affiliateDay(), width = DayWidth)
    Cell("#${row.number}", width = 64.dp, strong = true)
    Column(Modifier.weight(1.4f)) {
        Text(row.typeText(), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
        row.destinationText()?.let { Under(it) }
        row.rejectReason?.let { Under(it) }
    }
    Box(Modifier.weight(0.8f)) { row.statusText().let { StatusMark(it.text, it.ink) } }
    Cell(money(row.amountCents), weight = 0.6f)
    if (row.bonusCents > 0) Cell("+${money(row.bonusCents)}", weight = 0.5f, ink = Nadi2Theme.colors.success) else Cell(stringResource(Res.string.affiliate_no_bonus), weight = 0.5f)
    Cell(money(row.totalCents), width = 84.dp, end = true, strong = true)
}

@Composable
private fun Under(text: String) = Text(text, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)

// ---------- A phone's rows ----------

/** Two lines at each end: who or what and when, the amount and its state. */
@Composable
private fun PhoneRow(title: AnnotatedString, detail: String, value: String, state: String, ink: Color, strong: Boolean = true, under: @Composable () -> Unit = {}) = PartsRow(Modifier.semantics(mergeDescendants = true) {}) {
    Column(Modifier.weight(1f)) {
        Text(title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
        Under(detail)
        under()
    }
    Column(horizontalAlignment = Alignment.End) {
        Text(value, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal), textAlign = TextAlign.End)
        Text(state, color = ink, style = Nadi2Theme.type.caption, textAlign = TextAlign.End)
    }
}

@Composable
private fun PhoneReferral(row: AffiliateReferral) {
    val plan = planName(row.plan)
    PhoneRow(
        buildAnnotatedString {
            append(row.name)
            withStyle(SpanStyle(color = Nadi2Theme.colors.mutedForeground)) { append(" #${row.id}") }
        },
        stringResource(Res.string.affiliate_signed_up_on, row.signedUpAt.affiliateDay()),
        stringResource(plan ?: Res.string.affiliate_plan_starter), if (plan == null) withoutPlan(row.pastPlan) else "", Nadi2Theme.colors.mutedForeground, strong = false,
    )
}

@Composable
private fun PhoneEarning(row: AffiliateEarning, payouts: Map<String, AffiliatePayout>) {
    val status = row.statusText(payouts)
    PhoneRow(AnnotatedString(row.person.name), stringResource(Res.string.affiliate_line_date, row.paidFor(), row.paidAt.affiliateDay()), money(row.amountCents), status.text, status.ink)
}

@Composable
private fun PhonePayout(row: AffiliatePayout) {
    val status = row.statusText()
    PhoneRow(AnnotatedString(row.typeText()), stringResource(Res.string.affiliate_line_date, "#${row.number}", row.createdAt.affiliateDay()), money(row.totalCents), status.text, status.ink) {
        row.destinationText()?.let { Under(it) }
        if (row.bonusCents > 0) Under(stringResource(Res.string.affiliate_with_bonus, money(row.bonusCents)))
        row.rejectReason?.let { Under(it) }
    }
}
