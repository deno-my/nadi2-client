package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.billing.TEAM_COMPUTER
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.credit_live
import com.nadi2.client.ui.resources.credit_now
import com.nadi2.client.ui.resources.credit_other
import com.nadi2.client.ui.resources.credit_row_computer
import com.nadi2.client.ui.resources.credit_row_computer_live
import com.nadi2.client.ui.resources.credit_row_computer_short
import com.nadi2.client.ui.resources.credit_row_expired
import com.nadi2.client.ui.resources.credit_row_forfeited
import com.nadi2.client.ui.resources.credit_row_free
import com.nadi2.client.ui.resources.credit_row_model
import com.nadi2.client.ui.resources.credit_row_monthly
import com.nadi2.client.ui.resources.credit_row_refund
import com.nadi2.client.ui.resources.credit_row_top_up
import com.nadi2.client.ui.resources.credit_row_voice
import com.nadi2.client.ui.resources.credit_row_welcome
import com.nadi2.client.ui.resources.credit_team_computer
import com.nadi2.client.ui.resources.usage_call_count
import com.nadi2.client.ui.resources.usage_deleted_bot
import com.nadi2.client.ui.resources.usage_unlisted_model
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** "−$1.42", "+$20.00", or "$18.40" when not [signed]. Less than a cent reads "<$0.01", so it is not mistaken for nothing. */
internal fun creditMoney(micros: Long, signed: Boolean = true): String {
    val size = abs(micros)
    val text = "$" + dollars(size / 1_000_000.0)
    return when {
        size in 1..<10_000 -> "<$0.01"
        micros < 0 -> "−$text"
        signed && micros > 0 -> "+$text"
        else -> text
    }
}

/** The model as the picker names it, which the credit has only the id of. */
private fun ModelCatalog?.creditModel(id: String): String =
    this?.models?.run { firstOrNull { it.credit && it.id == id } ?: firstOrNull { it.id == id } }?.name ?: id.substringAfterLast('/')

@Composable
internal fun CreditRow.title(catalog: ModelCatalog?): String {
    val amount = creditMoney(abs(amountMicros), signed = false)
    return when (kind) {
        "model" -> stringResource(Res.string.credit_row_model, model?.let(catalog::creditModel) ?: stringResource(Res.string.usage_unlisted_model))
        "computer" -> computerTitle()
        "voice" -> stringResource(Res.string.credit_row_voice, minutes ?: 0)
        "topup" -> stringResource(Res.string.credit_row_top_up, amount)
        "refund" -> stringResource(Res.string.credit_row_refund, amount)
        "forfeit" -> stringResource(if (expired) Res.string.credit_row_expired else Res.string.credit_row_forfeited, amount)
        "grant" -> expiresAt.let { until ->
            if (until == null) stringResource(Res.string.credit_row_free, amount)
            else stringResource(if (welcomeCreditExpiresAt != null) Res.string.credit_row_welcome else Res.string.credit_row_monthly, amount, until.shortDay())
        }
        else -> stringResource(Res.string.credit_other)
    }
}

/** The computer's size, the time it ran and for how long, as far as the server says. */
@Composable
private fun CreditRow.computerTitle(): String {
    val size = size.orEmpty().uppercase()
    val minutes = minutes ?: 0
    val from = startedAt?.clock()
    val to = endedAt?.clock()
    return when {
        live && from != null -> stringResource(Res.string.credit_row_computer_live, size, from, minutes)
        from != null && to != null -> stringResource(Res.string.credit_row_computer, size, from, to, minutes)
        else -> stringResource(Res.string.credit_row_computer_short, size, minutes)
    }
}

/** "09:12". */
@Composable
internal fun Instant.clock(): String = chatTimeLabels().time(toLocalDateTime(TimeZone.currentSystemDefault()).time)

/** What a call cost, to the cent, or to four decimals under a cent: "$1.25", "$0.0003", "<$0.0001". */
internal fun callCost(micros: Long): String {
    val size = abs(micros)
    return when {
        // From $0.00995 four decimals would round up to "$0.0100", so it is "$0.01".
        size == 0L || size >= 9_950 -> "$" + dollars(size / 1_000_000.0)
        size < 50 -> "<$0.0001"
        else -> "$0." + ((size + 50) / 100).toString().padStart(4, '0')
    }
}

