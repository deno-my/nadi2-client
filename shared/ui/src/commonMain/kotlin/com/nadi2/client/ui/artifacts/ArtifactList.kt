package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactDates
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.data.artifacts.ArtifactsState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.chat.PickMark
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifacts_all_bots
import com.nadi2.client.ui.resources.artifacts_all_files
import com.nadi2.client.ui.resources.artifacts_all_time
import com.nadi2.client.ui.resources.artifacts_clear_filters
import com.nadi2.client.ui.resources.artifacts_empty_in
import com.nadi2.client.ui.resources.artifacts_empty_text
import com.nadi2.client.ui.resources.artifacts_empty_title
import com.nadi2.client.ui.resources.artifacts_made_by_bots
import com.nadi2.client.ui.resources.artifacts_no_match
import com.nadi2.client.ui.resources.artifacts_no_match_query
import com.nadi2.client.ui.resources.artifacts_no_match_title
import com.nadi2.client.ui.resources.artifacts_this_month
import com.nadi2.client.ui.resources.artifacts_this_week
import com.nadi2.client.ui.resources.artifacts_today
import com.nadi2.client.ui.resources.files_select_read_only
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Reads the list as it opens and when the app comes back to the front. */
@Composable
internal fun ReadsOnOpen(viewModel: ArtifactsViewModel) {
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
}

private val DATE_WORDS: Map<ArtifactDates, StringResource> = mapOf(
    ArtifactDates.ALL to Res.string.artifacts_all_time,
    ArtifactDates.TODAY to Res.string.artifacts_today,
    ArtifactDates.WEEK to Res.string.artifacts_this_week,
    ArtifactDates.MONTH to Res.string.artifacts_this_month,
)

/**
 * The filter menus: the bot (only with more than one bot, and not when the list is one bot's),
 * the dates, and all files or only those bots made.
 */
@Composable
internal fun ArtifactFiltersRow(
    filters: ArtifactFilters,
    bots: ArtifactBots,
    /** The list is one bot's, from its profile: no bot menu. */
    fixedBot: Boolean,
    onFilter: (ArtifactFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier.then(if (desktop) Modifier else Modifier.horizontalScroll(rememberScrollState())),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!fixedBot && bots.rows.size > 1) {
            val all = stringResource(Res.string.artifacts_all_bots)
            FilterMenu(
                bots[filters.botId]?.name ?: all,
                listOf(all to (filters.botId == null)) + bots.rows.map { it.name to (it.id == filters.botId) },
            ) { index -> onFilter(filters.copy(botId = if (index == 0) null else bots.rows[index - 1].id)) }
        }
        val dates = ArtifactDates.entries
        val dateWords = dates.map { stringResource(DATE_WORDS.getValue(it)) }
        FilterMenu(dateWords[dates.indexOf(filters.dates)], dates.mapIndexed { i, d -> dateWords[i] to (d == filters.dates) }) { onFilter(filters.copy(dates = dates[it])) }
        val allFiles = stringResource(Res.string.artifacts_all_files)
        val byBots = stringResource(Res.string.artifacts_made_by_bots)
        FilterMenu(if (filters.madeByBots) byBots else allFiles, listOf(allFiles to !filters.madeByBots, byBots to filters.madeByBots)) { onFilter(filters.copy(madeByBots = it == 1)) }
    }
}

/** A filter's button with what it is set to, and its menu of [choices] (words, and whether it is the one on). */
@Composable
private fun FilterMenu(label: String, choices: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var open by remember { mutableStateOf(false) }
    Box {
        val shape = RoundedCornerShape(if (desktop) 6.dp else 16.dp)
        Row(
            Modifier
                .clip(shape)
                .then(if (desktop) Modifier.background(colors.dialog).border(1.dp, colors.input, shape) else Modifier.background(colors.card))
                .clickable(role = Role.DropdownList) { open = true }
                .height(if (desktop) 26.dp else 32.dp)
                .padding(horizontal = if (desktop) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (desktop) 4.dp else 6.dp),
        ) {
            Text(label, color = colors.foreground, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.controlSmall, maxLines = 1)
            Nadi2Icon(Nadi2Icons.ChevronDown, if (desktop) 11.dp else 12.dp, colors.mutedForeground)
        }
        if (open) CoversNativeViews()
        Nadi2Dropdown(open, onDismiss = { open = false }) {
            choices.forEachIndexed { index, (words, on) ->
                DropdownChoice(words, checked = on, picks = true) {
                    open = false
                    onPick(index)
                }
            }
        }
    }
}

