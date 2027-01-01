package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.ArtifactsTabs
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.pages.SharedPagePane
import com.nadi2.client.ui.pages.SharedPagesList
import com.nadi2.client.ui.pages.SharedPagesModel
import com.nadi2.client.ui.pages.sharedPages
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_copy
import com.nadi2.client.ui.resources.artifact_delete
import com.nadi2.client.ui.resources.artifact_download
import com.nadi2.client.ui.resources.artifact_hide_list
import com.nadi2.client.ui.resources.artifact_latest
import com.nadi2.client.ui.resources.artifact_more
import com.nadi2.client.ui.resources.artifact_open_bot
import com.nadi2.client.ui.resources.artifact_share
import com.nadi2.client.ui.resources.artifact_show_list
import com.nadi2.client.ui.resources.artifact_version_when
import com.nadi2.client.ui.resources.artifact_versions
import com.nadi2.client.ui.resources.artifacts_load_failed
import com.nadi2.client.ui.resources.artifacts_search
import com.nadi2.client.ui.resources.artifacts_search_in
import com.nadi2.client.ui.resources.artifacts_show_cards
import com.nadi2.client.ui.resources.artifacts_show_list
import com.nadi2.client.ui.resources.files_select
import com.nadi2.client.ui.resources.files_select_cancel
import com.nadi2.client.ui.resources.files_selected
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.stringResource

/** The width of the computer's list beside the preview. */
private val ListWidth = 320.dp

/**
 * The computer's Artifacts page, in the panel beside the icon bar: the list on the left (title,
 * search, filters, the card or list toggle, the files) and the open file's preview on the right.
 * The first file opens as the page does.
 */
@Composable
fun ArtifactsPage(
    viewModel: ArtifactsViewModel,
    bots: ArtifactBots,
    onOpenBot: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** The server deletes several files at once. */
    canDeleteMany: Boolean = false,
) {
    // A computer has those in a place of their own.
    val shared = sharedPages().takeUnless { Nadi2Theme.isDesktop }
    if (shared?.chosen == true) return SharedArtifactsPage(shared, modifier)
    ReadsOnOpen(viewModel)
    val colors = Nadi2Theme.colors
    val state by viewModel.state.collectAsState()
    val openId by viewModel.open.collectAsState()
    var listShown by remember { mutableStateOf(true) }
    var cards by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val search = rememberSearchSync(viewModel)
    val picking = remember(viewModel) { FilePicking() }
    val picks = picking.takeIf { it.on }
    // The first file shown opens, and again when a filter or Delete takes the open one away. This is
    // read from the view model itself: a new one (the Space became known) is drawn for a moment with
    // the list of the one before, and the same list coming again would not open anything.
    LaunchedEffect(viewModel) {
        combine(viewModel.state, viewModel.open) { files, id -> files.shown to id }.collect { (shown, id) ->
            if (shown.none { it.id == id }) viewModel.open(shown.firstOrNull()?.id)
        }
    }
    val open = state.loaded.firstOrNull { it.id == openId }
    val nothingYet = state.ready && state.loaded.isEmpty() && !state.filters.any && state.error == null
    val clear = {
        search.clearText()
        viewModel.filter(ArtifactFilters())
    }
    Row(modifier.fillMaxSize()) {
        if (listShown || open == null) {
            Column(Modifier.width(ListWidth).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (picks == null) stringResource(Res.string.rail_artifacts) else stringResource(Res.string.files_selected, picks.among(state.shown).size),
                        Modifier.weight(1f).semantics { heading() },
                        color = colors.foreground,
                        style = Nadi2Theme.type.title,
                        maxLines = 1,
                    )
                    // As high as the title, so that nothing moves as it comes.
                    if (canDeleteMany && (picks != null || state.shown.any { it.canRemove })) Box(Modifier.height(24.dp).wrapContentHeight(unbounded = true)) {
                        Nadi2Button(
                            stringResource(if (picks == null) Res.string.files_select else Res.string.files_select_cancel), { if (picks == null) picking.start() else picking.end() },
                            variant = ButtonVariant.GHOST, size = ButtonSize.SMALL,
                        )
                    }
                }
                if (shared != null) ArtifactsTabs(shared, Modifier.padding(horizontal = Nadi2Spacing.md).padding(bottom = 10.dp))
                if (!nothingYet) {
                    SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.md), placeholder = spaceWords(Res.string.artifacts_search, Res.string.artifacts_search_in), onClear = { search.clearText() })
                    Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ArtifactFiltersRow(state.filters, bots, fixedBot = false, onFilter = viewModel::filter, Modifier.weight(1f))
                        Nadi2IconButton(
                            if (cards) Nadi2Icons.ListView else Nadi2Icons.LayoutGrid,
                            stringResource(if (cards) Res.string.artifacts_show_list else Res.string.artifacts_show_cards),
                            { cards = !cards },
                            tint = colors.mutedForeground, iconSize = 15.dp, square = true,
                        )
                    }
                    if (picks != null) FilePickBar(viewModel, picks, state.shown)
                    when {
                        state.error != null -> RetryLine(stringResource(Res.string.artifacts_load_failed), viewModel::refresh)
                        !state.ready -> Spinner()
                        cards -> CardGrid(viewModel, state.shown, bots, openId, picks)
                        else -> RowList(viewModel, state.shown, bots, openId, picks)
                    }
                }
            }
            Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(colors.paneDivider))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (open != null) {
                key(open.id) {
                    ArtifactPreview(viewModel, open, bots, listShown, { listShown = !listShown }, onOpenBot, onNotice = { notice = it })
                }
            } else {
                EmptyArtifacts(state, onClear = clear, Modifier.align(Alignment.Center))
            }
            ArtifactNotice(notice, { notice = null }, Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp))
            ArtifactNotice(state.noticeText(), viewModel::dismissNotice, Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp))
        }
    }
}