/** The row can be opened: model use has its calls, and the computer the bots share who started it. */
internal val CreditRow.opens: Boolean get() = kind == "model" && !live || teamComputer

@Composable
internal fun CreditRow.callCount(): String? = if (kind == "model") pluralStringResource(Res.plurals.usage_call_count, calls, calls) else null

/** Whose change it is: a bot, the computer the bots share, or nobody's. */
@Composable
internal fun CreditRow.owner(): String? = when {
    teamComputer -> stringResource(Res.string.credit_team_computer)
    else -> botName ?: if (botId != null) stringResource(Res.string.usage_deleted_bot) else null
}

@Composable
internal fun creditBotName(botId: String?, botName: String?): String = when {
    botId == TEAM_COMPUTER -> stringResource(Res.string.credit_team_computer)
    botName != null -> botName
    else -> stringResource(if (botId != null) Res.string.usage_deleted_bot else Res.string.credit_other)
}

/** "16 Jan". */
@Composable
internal fun Instant.shortDay(): String = chatTimeLabels().date(toLocalDateTime(TimeZone.currentSystemDefault()).date, withYear = false)

/** "16 Jan 09:12". */
@Composable
internal fun Instant.dayAndTime(): String = toLocalDateTime(TimeZone.currentSystemDefault()).let { "${chatTimeLabels().date(it.date, withYear = false)} ${chatTimeLabels().time(it.time)}" }

@Composable
internal fun CreditRow.whenText(): String = if (live) stringResource(Res.string.credit_now) else at.dayAndTime()

/** Credit that came in is green. */
@Composable
internal fun creditInk(micros: Long): Color = if (micros > 0) Nadi2Theme.colors.success else Nadi2Theme.colors.foreground

/** A phone's row for a change of the credit. With [balance], what was left after it stands under the amount. */
internal fun SettingsSectionScope.creditRow(row: CreditRow, catalog: ModelCatalog?, balance: Long? = null, withBalance: Boolean = false, onClick: (() -> Unit)? = null, under: (@Composable () -> Unit)? = null) = custom {
    val colors = Nadi2Theme.colors
    val title = row.title(catalog)
    val whenText = if (withBalance && !row.live) row.at.shortDay() else row.whenText()
    Column {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.rowButton(onClick) else Modifier.semantics(mergeDescendants = true) {})
                .heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (withBalance) listOfNotNull(title, row.callCount()).joinToString(", ") else title, color = colors.foreground, style = Nadi2Theme.type.control)
                Text(listOfNotNull(whenText, row.owner(), row.callCount().takeUnless { withBalance }).joinToString(", "), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(creditMoney(row.amountMicros), color = creditInk(row.amountMicros), style = if (withBalance) Nadi2Theme.type.control else Nadi2Theme.type.secondary)
                if (balance != null) Text(creditMoney(balance, signed = false), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
        under?.invoke()
    }
}

/** Holds the longest day and time, as "28 Dec 10:44 AM". */
internal val WhenWidth = 120.dp

/** A cell of a computer's table. */
@Composable
internal fun RowScope.Cell(text: String, weight: Float? = null, width: Dp? = null, end: Boolean = false, ink: Color = Nadi2Theme.colors.foreground, strong: Boolean = false) = Text(
    text,
    if (weight != null) Modifier.weight(weight) else if (width != null) Modifier.width(width) else Modifier,
    color = ink,
    style = Nadi2Theme.type.secondary.copy(fontWeight = if (strong) FontWeight.Medium else FontWeight.Normal),
    textAlign = if (end) TextAlign.End else TextAlign.Start,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
internal fun TableRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 35.dp).padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    content = content,
)

/** "Live", on something still running. */
@Composable
internal fun LiveMark() = Text(
    stringResource(Res.string.credit_live),
    Modifier.clip(RoundedCornerShape(5.dp)).background(Nadi2Theme.colors.success.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
    color = Nadi2Theme.colors.success,
    style = sized(12, 17).copy(fontWeight = FontWeight.Medium),
)

/** A value at the end of a row with the row's own ink. */
internal fun amount(text: String, ink: Color? = null): SettingsTrailing = SettingsTrailing.Custom { Text(text, color = ink ?: Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary) }
