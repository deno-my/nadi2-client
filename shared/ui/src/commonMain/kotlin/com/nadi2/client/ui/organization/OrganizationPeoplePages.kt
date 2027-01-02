package com.nadi2.client.ui.organization

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.organizations.InvitationsSent
import com.nadi2.client.data.organizations.MemberCost
import com.nadi2.client.data.organizations.MonthlyUsage
import com.nadi2.client.data.organizations.OrganizationInvitation
import com.nadi2.client.data.organizations.OrganizationMember
import com.nadi2.client.data.organizations.OrganizationPeople
import com.nadi2.client.data.organizations.PeopleFilter
import com.nadi2.client.data.organizations.isDomain
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.compact
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.grouped
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.extra_members_cost
import com.nadi2.client.ui.resources.org_admin
import com.nadi2.client.ui.resources.org_admin_footer
import com.nadi2.client.ui.resources.org_budget
import com.nadi2.client.ui.resources.org_budget_footer
import com.nadi2.client.ui.resources.org_budget_text
import com.nadi2.client.ui.resources.org_budget_wrong
import com.nadi2.client.ui.resources.org_calls
import com.nadi2.client.ui.resources.org_calls_unpriced
import com.nadi2.client.ui.resources.org_details
import com.nadi2.client.ui.resources.org_domain
import com.nadi2.client.ui.resources.org_domain_add
import com.nadi2.client.ui.resources.org_domain_hint
import com.nadi2.client.ui.resources.org_domain_remove
import com.nadi2.client.ui.resources.org_domains
import com.nadi2.client.ui.resources.org_domains_any
import com.nadi2.client.ui.resources.org_domains_any_footer
import com.nadi2.client.ui.resources.org_domains_edit
import com.nadi2.client.ui.resources.org_domains_footer
import com.nadi2.client.ui.resources.org_estimated
import com.nadi2.client.ui.resources.org_everyone
import com.nadi2.client.ui.resources.org_filter
import com.nadi2.client.ui.resources.org_guest
import com.nadi2.client.ui.resources.org_invite
import com.nadi2.client.ui.resources.org_invite_by_hand
import com.nadi2.client.ui.resources.org_invite_cancel
import com.nadi2.client.ui.resources.org_invite_copied
import com.nadi2.client.ui.resources.org_invite_copy
import com.nadi2.client.ui.resources.org_invite_failed
import com.nadi2.client.ui.resources.org_invite_hint
import com.nadi2.client.ui.resources.org_invite_label
import com.nadi2.client.ui.resources.org_invite_people
import com.nadi2.client.ui.resources.org_invite_sent
import com.nadi2.client.ui.resources.org_invite_share
import com.nadi2.client.ui.resources.org_invite_wrong
import com.nadi2.client.ui.resources.org_invited
import com.nadi2.client.ui.resources.org_invited_until
import com.nadi2.client.ui.resources.org_make_admin
import com.nadi2.client.ui.resources.org_measured
import com.nadi2.client.ui.resources.org_member
import com.nadi2.client.ui.resources.org_monthly_budget
import com.nadi2.client.ui.resources.org_no_admin
import com.nadi2.client.ui.resources.org_no_limit
import com.nadi2.client.ui.resources.org_no_match
import com.nadi2.client.ui.resources.org_owner
import com.nadi2.client.ui.resources.org_remove
import com.nadi2.client.ui.resources.org_resets
import com.nadi2.client.ui.resources.org_save
import com.nadi2.client.ui.resources.org_search
import com.nadi2.client.ui.resources.org_tokens
import com.nadi2.client.ui.resources.org_tokens_missing
import com.nadi2.client.ui.resources.org_usage
import com.nadi2.client.ui.resources.org_usage_footer
import com.nadi2.client.ui.resources.org_used
import com.nadi2.client.ui.resources.org_used_no_limit
import com.nadi2.client.ui.resources.org_used_of
import com.nadi2.client.ui.routines.parseInstant
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

private val COST = 128.dp
private val BUDGET = 90.dp

/** What the table of members has besides their names. */
private class Columns(people: OrganizationPeople, desktop: Boolean) {
    /** Only the owner is told what each costs, and only a computer says it. */
    val cost = desktop && people.extra != null && (people.members.any { it.cost != null } || people.invitations.any { it.cost != null })
    val usage = people.members.any { it.monthlyUsage != null }
    val used = if (cost) 150.dp else 190.dp
    val bill = people.extra?.bill
}

