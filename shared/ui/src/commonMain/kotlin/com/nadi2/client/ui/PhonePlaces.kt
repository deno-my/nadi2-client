package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.rail_label
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The row of a phone in its own order, which is not that of a computer's icon bar. Usage is in the Space's settings there. */
internal val PhonePlacesInOrder: List<RailItem> = listOf(
    Destination.CHATS, Destination.PAGES, Destination.BOARDS, Destination.CONNECT, Destination.ARTIFACTS, Destination.SPACE_SETTINGS,
).map { place -> RailTopItems.first { it.destination == place } }

/** Places that a phone has no screen for yet, so they are left out of its row. Once one has its screen, take it out of here. */
internal val PlacesWithoutPhoneScreen: Set<Destination> = emptySet()

/** The places in a phone's row. */
internal val PhonePlaces: List<RailItem> = PhonePlacesInOrder.filter { it.destination !in PlacesWithoutPhoneScreen }

/** Those of [PhonePlaces] that the server has, of which [pagePlaces] are about pages. */
internal fun phonePlacesOn(pagePlaces: Set<Destination>): List<RailItem> = PhonePlaces.filter { it.destination !in PagePlaces || it.destination in pagePlaces }

/**
 * A phone's row of places, at the bottom of the screen: an icon over its name, and the chosen one in a
 * pill. How wide each is, [placeWidths] says. Where the names do not fit even so, the row scrolls.
 */
@Composable
internal fun PhonePlacesRow(selected: Destination, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier, places: List<RailItem> = PhonePlaces) {
    val label = stringResource(Res.string.rail_label)
    // The room is short for "Space settings", and the name on top says whose they are.
    val names = places.map { stringResource(if (it.destination == Destination.SPACE_SETTINGS) Res.string.settings_title else it.label) }
    val measurer = rememberTextMeasurer()
    // As wide as when it is chosen, so that choosing another place moves none of them.
    val widest = nameStyle(chosen = true)
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widths = with(LocalDensity.current) {
                val own = names.map { maxOf(measurer.measure(it, widest, maxLines = 1).size.width + NAME_SIDE.roundToPx() * 2, Nadi2Layout.touchTarget.roundToPx()) }
                placeWidths(own, (maxWidth - EDGE * 2).roundToPx()).map { it.toDp() }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = EDGE).selectableGroup().semantics { contentDescription = label },
            ) {
                places.forEachIndexed { at, place ->
                    PlaceTab(place, names[at], place.destination == selected, Modifier.width(widths[at])) { onSelect(place.destination) }
                }
            }
        }
    }
}

/**
 * How wide each place of a row is that has [room]: all the same where every one fits in that, and otherwise
 * each as wide as it needs by itself ([own]), with what is left over shared out. Wider than [room] when they do not fit.
 */
internal fun placeWidths(own: List<Int>, room: Int): List<Int> {
    val equal = room / own.size
    if (own.all { it <= equal }) return own.map { equal }
    val spare = (room - own.sum()).coerceAtLeast(0) / own.size
    return own.map { it + spare }
}

private val EDGE = 6.dp

/** The least room at each side of a name. */
private val NAME_SIDE = 2.dp

@Composable
private fun nameStyle(chosen: Boolean): TextStyle = Nadi2Theme.type.footnote.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium)

@Composable
private fun PlaceTab(place: RailItem, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val ink = if (selected) colors.foreground else colors.mutedForeground
    val seen = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) seen.bringIntoView() }
    Column(
        modifier.bringIntoViewRequester(seen).selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = NAME_SIDE, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(46.dp, 28.dp).clip(CircleShape).background(if (selected) colors.accent else Color.Transparent), contentAlignment = Alignment.Center) {
            Nadi2Icon(place.icon, 20.dp, ink)
        }
        Text(name, color = ink, style = nameStyle(selected), maxLines = 1)
    }
}
