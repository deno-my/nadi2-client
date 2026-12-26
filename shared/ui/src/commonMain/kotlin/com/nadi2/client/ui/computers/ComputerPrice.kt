package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computers.ComputerPromo
import com.nadi2.client.data.computers.HourPrice
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.creditMoney
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.cloud_price
import com.nadi2.client.ui.resources.cloud_price_promo
import com.nadi2.client.ui.resources.cloud_price_said
import com.nadi2.client.ui.resources.cloud_price_was_said
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** "$0.20 / h", and during a promotion the usual price crossed out beside it, or above it on a phone. A screen reader says which is which. */
@Composable
internal fun ComputerPrice(price: HourPrice) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.secondary.copy(fontFeatureSettings = "tnum")
    val now = creditMoney(price.now, signed = false)
    val usual = price.usual?.let { creditMoney(it, signed = false) }
    val said = if (usual == null) stringResource(Res.string.cloud_price_said, now) else stringResource(Res.string.cloud_price_was_said, usual, now)
    val prices = @Composable {
        if (usual != null) Text(stringResource(Res.string.cloud_price, usual), color = colors.mutedForeground, style = style.copy(textDecoration = TextDecoration.LineThrough), maxLines = 1)
        Text(
            stringResource(Res.string.cloud_price, now), color = if (usual != null) colors.link else colors.mutedForeground,
            style = if (usual != null) style.copy(fontWeight = FontWeight.Medium) else style, maxLines = 1,
        )
    }
    // As text, not as a description, which would take the place of the row's own name.
    val spoken = Modifier.clearAndSetSemantics { text = AnnotatedString(said) }
    // On a phone, and with large text, two prices beside each other leave the size no room.
    if (!Nadi2Theme.isDesktop || LocalDensity.current.fontScale > LARGE_TEXT) Column(spoken, horizontalAlignment = Alignment.End) { prices() }
    else Row(spoken, horizontalArrangement = Arrangement.spacedBy(6.dp)) { prices() }
}

private const val LARGE_TEXT = 1.2f

/** How much the promotion takes off and its last day. */
@Composable
internal fun ComputerPromoLine(promo: ComputerPromo) {
    // The date stays whole where the line breaks.
    val lastDay = chatTimeLabels().date(promo.lastDay, withYear = true).replace(' ', '\u00A0')
    Text(stringResource(Res.string.cloud_price_promo, promo.percentOff, lastDay), color = Nadi2Theme.colors.link, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
}
