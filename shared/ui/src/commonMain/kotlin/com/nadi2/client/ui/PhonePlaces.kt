package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.models_search_clear
import com.nadi2.client.ui.resources.rail_label
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The places of the shown Space on a phone, in the order of a computer's icon bar. Its Usage is in its settings there. */
internal val PhonePlaces: List<RailItem> = RailTopItems.filter { it.destination != Destination.USAGE }

/**
 * A phone's row of places, under the Spaces' tabs: an icon over its name, and the chosen one in a
 * pill. With large text, where they do not fit, the row scrolls.
 */
@Composable
internal fun PhonePlacesRow(selected: Destination, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.rail_label)
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val least = (maxWidth - EDGE * 2) / PhonePlaces.size
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = EDGE).selectableGroup().semantics { contentDescription = label },
            ) {
                for (place in PhonePlaces) {
                    // The room is short for "Space settings", and the tabs over the row say whose they are.
                    val name = stringResource(if (place.destination == Destination.SPACE_SETTINGS) Res.string.settings_title else place.label)
                    PlaceTab(place, name, place.destination == selected, Modifier.widthIn(min = least)) { onSelect(place.destination) }
                }
            }
        }
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    }
}

private val EDGE = 6.dp

@Composable
private fun PlaceTab(place: RailItem, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val ink = if (selected) colors.foreground else colors.mutedForeground
    val seen = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) seen.bringIntoView() }
    Column(
        modifier.bringIntoViewRequester(seen).selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(46.dp, 28.dp).clip(CircleShape).background(if (selected) colors.accent else Color.Transparent), contentAlignment = Alignment.Center) {
            Nadi2Icon(place.icon, 20.dp, ink)
        }
        Text(name, color = ink, style = Nadi2Theme.type.footnote.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
    }
}

/** How much of a phone's list the search at its bottom covers. */
internal val PhoneBarHeight = 64.dp

/** The search at the bottom of a phone's place, over the end of its list. [words] say what it searches. */
@Composable
internal fun PhoneSearchBar(search: TextFieldState, words: String, modifier: Modifier = Modifier, focus: FocusRequester = remember { FocusRequester() }) {
    val colors = Nadi2Theme.colors
    val page = colors.background
    Row(
        modifier
            .fillMaxWidth()
            // Rows fade out under the bar.
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.45f to page))
            .padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Row(
            Modifier.weight(1f).height(48.dp).glass(CircleShape).padding(horizontal = Nadi2Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Search, 17.dp, colors.mutedForeground)
            PlainTextField(search, words, Nadi2Theme.type.control, Modifier.weight(1f).focusRequester(focus), placeholderColor = colors.mutedForeground)
        }
        if (search.text.isNotEmpty()) GlassButton(Nadi2Icons.X, stringResource(Res.string.models_search_clear), search::clearText, size = 48.dp, iconSize = 20.dp)
    }
}
