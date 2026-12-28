package com.nadi2.client.ui.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.EmailAsk
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.email_card_cc
import com.nadi2.client.ui.resources.email_card_less
import com.nadi2.client.ui.resources.email_card_more
import com.nadi2.client.ui.resources.email_card_new
import com.nadi2.client.ui.resources.email_card_to
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The start of a long email, which is all that shows until the person asks for more. */
internal fun emailStart(body: String): String = body.lineSequence().take(FIRST_LINES).joinToString("\n").take(FIRST_CHARACTERS).trimEnd()

private const val FIRST_LINES = 8
private const val FIRST_CHARACTERS = 600

/** Who an email goes to, with the addresses the bot has not written to before marked, and what it says. */
@Composable
internal fun EmailReview(email: EmailAsk) {
    val colors = Nadi2Theme.colors
    var open by rememberSaveable(email.body) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Addresses(stringResource(Res.string.email_card_to), email.to, email.new)
        Addresses(stringResource(Res.string.email_card_cc), email.cc, email.new)
    }
    HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        if (email.subject.isNotBlank()) Text(email.subject, color = colors.foreground, style = askTextStyle().copy(fontWeight = FontWeight.SemiBold))
        val start = emailStart(email.body)
        if (email.body.isNotBlank()) Text(if (open) email.body else start, color = colors.foreground, style = askTextStyle())
        if (start.length < email.body.trimEnd().length) Text(
            stringResource(if (open) Res.string.email_card_less else Res.string.email_card_more),
            Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button) { open = !open }.padding(vertical = if (Nadi2Theme.isDesktop) 2.dp else 10.dp),
            color = colors.link, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun Addresses(label: String, addresses: List<String>, new: Set<String>) {
    if (addresses.isEmpty()) return
    val colors = Nadi2Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(label, Modifier.width(with(LocalDensity.current) { 60.sp.toDp() }), color = colors.mutedForeground, style = askTextStyle())
        Column(Modifier.weight(1f)) {
            for (address in addresses) FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Text(address, color = colors.foreground, style = askTextStyle())
                if (address in new) Text(stringResource(Res.string.email_card_new), color = colors.mutedForeground, style = askTextStyle())
            }
        }
    }
}