/** The people of the organization. Whoever looks after them also invites, and sees what each has used. [onPlans] is null for whoever cannot choose the plan. */
@Composable
internal fun MembersPage(model: OrganizationSettings, state: OrganizationUi, onPlans: (() -> Unit)? = null) {
    val people = state.people.value ?: return state.people.error?.let { RetryLine(it.organizationText(), model::retry) } ?: Spinner()
    val desktop = Nadi2Theme.isDesktop
    val manages = people.changesPeopleOn(desktop)
    // Where the plan takes nobody the fields still show, with the reason.
    if (desktop && people.canManage) InviteFields(model, state, onPlans)
    else if (manages) {
        val invite = stringResource(Res.string.org_invite_people)
        SettingsSection(null) { row(invite, icon = Nadi2Icons.UserRoundPlus, trailing = SettingsTrailing.Chevron, onClick = { model.go(OrganizationPage.Invite) }) }
    }
    if (desktop) people.extra?.let { extra -> extra.bill?.let { ExtraMembersCard(it, extra.planName) } }
    val words = model.search.text.toString()
    val filter = model.filter.takeIf { it in people.filters } ?: PeopleFilter.EVERYONE
    val members = people.members(filter, words)
    val invited = if (people.canManage) people.invited(filter, words) else emptyList()
    val columns = Columns(people, desktop)
    val none = stringResource(Res.string.org_no_match)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(model.search, Modifier.weight(1f), stringResource(Res.string.org_search), onClear = { model.search.clearText() })
            if (desktop) SelectField(
                stringResource(Res.string.org_filter), people.filters.map { SelectOption(it.name, stringResource(it.label)) }, filter.name, { model.filter = PeopleFilter.valueOf(it) }, Modifier.width(150.dp),
            )
        }
        SettingsSection(null, footer = stringResource(Res.string.org_usage_footer).takeIf { columns.usage }) {
            if (desktop && (columns.usage || columns.cost) && members.isNotEmpty()) custom { Headings(columns) }
            for (person in members) custom { MemberRow(model, person, columns, manages) }
            for (invitation in invited) custom { InvitationRow(model, invitation, columns, manages) }
            if (members.isEmpty() && invited.isEmpty()) row(none)
        }
    }
    Problem(state)
    // Domains say who can join, so they too are only shown where people are.
    val edits = people.canManage && (people.extra == null || desktop)
    if (model.parts.domains && (edits || people.allowedDomains.isNotEmpty())) DomainsSection(model, people, edits)
}

private val PeopleFilter.label
    get() = when (this) {
        PeopleFilter.EVERYONE -> Res.string.org_everyone
        PeopleFilter.OWNER -> Res.string.org_owner
        PeopleFilter.ADMIN -> Res.string.org_admin
        PeopleFilter.MEMBER -> Res.string.org_member
        PeopleFilter.GUEST -> Res.string.org_guest
        PeopleFilter.INVITED -> Res.string.org_invited
    }

@Composable
private fun Headings(columns: Columns) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Quiet(stringResource(Res.string.org_member), Modifier.weight(1f))
    if (columns.cost) Quiet(stringResource(Res.string.extra_members_cost), Modifier.width(COST))
    if (columns.usage) {
        Quiet(stringResource(Res.string.org_used), Modifier.width(columns.used))
        Quiet(stringResource(Res.string.org_budget), Modifier.width(BUDGET))
    }
    Spacer(Modifier.width(28.dp))
}

@Composable
private fun OrganizationMember.tag(): String? = when {
    isOwner -> stringResource(Res.string.org_owner)
    isAdmin -> stringResource(Res.string.org_admin)
    guest -> stringResource(Res.string.org_guest)
    else -> null
}

/** There is more of [this] to see or change than its row shows. */
private fun OrganizationMember.opens(manages: Boolean): Boolean = monthlyUsage != null || manages && (manageable || roleChangeable)

/** The cell of the monthly cost. A price that is paid now stands out from the rest. */
@Composable
private fun CostCell(cost: MemberCost?, columns: Columns) = Text(
    costText(cost, columns.bill), Modifier.width(COST), color = if (cost == MemberCost.PAID) Nadi2Theme.colors.foreground else Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
)