/** What a file row shows of its bot: the avatar and the name; nothing for a file a person uploaded. */
@Composable
private fun BotLine(bot: ChatRow?, time: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 5.dp else 6.dp)) {
        if (bot != null) {
            BotAvatar(bot.color, bot.id, if (desktop) 14.dp else 16.dp)
            Text(bot.name, color = colors.faintForeground, style = if (desktop) Nadi2Theme.type.footnote else Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(time, color = colors.faintForeground, style = if (desktop) Nadi2Theme.type.footnote else Nadi2Theme.type.caption, maxLines = 1)
    }
}

/**
 * One file: its kind's icon, its name with `v3` when it has more versions, its type (`MD`), what
 * it is, and which bot made it when.
 */
@Composable
internal fun ArtifactRow(
    artifact: Artifact,
    bot: ChatRow?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether it is one of the files selected; null while none are being selected. */
    picked: Boolean? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type
    val badge = typeBadge(artifact.mimeType, artifact.name)
    val time = rowTime(artifact.createdAt)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (desktop) {
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (selected) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent).hoverable(interaction)
                } else {
                    Modifier
                },
            )
            .pressedOrPicked(artifact, selected, picked, interaction, onClick)
            .padding(horizontal = if (desktop) 10.dp else Nadi2Spacing.lg, vertical = if (desktop) 9.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 14.dp),
    ) {
        if (picked != null) PickMark(picked, Modifier.align(Alignment.CenterVertically).alpha(if (artifact.canRemove) 1f else 0.35f))
        KindTile(artifact.kind.icon(), if (desktop) 32.dp else 38.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // The name takes all the room the badges leave, with the version right after it.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        artifact.name, Modifier.weight(1f, fill = false),
                        color = colors.foreground,
                        style = if (desktop) type.control.copy(fontWeight = FontWeight.Medium) else type.body,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (artifact.versionCount > 1) SmallBadge("v${artifact.version}")
                }
                if (desktop) SmallBadge(badge)
            }
            artifact.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = colors.mutedForeground, style = if (desktop) type.caption else type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = if (desktop) 3.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BotLine(bot, time) }
                if (!desktop) SmallBadge(badge)
            }
        }
    }
}

/** Opens the file, or selects it while files are being selected. One that can only be read cannot be selected. */
@Composable
private fun Modifier.pressedOrPicked(artifact: Artifact, selected: Boolean, picked: Boolean?, interaction: MutableInteractionSource, onClick: () -> Unit): Modifier {
    if (picked == null) return semantics { this.selected = selected }.clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    val said = if (artifact.canRemove) artifact.name else stringResource(Res.string.files_select_read_only, artifact.name)
    return semantics { contentDescription = said }.toggleable(picked && artifact.canRemove, interaction, indication = null, enabled = artifact.canRemove, role = Role.Checkbox) { onClick() }
}

/** One file as a card, for the card view on a computer. */
@Composable
internal fun ArtifactCard(artifact: Artifact, bot: ChatRow?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, picked: Boolean? = null) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) colors.sidebarAccent else colors.dialog)
            .border(1.dp, colors.cardOutline, shape)
            .pressedOrPicked(artifact, selected, picked, remember { MutableInteractionSource() }, onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindTile(artifact.kind.icon(), 28.dp)
            Spacer(Modifier.weight(1f))
            if (picked != null) PickMark(picked, Modifier.padding(end = 6.dp).alpha(if (artifact.canRemove) 1f else 0.35f))
            SmallBadge(typeBadge(artifact.mimeType, artifact.name))
        }
        Text(artifact.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (artifact.versionCount > 1) SmallBadge("v${artifact.version}")
        BotLine(bot, rowTime(artifact.createdAt))
    }
}

/**
 * The list with nothing in it: "No artifacts yet", or with filters on "No matching artifacts" and
 * Clear filters. Null when there is something to show or the server has not answered.
 */
@Composable
internal fun EmptyArtifacts(state: ArtifactsState, onClear: () -> Unit, modifier: Modifier = Modifier) {
    if (!state.ready || state.loading || state.shown.isNotEmpty() || state.error != null) return
    val compact = Nadi2Theme.isDesktop
    if (!state.filters.any) {
        EmptyState(
            spaceWords(Res.string.artifacts_empty_title, Res.string.artifacts_empty_in),
            stringResource(Res.string.artifacts_empty_text),
            modifier,
            icon = Nadi2Icons.Layers,
            compact = compact,
        )
    } else {
        val query = state.filters.query.trim()
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            EmptyState(
                stringResource(Res.string.artifacts_no_match_title),
                if (query.isEmpty()) stringResource(Res.string.artifacts_no_match) else stringResource(Res.string.artifacts_no_match_query, query),
                icon = Nadi2Icons.SearchX,
                compact = compact,
            )
            Nadi2Button(
                stringResource(Res.string.artifacts_clear_filters), onClear, Modifier.padding(top = if (compact) 14.dp else 18.dp),
                variant = ButtonVariant.SECONDARY, size = if (compact) ButtonSize.SMALL else ButtonSize.DEFAULT,
            )
        }
    }
}

/** Loads the next page when the end of the list shows. */
@Composable
internal fun LoadsMoreAtEnd(atEnd: Boolean, state: ArtifactsState, viewModel: ArtifactsViewModel) {
    LaunchedEffect(atEnd, state.more, state.loading) {
        if (atEnd && state.more && !state.loading) viewModel.loadMore()
    }
}
