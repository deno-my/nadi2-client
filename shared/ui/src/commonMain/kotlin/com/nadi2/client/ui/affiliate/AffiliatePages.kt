package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.affiliate.AffiliateOverview
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.day
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.affiliate_add
import com.nadi2.client.ui.resources.affiliate_add_field
import com.nadi2.client.ui.resources.affiliate_add_title
import com.nadi2.client.ui.resources.affiliate_add_until
import com.nadi2.client.ui.resources.affiliate_added
import com.nadi2.client.ui.resources.affiliate_available
import com.nadi2.client.ui.resources.affiliate_below_zero
import com.nadi2.client.ui.resources.affiliate_bonus_hint
import com.nadi2.client.ui.resources.affiliate_cash_out
import com.nadi2.client.ui.resources.affiliate_cash_requested
import com.nadi2.client.ui.resources.affiliate_cash_unsettled
import com.nadi2.client.ui.resources.affiliate_convert_unsettled
import com.nadi2.client.ui.resources.affiliate_closed
import com.nadi2.client.ui.resources.affiliate_code_hint
import com.nadi2.client.ui.resources.affiliate_convert
import com.nadi2.client.ui.resources.affiliate_converted
import com.nadi2.client.ui.resources.affiliate_copy
import com.nadi2.client.ui.resources.affiliate_copy_link
import com.nadi2.client.ui.resources.affiliate_customize
import com.nadi2.client.ui.resources.affiliate_earnings
import com.nadi2.client.ui.resources.affiliate_failed
import com.nadi2.client.ui.resources.affiliate_gone
import com.nadi2.client.ui.resources.affiliate_history
import com.nadi2.client.ui.resources.affiliate_hold_days
import com.nadi2.client.ui.resources.affiliate_link
import com.nadi2.client.ui.resources.affiliate_need_both
import com.nadi2.client.ui.resources.affiliate_need_cash
import com.nadi2.client.ui.resources.affiliate_need_credit
import com.nadi2.client.ui.resources.affiliate_next
import com.nadi2.client.ui.resources.affiliate_on_hold
import com.nadi2.client.ui.resources.affiliate_ready
import com.nadi2.client.ui.resources.affiliate_share
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.sized
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The page itself: the link, the balance, and on a computer the newest of each list. */
@Composable
internal fun AffiliatePageContent(model: AffiliateViewModel, state: AffiliateUiState) {
    val overview = state.overview
    if (overview == null) {
        when {
            state.gone -> Note(stringResource(Res.string.affiliate_gone))
            state.error != null -> RetryLine(stringResource(Res.string.affiliate_failed), model::load)
            else -> Spinner()
        }
        return
    }
    val desktop = Nadi2Theme.isDesktop
    // What was read before stays, with a way to ask again.
    if (state.error != null) RetryLine(stringResource(Res.string.affiliate_failed), model::load)
    if (!desktop && overview.open) overview.terms.line()?.let { Note(it, Modifier.padding(horizontal = Nadi2Spacing.xs)) }
    Column(verticalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.md else 20.dp)) {
        if (overview.open) LinkCard(overview, model::customize) else SettingsSection(null) { custom { Text(stringResource(Res.string.affiliate_closed), Modifier.padding(Nadi2Spacing.lg), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control) } }
        BalanceCard(overview, state.notice, state.unsettled, model::openPayout)
    }
    if (state.notice == AffiliateNotice.CODE_ADDED) Done(stringResource(Res.string.affiliate_added))
    else if (overview.addCodeUntil != null) AddCode(model, state, overview.addCodeUntil?.day().orEmpty())
    if (desktop) AffiliateTables(model) else History(model)
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

/** Under a card, in line with what is in it. */
@Composable
private fun Hint(text: AnnotatedString, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) = Text(text, modifier, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = align)