@Composable
private fun MemberRow(model: OrganizationSettings, person: OrganizationMember, columns: Columns, manages: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    val usage = person.monthlyUsage
    val open = { model.go(OrganizationPage.Member(person.userId)) }
    val opens = person.opens(manages)
    PartsRow(onClick = open.takeIf { opens }) {
        PersonAvatar(person.label, if (desktop) 32.dp else 36.dp, picture = person.image)
        val address = person.email.takeIf { it.isNotEmpty() && it != person.label }
        if (!desktop) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Named(person.label, usage?.let { usedText(it) } ?: address, tag = person.tag())
                usage?.share?.let { Meter(it, Modifier.fillMaxWidth(), 4.dp) }
            }
            if (opens) GoOn()
            return@PartsRow
        }
        Named(person.label, address, Modifier.weight(1f), person.tag())
        if (columns.cost) CostCell(person.cost, columns)
        if (columns.usage) {
            Column(Modifier.width(columns.used), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (usage != null) Text(money(usage.usedCents), color = colors.foreground, style = Nadi2Theme.type.secondary)
                usage?.share?.let { Meter(it, Modifier.width(150.dp)) }
            }
            val budget = usage?.budgetCents
            Text(
                if (budget != null) money(budget) else if (usage != null) stringResource(Res.string.org_no_limit) else "",
                Modifier.width(BUDGET), color = if (budget != null) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.secondary,
            )
        }
        if (columns.usage || opens) MemberMenu(model, person, manages, open)
    }
}

@Composable
private fun MemberMenu(model: OrganizationSettings, person: OrganizationMember, manages: Boolean, open: () -> Unit) {
    val details = stringResource(Res.string.org_details)
    val admin = stringResource(if (person.isAdmin) Res.string.org_no_admin else Res.string.org_make_admin)
    val remove = stringResource(Res.string.org_remove)
    RowMenu(
        person.label,
        listOfNotNull(
            MenuItem(details, Nadi2Icons.ChartColumn) { open() }.takeIf { person.monthlyUsage != null },
            MenuItem(admin, Nadi2Icons.ShieldCheck) { model.setAdmin(person, !person.isAdmin) }.takeIf { manages && person.roleChangeable },
            MenuItem(remove, Nadi2Icons.Trash2, destructive = true, startsGroup = person.monthlyUsage != null || person.roleChangeable) { model.ask(OrganizationQuestion.RemoveMember(person)) }.takeIf { manages && person.manageable },
        ),
    )
}

@Composable
private fun usedText(usage: MonthlyUsage): String {
    val used = money(usage.usedCents)
    return usage.budgetCents?.let { stringResource(Res.string.org_used_of, used, money(it)) } ?: stringResource(Res.string.org_used_no_limit, used)
}

@Composable
private fun InvitationRow(model: OrganizationSettings, invitation: OrganizationInvitation, columns: Columns, manages: Boolean) = PartsRow {
    val desktop = Nadi2Theme.isDesktop
    Box(Modifier.size(if (desktop) 32.dp else 36.dp).clip(CircleShape).background(if (desktop) Nadi2Theme.colors.secondary else Nadi2Theme.colors.background), Alignment.Center) { Nadi2Icon(Nadi2Icons.Mail, 16.dp, Nadi2Theme.colors.mutedForeground) }
    val until = invitation.expiresAt?.let { dayOf(it) }
    Named(invitation.email, if (until != null) stringResource(Res.string.org_invited_until, until) else stringResource(Res.string.org_invited), Modifier.weight(1f), lines = 2)
    if (columns.cost) {
        CostCell(invitation.cost, columns)
        // Nothing is used yet; the cost stays under its heading.
        if (columns.usage) Spacer(Modifier.width(columns.used + 12.dp + BUDGET))
    }
    if (!manages) {
        if (desktop) RowMenu(invitation.email, emptyList())
        return@PartsRow
    }
    val hand = rememberHandOver()
    val link = stringResource(if (hand.shares) Res.string.org_invite_share else Res.string.org_invite_copy)
    val cancel = stringResource(Res.string.org_invite_cancel)
    val url = invitation.url
    RowMenu(
        invitation.email,
        listOfNotNull(
            url?.let { MenuItem(link, Nadi2Icons.Link) { hand(it) } },
            MenuItem(cancel, Nadi2Icons.X, destructive = true, startsGroup = url != null) { model.cancelInvitation(invitation) },
        ),
    )
}

