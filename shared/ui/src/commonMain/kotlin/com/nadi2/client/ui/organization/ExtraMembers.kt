package com.nadi2.client.ui.organization

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.organizations.ExtraMembers
import com.nadi2.client.data.organizations.ExtraMembersBill
import com.nadi2.client.data.organizations.MemberCost
import com.nadi2.client.data.organizations.MembersBlocked
import com.nadi2.client.data.organizations.OrganizationMember
import com.nadi2.client.data.organizations.OrganizationPeople
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.extra_members_a_month
import com.nadi2.client.ui.resources.extra_members_after_joining
import com.nadi2.client.ui.resources.extra_members_after_removal
import com.nadi2.client.ui.resources.extra_members_after_removal_value
import com.nadi2.client.ui.resources.extra_members_blocked_apple
import com.nadi2.client.ui.resources.extra_members_blocked_google
import com.nadi2.client.ui.resources.extra_members_blocked_plan
import com.nadi2.client.ui.resources.extra_members_blocked_store
import com.nadi2.client.ui.resources.extra_members_count
import com.nadi2.client.ui.resources.extra_members_free
import com.nadi2.client.ui.resources.extra_members_if_all_join
import com.nadi2.client.ui.resources.extra_members_if_both_join
import com.nadi2.client.ui.resources.extra_members_if_they_join
import com.nadi2.client.ui.resources.extra_members_included
import com.nadi2.client.ui.resources.extra_members_invite_charge
import com.nadi2.client.ui.resources.extra_members_invite_text
import com.nadi2.client.ui.resources.extra_members_invite_title
import com.nadi2.client.ui.resources.extra_members_now
import com.nadi2.client.ui.resources.extra_members_price
import com.nadi2.client.ui.resources.extra_members_same_bill
import com.nadi2.client.ui.resources.extra_members_same_bill_plan
import com.nadi2.client.ui.resources.extra_members_see_plans
import com.nadi2.client.ui.resources.extra_members_send
import com.nadi2.client.ui.resources.extra_members_unused_days
import com.nadi2.client.ui.resources.org_remove_confirm
import com.nadi2.client.ui.resources.org_remove_text
import com.nadi2.client.ui.resources.org_remove_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The person changes who is in the organization here. Phones and tablets only show the extra members of a plan. */
internal fun OrganizationPeople.changesPeopleOn(desktop: Boolean): Boolean = changesPeople && (extra == null || desktop)

/** An amount of [currency] as the server sends it: "$5.00", or "5.00 MYR" in any other. */
internal fun amount(cents: Long, currency: String): String = if (currency == "usd") money(cents) else "${money(cents).removePrefix("$")} ${currency.uppercase()}"

/** The price of one extra member, without the cents when there are none: "$5". */
private val ExtraMembersBill.price: String get() = amount(priceCents, currency).let { if (priceCents % 100 == 0L) it.replaceFirst(".00", "") else it }

@Composable
private fun aMonth(cents: Long, bill: ExtraMembersBill) = stringResource(Res.string.extra_members_a_month, amount(cents, bill.currency))

/** What someone adds to the bill; nothing where the server did not say. */
@Composable
internal fun costText(cost: MemberCost?, bill: ExtraMembersBill?): String = when (cost) {
    MemberCost.INCLUDED -> stringResource(Res.string.extra_members_included)
    MemberCost.FREE -> stringResource(Res.string.extra_members_free)
    MemberCost.PAID -> bill?.let { amount(it.priceCents, it.currency) }.orEmpty()
    MemberCost.AFTER_JOINING -> bill?.let { stringResource(Res.string.extra_members_after_joining, amount(it.priceCents, it.currency)) }.orEmpty()
    null -> ""
}