/** The pages others shared with the person, in the same places. */
@Composable
private fun SharedArtifactsPage(shared: SharedPagesModel, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    Row(modifier.fillMaxSize()) {
        Column(Modifier.width(ListWidth).fillMaxHeight()) {
            Text(
                stringResource(Res.string.rail_artifacts), Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md).semantics { heading() },
                color = colors.foreground, style = Nadi2Theme.type.title, maxLines = 1,
            )
            ArtifactsTabs(shared, Modifier.padding(horizontal = Nadi2Spacing.md).padding(bottom = 10.dp))
            SharedPagesList(shared)
        }
        Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(colors.paneDivider))
        SharedPagePane(shared, Modifier.weight(1f).fillMaxHeight())
    }
}

/** The search field's words, which narrow the list as they are typed. */
@Composable
internal fun rememberSearchSync(viewModel: ArtifactsViewModel): TextFieldState {
    val resets by viewModel.resets.collectAsState()
    // showBot empties the query, maybe before the list has heard.
    val search = remember(viewModel, resets) { TextFieldState(if (resets == 0) viewModel.state.value.filters.query else "") }
    LaunchedEffect(search, viewModel) {
        snapshotFlow { search.text.toString() }.drop(1).collect { words ->
            viewModel.filter(viewModel.state.value.filters.copy(query = words))
        }
    }
    return search
}

@Composable
private fun RowList(viewModel: ArtifactsViewModel, files: List<Artifact>, bots: ArtifactBots, openId: String?, picking: FilePicking?) {
    val list = rememberLazyListState()
    val atEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == list.layoutInfo.totalItemsCount - 1 } }
    LoadsMoreAtEnd(atEnd, viewModel.state.collectAsState().value, viewModel)
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(files, key = { it.id }) { file ->
            ArtifactRow(file, bots[file.botId], selected = file.id == openId, onClick = { picking?.toggle(file.id) ?: viewModel.open(file.id) }, picked = picking?.let { file.id in it.picked.orEmpty() })
        }
    }
}

@Composable
private fun CardGrid(viewModel: ArtifactsViewModel, files: List<Artifact>, bots: ArtifactBots, openId: String?, picking: FilePicking?) {
    val grid = rememberLazyGridState()
    val atEnd by remember { derivedStateOf { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index == grid.layoutInfo.totalItemsCount - 1 } }
    LoadsMoreAtEnd(atEnd, viewModel.state.collectAsState().value, viewModel)
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize(), state = grid,
        contentPadding = PaddingValues(horizontal = Nadi2Spacing.md, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        items(files, key = { it.id }) { file ->
            ArtifactCard(file, bots[file.botId], selected = file.id == openId, onClick = { picking?.toggle(file.id) ?: viewModel.open(file.id) }, picked = picking?.let { file.id in it.picked.orEmpty() })
        }
    }
}