/** Gives a link to a phone's share sheet or a computer's clipboard. */
internal class HandOver(val shares: Boolean, private val give: (String) -> Unit) {
    operator fun invoke(url: String) = give(url)
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun rememberHandOver(): HandOver {
    val actions = rememberFileActions()
    val clipboard = LocalClipboardManager.current
    val shares = !Nadi2Theme.isDesktop && actions.canShare
    return remember(actions, clipboard, shares) { HandOver(shares) { if (shares) actions.shareLink(it) else clipboard.setText(AnnotatedString(it)) } }
}

/** "5 January" of a time in this device's zone; null when it cannot be read. */
@Composable
private fun dayOf(iso: String): String? = parseInstant(iso)?.let { chatTimeLabels().date(it.toLocalDateTime(TimeZone.currentSystemDefault()).date, withYear = false) }

@Composable
internal fun InvitePage(model: OrganizationSettings, state: OrganizationUi) = InviteFields(model, state)

/** Where addresses are typed, and what became of the last ones. */
@Composable
private fun InviteFields(model: OrganizationSettings, state: OrganizationUi, onPlans: (() -> Unit)? = null) {
    val desktop = Nadi2Theme.isDesktop
    val extra = state.people.value?.extra
    val open = extra == null || extra.canManage
    var wrong by remember { mutableStateOf(false) }
    val ready = open && model.invitees.text.isNotBlank() && !state.busy
    val send = { if (ready) wrong = !model.invite() }
    val label = stringResource(Res.string.org_invite_label)
    val hint = stringResource(Res.string.org_invite_hint)
    val invite = stringResource(Res.string.org_invite)
    val keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (desktop) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Nadi2TextField(model.invitees, hint, Modifier.weight(1f), enabled = open, keyboardOptions = keyboard, label = label)
            Nadi2Button(invite, send, icon = Nadi2Icons.UserRoundPlus, enabled = ready)
        } else {
            Nadi2TextField(model.invitees, hint, singleLine = false, minHeight = 96.dp, keyboardOptions = keyboard, label = label)
            Nadi2Button(invite, send, Modifier.fillMaxWidth(), enabled = ready, busy = state.busy)
        }
        extra?.let { ExtraMembersLine(it, onPlans) }
        if (wrong) ErrorLine(stringResource(Res.string.org_invite_wrong))
        else state.invited?.let { Invited(it) }
        if (!desktop) Problem(state)
    }
}

@Composable
private fun Invited(sent: InvitationsSent) {
    val hand = rememberHandOver()
    if (sent.failed.isNotEmpty()) ErrorLine(stringResource(Res.string.org_invite_failed, sent.failed.joinToString(", ")))
    if (sent.manual.isEmpty()) {
        if (sent.failed.isEmpty()) Said(stringResource(Res.string.org_invite_sent))
        return
    }
    Said(stringResource(Res.string.org_invite_by_hand))
    val give = stringResource(if (hand.shares) Res.string.org_invite_share else Res.string.org_invite_copy)
    val copied = stringResource(Res.string.org_invite_copied)
    var last by remember(sent) { mutableStateOf<String?>(null) }
    SettingsSection(null) {
        for (one in sent.manual) row(one.email, icon = Nadi2Icons.Mail, subtitle = copied.takeIf { last == one.email && !hand.shares }, trailing = SettingsTrailing.Button(give) {
            hand(one.url)
            last = one.email
        })
    }
}

@Composable
private fun DomainsSection(model: OrganizationSettings, people: OrganizationPeople, edits: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val any = stringResource(Res.string.org_domains_any)
    val edit = stringResource(Res.string.org_domains_edit)
    val open = { model.go(OrganizationPage.Domains) }
    SettingsSection(stringResource(Res.string.org_domains), footer = stringResource(if (people.allowedDomains.isEmpty()) Res.string.org_domains_any_footer else Res.string.org_domains_footer)) {
        row(
            people.allowedDomains.joinToString(", ").ifEmpty { any }, icon = Nadi2Icons.Globe,
            trailing = when {
                !edits -> null
                desktop -> SettingsTrailing.Button(edit, open)
                else -> SettingsTrailing.Chevron
            },
            onClick = open.takeIf { edits && !desktop },
        )
    }
}

@Composable
internal fun DomainsPage(model: OrganizationSettings, state: OrganizationUi) {
    val people = state.people.value ?: return
    val domains = people.allowedDomains
    val removes = domains.map { stringResource(Res.string.org_domain_remove, it) }
    val any = stringResource(Res.string.org_domains_any)
    SettingsSection(null, footer = stringResource(if (domains.isEmpty()) Res.string.org_domains_any_footer else Res.string.org_domains_footer)) {
        if (domains.isEmpty()) row(any, icon = Nadi2Icons.Globe)
        for ((i, domain) in domains.withIndex()) row(domain, icon = Nadi2Icons.Globe, trailing = SettingsTrailing.Custom {
            Nadi2IconButton(Nadi2Icons.X, removes[i], { model.setDomain(domain, false) }, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = if (Nadi2Theme.isDesktop) 28.dp else 40.dp, square = true)
        })
    }
    val typed = model.domain.text.toString().trim()
    val ready = isDomain(typed) && !state.busy
    val add = { if (ready) model.setDomain(typed, true) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Nadi2TextField(model.domain, stringResource(Res.string.org_domain_hint), Modifier.weight(1f), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), label = stringResource(Res.string.org_domain))
        Nadi2Button(stringResource(Res.string.org_domain_add), add, enabled = ready)
    }
    Problem(state)
}