/** Under the addresses: what each costs, or why nobody can be invited. [onPlans] is null for whoever cannot choose the plan. */
@Composable
internal fun ExtraMembersLine(extra: ExtraMembers, onPlans: (() -> Unit)?) {
    val bill = extra.bill
    val said = when (extra.blocked) {
        MembersBlocked.APPLE -> stringResource(Res.string.extra_members_blocked_apple)
        MembersBlocked.GOOGLE -> stringResource(Res.string.extra_members_blocked_google)
        MembersBlocked.STORE -> stringResource(Res.string.extra_members_blocked_store)
        MembersBlocked.PLAN -> stringResource(Res.string.extra_members_blocked_plan)
        null -> if (bill != null) stringResource(Res.string.extra_members_price, bill.price) else return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Quiet(said)
        if (extra.blocked == MembersBlocked.PLAN && onPlans != null) Text(
            stringResource(Res.string.extra_members_see_plans), Modifier.clip(RoundedCornerShape(3.dp)).clickable(role = Role.Button, onClick = onPlans),
            color = Nadi2Theme.colors.link, style = Nadi2Theme.type.caption,
        )
    }
}

/** How many extra members there are, and what they add to the bill. */
@Composable
internal fun ExtraMembersCard(bill: ExtraMembersBill, planName: String?) {
    val count = pluralStringResource(Res.plurals.extra_members_count, bill.count, bill.count)
    val where = if (planName != null) stringResource(Res.string.extra_members_same_bill, planName) else stringResource(Res.string.extra_members_same_bill_plan)
    val total = aMonth(bill.totalCents, bill)
    SettingsSection(null) {
        custom {
            PartsRow(Modifier.semantics(mergeDescendants = true) {}) {
                Named(count, where, Modifier.weight(1f))
                Text(total, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
            }
        }
    }
}

/** Asks before [asked] is sent, with what the bill becomes once everyone has joined. */
@Composable
internal fun InviteQuestion(model: OrganizationSettings, state: OrganizationUi, asked: OrganizationQuestion.Invite) = Nadi2Dialog(model::answered) {
    val people = asked.emails.size
    val bill = asked.bill
    ConfirmContent(
        pluralStringResource(Res.plurals.extra_members_invite_title, people, people), stringResource(Res.string.extra_members_invite_text),
        pluralStringResource(Res.plurals.extra_members_send, people), { model.send(asked.emails) }, model::answered, busy = state.busy, error = state.problem?.organizationText(state),
    ) {
        Amounts {
            Amount(pluralStringResource(Res.plurals.extra_members_now, bill.count, bill.count), aMonth(bill.totalCents, bill))
            bill.ifAccepted?.let { after ->
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
                Amount(
                    when (people) {
                        1 -> pluralStringResource(Res.plurals.extra_members_if_they_join, after.count, after.count)
                        2 -> stringResource(Res.string.extra_members_if_both_join, after.count)
                        else -> stringResource(Res.string.extra_members_if_all_join, people, after.count)
                    },
                    aMonth(after.totalCents, bill), strong = true,
                )
            }
        }
        Small(stringResource(Res.string.extra_members_invite_charge, bill.price))
    }
}

/** Asks before [person] is removed. Only someone who is paid for changes the bill. */
@Composable
internal fun RemoveQuestion(model: OrganizationSettings, state: OrganizationUi, person: OrganizationMember) = Nadi2Dialog(model::answered) {
    val bill = state.people.value?.extra?.bill?.takeIf { person.cost == MemberCost.PAID }
    ConfirmContent(
        stringResource(Res.string.org_remove_title, person.label), stringResource(Res.string.org_remove_text), stringResource(Res.string.org_remove_confirm),
        { model.removeMember(person) }, model::answered, destructive = true, busy = state.busy, error = state.problem?.organizationText(state),
    ) {
        if (bill == null) return@ConfirmContent
        val after = bill.afterRemoval
        Amounts { Amount(stringResource(Res.string.extra_members_after_removal), stringResource(Res.string.extra_members_after_removal_value, after.count, amount(after.totalCents, bill.currency)), strong = true) }
        Small(stringResource(Res.string.extra_members_unused_days))
    }
}

@Composable
private fun Amounts(content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(Nadi2Spacing.md))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Nadi2Theme.colors.muted).padding(horizontal = 12.dp), content = content)
}

@Composable
private fun Amount(label: String, amount: String, strong: Boolean = false) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg), verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
    Text(amount, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal))
}

@Composable
private fun Small(text: String) {
    Spacer(Modifier.height(Nadi2Spacing.md))
    Text(text, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}