/** What was just done, said once to screen readers. */
@Composable
private fun Done(text: String, modifier: Modifier = Modifier) = Row(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Nadi2Icon(Nadi2Icons.Check, 15.dp, Nadi2Theme.colors.success)
    Text(text, color = Nadi2Theme.colors.success, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
}

// ---------- The link ----------

/** Copies, and says so for a moment. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun rememberCopy(text: String): Pair<Boolean, () -> Unit> {
    val clipboard = LocalClipboardManager.current
    var copies by remember(text) { mutableStateOf(0) }
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_MS)
        copied = false
    }
    return copied to {
        clipboard.setText(AnnotatedString(text))
        copies++
    }
}

private const val COPIED_MS = 2_000L

@Composable
private fun LinkCard(overview: AffiliateOverview, onCustomize: () -> Unit) {
    val colors = Nadi2Theme.colors
    val (copied, copy) = rememberCopy(overview.url)
    val name = stringResource(Res.string.affiliate_link)
    val shown = overview.url.removePrefix("https://").removePrefix("http://")
    val link: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            withStrong(shown, overview.code.takeIf { shown.endsWith(it) }.orEmpty()), modifier.semantics { contentDescription = "$name: $shown" },
            color = colors.foreground, style = Nadi2Theme.type.control,
        )
    }
    val hint = withStrong(stringResource(Res.string.affiliate_code_hint, overview.code), overview.code)
    val customize = stringResource(Res.string.affiliate_customize)
    if (Nadi2Theme.isDesktop) SettingsSection(null) {
        custom {
            Row(Modifier.padding(Nadi2Spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Column(Modifier.weight(1f)) {
                    link(Modifier)
                    Hint(hint, Modifier.padding(top = Nadi2Spacing.xxs))
                }
                Nadi2Button(customize, onCustomize, variant = ButtonVariant.SECONDARY)
                Nadi2Button(stringResource(if (copied) Res.string.chat_copied else Res.string.affiliate_copy_link), copy)
            }
        }
    } else Column {
        val actions = rememberFileActions()
        SettingsSection(null) {
            custom {
                Column(Modifier.padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                        link(Modifier.weight(1f))
                        if (actions.canShare) LinkText(stringResource(if (copied) Res.string.chat_copied else Res.string.affiliate_copy), copy)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PhoneButton(customize, onCustomize, Modifier.weight(1f), ButtonVariant.SECONDARY)
                        if (actions.canShare) PhoneButton(stringResource(Res.string.affiliate_share), { actions.shareLink(overview.url) }, Modifier.weight(1f))
                        else PhoneButton(stringResource(if (copied) Res.string.chat_copied else Res.string.affiliate_copy_link), copy, Modifier.weight(1f))
                    }
                }
            }
        }
        Hint(hint, Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp))
    }
}

/** One of two side by side in a card. */
@Composable
private fun PhoneButton(text: String, onClick: () -> Unit, modifier: Modifier, variant: ButtonVariant = ButtonVariant.PRIMARY, enabled: Boolean = true) =
    Nadi2Button(text, onClick, modifier, variant = variant, size = ButtonSize.SMALL, enabled = enabled, pill = true, height = 44.dp, wrap = true)

// ---------- The code of who invited the person ----------

@Composable
private fun AddCode(model: AffiliateViewModel, state: AffiliateUiState, until: String) {
    val field = stringResource(Res.string.affiliate_add_field)
    LaunchedEffect(model) { snapshotFlow { model.theirCode.text.toString() }.drop(1).collect { model.theirCodeEdited() } }
    SettingsSection(stringResource(Res.string.affiliate_add_title)) {
        custom {
            Row(Modifier.padding(Nadi2Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalAlignment = Alignment.Bottom) {
                LabelledField(field, Modifier.weight(1f).widthIn(max = 360.dp), help = stringResource(Res.string.affiliate_add_until, until), error = state.addProblem?.text()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                        ProviderField(model.theirCode, field, Modifier.weight(1f), enabled = !state.addingCode, failed = state.addProblem != null, inputTransformation = InputTransformation.maxLength(64), onSubmit = model::addCode)
                        Nadi2Button(stringResource(Res.string.affiliate_add), model::addCode, variant = ButtonVariant.SECONDARY, enabled = model.theirCode.text.isNotBlank(), busy = state.addingCode, height = if (Nadi2Theme.isDesktop) 36.dp else 48.dp)
                    }
                }
            }
        }
    }
}

// ---------- The balance ----------

@Composable
private fun BalanceCard(overview: AffiliateOverview, notice: AffiliateNotice?, unsettled: Set<PayoutKind>, onUse: (PayoutKind) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val cashOut = stringResource(Res.string.affiliate_cash_out)
    val convert = stringResource(Res.string.affiliate_convert)
    val canCashOut = overview.canCashOut || PayoutKind.BANK in unsettled
    val canConvert = overview.canConvert || PayoutKind.CREDIT in unsettled
    val hint = when {
        PayoutKind.BANK in unsettled -> stringResource(Res.string.affiliate_cash_unsettled)
        PayoutKind.CREDIT in unsettled -> stringResource(Res.string.affiliate_convert_unsettled)
        else -> balanceHint(overview)
    }
    val done = when (notice) {
        AffiliateNotice.CONVERTED -> stringResource(Res.string.affiliate_converted)
        AffiliateNotice.CASH_OUT_REQUESTED -> stringResource(Res.string.affiliate_cash_requested)
        else -> null
    }
    if (!desktop) return Column {
        SettingsSection(stringResource(Res.string.affiliate_earnings)) {
            custom {
                Column(Modifier.padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                        Available(overview, Modifier.weight(1f))
                        OnHold(overview, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (overview.cashOut != null) PhoneButton(cashOut, { onUse(PayoutKind.BANK) }, Modifier.weight(1f), enabled = canCashOut)
                        PhoneButton(convert, { onUse(PayoutKind.CREDIT) }, Modifier.weight(1f), enabled = canConvert)
                    }
                }
            }
        }
        val under = Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp)
        if (done != null) Done(done, under)
        if (hint != null) Hint(AnnotatedString(hint), under)
    }
    SettingsSection(null) {
        custom {
            BoxWithConstraints(Modifier.padding(Nadi2Spacing.lg)) {
                val beside = maxWidth >= SIDE_BY_SIDE
                val amounts: @Composable (Modifier) -> Unit = { modifier ->
                    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xl)) {
                        Available(overview, Modifier.widthIn(min = 140.dp, max = 200.dp))
                        OnHold(overview, Modifier.weight(1f))
                    }
                }
                val actions: @Composable () -> Unit = {
                    Column(horizontalAlignment = if (beside) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (overview.cashOut != null) Nadi2Button(cashOut, { onUse(PayoutKind.BANK) }, enabled = canCashOut)
                            Nadi2Button(convert, { onUse(PayoutKind.CREDIT) }, enabled = canConvert)
                        }
                        if (done != null) Done(done)
                        if (hint != null) Hint(AnnotatedString(hint), Modifier.widthIn(max = 340.dp), if (beside) TextAlign.End else TextAlign.Start)
                    }
                }
                if (beside) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xl)) {
                    amounts(Modifier.weight(1f))
                    actions()
                } else Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
                    amounts(Modifier.fillMaxWidth())
                    actions()
                }
            }
        }
    }
}

