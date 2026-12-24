package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import com.nadi2.client.data.spaces.Organization
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.MenuLine
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_credit
import com.nadi2.client.ui.resources.invite_open
import com.nadi2.client.ui.resources.limit_month
import com.nadi2.client.ui.resources.limit_name
import com.nadi2.client.ui.resources.limit_session
import com.nadi2.client.ui.resources.limit_used
import com.nadi2.client.ui.resources.limit_used_resets
import com.nadi2.client.ui.resources.limit_week
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** What the menu at the computer's avatar leads to. */
class AccountMenuActions(
    val onOpen: () -> Unit = {},
    val onCredit: () -> Unit = {},
    val onUsage: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    /** Null while there is nobody to invite. */
    val onInvite: (() -> Unit)? = null,
    /** The organizations to choose from, and the one in use. */
    val organizations: List<Organization> = emptyList(),
    val organization: Organization? = null,
    val onOrganization: (Organization) -> Unit = {},
)

/** The computer's account menu: who is signed in, what is left to use, Settings and Sign out. */
@Composable
internal fun AccountMenu(open: Boolean, account: Account, usage: UsageUiState, actions: AccountMenuActions, onDismiss: () -> Unit) = Nadi2Dropdown(open, onDismiss, minWidth = 268.dp) {
    val colors = Nadi2Theme.colors
    fun then(action: () -> Unit) = {
        onDismiss()
        action()
    }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(account.displayName, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        (account.email ?: account.server).takeIf { it != account.displayName }?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    if (actions.organizations.isNotEmpty()) MenuLine()
    for (organization in actions.organizations) {
        val current = organization.id == actions.organization?.id
        DropdownChoice(organization.name, Nadi2Icons.Building2, checked = current, unread = organization.hasUnread && !current, onClick = then { actions.onOrganization(organization) })
    }
    if (usage.hasLimits) {
        MenuLine()
        LimitRows(usage, then(actions.onCredit), then(actions.onUsage), Modifier.padding(horizontal = 2.dp))
    }
    DropdownChoice(stringResource(Res.string.settings_title), Nadi2Icons.Settings, startsGroup = true, onClick = then(actions.onSettings))
    actions.onInvite?.let { DropdownChoice(stringResource(Res.string.invite_open), Nadi2Icons.Gift, onClick = then(it)) }
    DropdownChoice(stringResource(Res.string.settings_sign_out), Nadi2Icons.LogOut, onClick = then(actions.onSignOut))
}

/** There is a balance or a linked subscription to show. */
internal val UsageUiState.hasLimits: Boolean get() = balanceUsd != null || limits.any { it.windows.isNotEmpty() }

private val periods = listOf("session", "week", "month")

/** The credit left, and one bar for each allowance of the linked subscriptions. */
@Composable
internal fun LimitRows(usage: UsageUiState, onCredit: () -> Unit, onUsage: () -> Unit, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val inset = if (desktop) Modifier.padding(horizontal = 6.dp, vertical = 5.dp) else Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    Column(modifier.fillMaxWidth().padding(vertical = if (desktop) 0.dp else 8.dp)) {
        usage.balanceUsd?.let { Limit(stringResource(Res.string.billing_credit), "$" + dollars(it), Modifier.rowButton(onCredit).then(inset)) }
        for (plan in usage.limits) for (window in plan.windows.sortedBy { periods.indexOf(it.period) }) {
            Column(Modifier.fillMaxWidth().rowButton(onUsage).semantics(mergeDescendants = true) {}.then(inset), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Limit(stringResource(Res.string.limit_name, plan.nameAmong(usage.limits), window.name()), window.left(), long = true)
                // Close to the end it turns amber.
                ShareBar((window.usedPercent / 100).toFloat(), if (desktop) 4.dp else 6.dp, Nadi2Theme.colors.border, if (window.usedPercent >= NEARLY_USED) Nadi2Theme.colors.warning else Nadi2Theme.colors.link)
            }
        }
    }
}

private const val NEARLY_USED = 80

@Composable
private fun Limit(name: String, value: String, modifier: Modifier = Modifier, long: Boolean = false) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    val style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.secondary else Nadi2Theme.type.body
    Text(name, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(value, color = Nadi2Theme.colors.mutedForeground, style = if (long && !Nadi2Theme.isDesktop) Nadi2Theme.type.caption else style, textAlign = TextAlign.End, maxLines = 1)
}

/** The subscription's name, or the connection's where another linked one has the same. */
private fun PlanLimits.nameAmong(all: List<PlanLimits>): String = if (label.isNotEmpty() && all.any { it.credentialId != credentialId && it.name == name }) label else name

@Composable
private fun PlanWindow.name(): String = stringResource(
    when (period) {
        "session" -> Res.string.limit_session
        "week" -> Res.string.limit_week
        else -> Res.string.limit_month
    },
)

/** "62% used, resets 14:00": the time today, the day within a week, or the date. */
@Composable
private fun PlanWindow.left(): String {
    val used = usedPercent.roundToInt()
    val at = resetsAt ?: return stringResource(Res.string.limit_used, used)
    return stringResource(Res.string.limit_used_resets, used, resetText(at, Clock.System.now(), chatTimeLabels()))
}

internal fun resetText(at: Instant, now: Instant, labels: ChatTimeLabels, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val local = at.toLocalDateTime(zone)
    return when {
        local.date == now.toLocalDateTime(zone).date -> labels.time(local.time)
        at - now < 7.days -> labels.weekdayShort(local.date.dayOfWeek)
        else -> labels.date(local.date, withYear = false)
    }
}