/** One person: whether they are an admin, their budget, and what they have used this month. */
@Composable
internal fun MemberPage(model: OrganizationSettings, state: OrganizationUi, person: OrganizationMember) {
    val desktop = Nadi2Theme.isDesktop
    val red = Nadi2Theme.colors.destructive
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        PersonAvatar(person.label, if (desktop) 44.dp else 56.dp, picture = person.image)
        Column {
            Text(person.email.ifEmpty { person.label }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
            person.tag()?.let { Quiet(it) }
        }
    }
    val manages = state.people.value?.changesPeopleOn(desktop) == true
    if (manages && person.roleChangeable) {
        val admin = stringResource(Res.string.org_admin)
        SettingsSection(null, footer = stringResource(Res.string.org_admin_footer)) {
            row(admin, icon = Nadi2Icons.ShieldCheck, trailing = SettingsTrailing.Switch(person.isAdmin, enabled = !state.busy) { model.setAdmin(person, it) })
        }
    }
    person.monthlyUsage?.let { UsageSections(model, person, it) }
    Problem(state)
    if (manages && person.manageable) {
        val remove = stringResource(Res.string.org_remove)
        SettingsSection(null) { row(remove, icon = Nadi2Icons.Trash2, titleColor = red, iconTint = red, onClick = { model.ask(OrganizationQuestion.RemoveMember(person)) }) }
    }
}

@Composable
private fun UsageSections(model: OrganizationSettings, person: OrganizationMember, usage: MonthlyUsage) {
    val monthly = stringResource(Res.string.org_monthly_budget)
    val limit = usage.budgetCents?.let(::money) ?: stringResource(Res.string.org_no_limit)
    val edits = usage.editable && model.parts.budgets
    SettingsSection(stringResource(Res.string.org_budget), footer = stringResource(Res.string.org_budget_footer, person.label.substringBefore(' ')).takeIf { usage.budgetCents != null }) {
        custom {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(usedText(usage), Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
                    Quiet(stringResource(Res.string.org_resets, chatTimeLabels().date(remember { nextMonth(Clock.System.now()) }, withYear = false)))
                }
                usage.share?.let { Meter(it, Modifier.fillMaxWidth()) }
            }
        }
        row(monthly, trailing = if (edits) SettingsTrailing.ValueChevron(limit) else SettingsTrailing.Value(limit), onClick = { model.ask(OrganizationQuestion.Budget(person)) }.takeIf { edits })
    }
    val calls = stringResource(Res.string.org_calls)
    val unpriced = stringResource(Res.string.org_calls_unpriced, grouped(usage.unpriced)).takeIf { usage.unpriced > 0 }
    val tokens = stringResource(Res.string.org_tokens)
    val missing = stringResource(Res.string.org_tokens_missing, grouped(usage.missingTokens)).takeIf { usage.missingTokens > 0 }
    val measured = stringResource(Res.string.org_measured)
    val estimated = stringResource(Res.string.org_estimated)
    SettingsSection(stringResource(Res.string.org_usage)) {
        row(calls, subtitle = unpriced, trailing = SettingsTrailing.Value(grouped(usage.calls)))
        row(tokens, subtitle = missing, trailing = SettingsTrailing.Value(compact(usage.tokens)))
        row(measured, trailing = SettingsTrailing.Value(money(usage.measuredUsd)))
        row(estimated, trailing = SettingsTrailing.Value(money(usage.estimatedUsd)))
    }
}

/** The first day of the month after [now], as the server counts months. */
internal fun nextMonth(now: Instant): LocalDate = now.toLocalDateTime(TimeZone.UTC).date.let { LocalDate(it.year, it.month, 1) }.plus(1, DateTimeUnit.MONTH)

@Composable
internal fun BudgetQuestion(model: OrganizationSettings, state: OrganizationUi, person: OrganizationMember) = Nadi2Dialog(model::answered) {
    val label = stringResource(Res.string.org_monthly_budget)
    var wrong by remember { mutableStateOf(false) }
    ConfirmContent(
        person.label, null, stringResource(Res.string.org_save), { wrong = !model.saveBudget(person) }, model::answered,
        busy = state.busy, error = if (wrong) stringResource(Res.string.org_budget_wrong) else state.problem?.organizationText(),
    ) {
        Spacer(Modifier.height(Nadi2Spacing.md))
        LabelledField(label, help = stringResource(Res.string.org_budget_text)) {
            Nadi2TextField(model.budget, stringResource(Res.string.org_no_limit), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = label)
        }
    }
}