/**
 * The open file on a computer: its name and what it is, then the Version menu, Copy (for words),
 * Share, Download and "…" (Open the bot, Hide the list, Delete) over the preview.
 */
@Composable
private fun ArtifactPreview(
    viewModel: ArtifactsViewModel,
    artifact: Artifact,
    bots: ArtifactBots,
    listShown: Boolean,
    onToggleList: () -> Unit,
    onOpenBot: (String) -> Unit,
    onNotice: (String) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val view = rememberArtifactView(artifact, viewModel.store)
    val commands = rememberArtifactCommands(view, onNotice)
    var deleting by remember { mutableStateOf(false) }
    val bot = bots[artifact.botId]
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.xl, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(artifact.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                artifact.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            VersionMenu(view)
            if (commands.canCopy) Nadi2Button(stringResource(Res.string.artifact_copy), commands::copy, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, icon = Nadi2Icons.Copy)
            if (commands.canShare) {
                var anchor by remember { mutableStateOf<Rect?>(null) }
                val density = LocalDensity.current.density
                Nadi2Button(
                    stringResource(Res.string.artifact_share), { commands.share(anchor) },
                    Modifier.onGloballyPositioned { c -> anchor = c.boundsInWindow().let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) } },
                    variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, icon = Nadi2Icons.Share, enabled = commands.ready,
                )
            }
            Nadi2Button(stringResource(Res.string.artifact_download), commands::save, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, icon = Nadi2Icons.Download, enabled = commands.ready)
            var more by remember { mutableStateOf(false) }
            Box {
                Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.artifact_more), { more = true }, tint = colors.mutedForeground, iconSize = 15.dp, square = true)
                if (more) CoversNativeViews()
                Nadi2Dropdown(more, onDismiss = { more = false }) {
                    if (bot != null) DropdownChoice(stringResource(Res.string.artifact_open_bot, bot.name), Nadi2Icons.Bot) {
                        more = false
                        onOpenBot(bot.id)
                    }
                    DropdownChoice(stringResource(if (listShown) Res.string.artifact_hide_list else Res.string.artifact_show_list), if (listShown) Nadi2Icons.Maximize else Nadi2Icons.Minimize) {
                        more = false
                        onToggleList()
                    }
                    if (artifact.canRemove) DropdownChoice(stringResource(Res.string.artifact_delete), Nadi2Icons.Trash2, destructive = true, startsGroup = true) {
                        more = false
                        deleting = true
                    }
                }
            }
        }
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
        ArtifactBody(view, commands, Modifier.weight(1f).fillMaxWidth())
    }
    if (deleting) {
        DeleteArtifactDialog(artifact, onConfirm = {
            deleting = false
            viewModel.remove(artifact.id)
        }, onDismiss = { deleting = false })
    }
}

/** The computer's Version menu: "v3 (10 min ago)", and each version, newest first; picking one previews it. */
@Composable
private fun VersionMenu(view: ArtifactView) {
    val colors = Nadi2Theme.colors
    var open by remember { mutableStateOf(false) }
    val latest = stringResource(Res.string.artifact_latest)
    val label = stringResource(Res.string.artifact_versions)
    Box {
        val shape = RoundedCornerShape(6.dp)
        Row(
            Modifier.clip(shape).background(colors.dialog).border(1.dp, colors.input, shape)
                .clickable(onClickLabel = label, role = Role.DropdownList) { open = true }
                .height(28.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Nadi2Icon(Nadi2Icons.History, 13.dp, colors.foreground)
            Text(stringResource(Res.string.artifact_version_when, view.picked.version, rowTime(view.picked.createdAt)), color = colors.foreground, style = Nadi2Theme.type.caption, maxLines = 1)
            Nadi2Icon(Nadi2Icons.ChevronDown, 11.dp, colors.mutedForeground)
        }
        if (open) CoversNativeViews()
        Nadi2Dropdown(open, onDismiss = { open = false }, minWidth = 220.dp) {
            view.versions.forEachIndexed { index, version ->
                val time = versionTimeText(version.createdAt)
                DropdownChoice("v${version.version}  $time", detail = latest.takeIf { index == 0 }, checked = version.id == view.picked.id, picks = true) {
                    open = false
                    view.pick(version)
                }
            }
        }
    }
}