/** From this width the buttons stand beside the amounts. */
private val SIDE_BY_SIDE: Dp = 660.dp

@Composable
private fun Available(overview: AffiliateOverview, modifier: Modifier) = Amount(
    stringResource(Res.string.affiliate_available), overview.availableCents, Nadi2Theme.colors.foreground,
    when {
        overview.availableCents < 0 -> stringResource(Res.string.affiliate_below_zero)
        overview.availableCents > 0 -> stringResource(Res.string.affiliate_ready)
        else -> null
    },
    modifier,
)

@Composable
private fun OnHold(overview: AffiliateOverview, modifier: Modifier) = Amount(
    stringResource(Res.string.affiliate_on_hold), overview.onHoldCents, Nadi2Theme.colors.mutedForeground,
    overview.nextRelease?.let { stringResource(Res.string.affiliate_next, money(it.amountCents), it.at.affiliateDay()) }
        ?: overview.holdDays.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.affiliate_hold_days, it, it) },
    modifier,
)

@Composable
private fun Amount(label: String, cents: Long, ink: Color, note: String?, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Text(label, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    Text(money(cents), color = ink, style = (if (desktop) sized(25, 31) else sized(29, 35)).copy(fontWeight = FontWeight.SemiBold))
    if (note != null) Text(note, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
}

/** What keeps a button from being pressed, and what converting adds. */
@Composable
private fun balanceHint(overview: AffiliateOverview): String? {
    val credit = shortMoney(overview.credit.minimumCents)
    val cash = overview.cashOut?.let { shortMoney(it.minimumCents) }
    val bonus = if (overview.credit.bonusBps > 0) stringResource(Res.string.affiliate_bonus_hint, percent(overview.credit.bonusBps)) else null
    return when {
        !overview.canConvert && cash != null && !overview.canCashOut -> stringResource(Res.string.affiliate_need_both, cash, credit)
        !overview.canConvert -> stringResource(Res.string.affiliate_need_credit, credit)
        cash != null && !overview.canCashOut -> listOfNotNull(stringResource(Res.string.affiliate_need_cash, cash), bonus).joinToString(" ")
        else -> bonus
    }
}

// ---------- A phone's lists ----------

@Composable
private fun History(model: AffiliateViewModel) {
    val counts = listOf(model.referrals.state.collectAsStateWithLifecycle().value.count, model.earnings.state.collectAsStateWithLifecycle().value.count, model.payouts.state.collectAsStateWithLifecycle().value.count)
    val names = AffiliateList.entries.map { stringResource(it.title) }
    SettingsSection(stringResource(Res.string.affiliate_history)) {
        AffiliateList.entries.forEachIndexed { index, list ->
            row(names[index], trailing = counts[index]?.let { SettingsTrailing.ValueChevron(it.toString()) } ?: SettingsTrailing.Chevron, onClick = { model.openList(list) })
        }
    }
}
