package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.ui.OffersSearch
import com.nadi2.client.ui.PhoneSearch
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_copy_text
import com.nadi2.client.ui.resources.artifact_delete
import com.nadi2.client.ui.pages.ArtifactsTabs
import com.nadi2.client.ui.pages.SharedPagesList
import com.nadi2.client.ui.pages.sharedPagesInArtifacts
import com.nadi2.client.ui.resources.artifact_more
import com.nadi2.client.ui.resources.artifact_open_bot
import com.nadi2.client.ui.resources.artifact_save_to_files
import com.nadi2.client.ui.resources.artifact_share
import com.nadi2.client.ui.resources.artifact_version_ago
import com.nadi2.client.ui.resources.artifact_versions
import com.nadi2.client.ui.resources.artifacts_load_failed
import com.nadi2.client.ui.resources.artifacts_search
import com.nadi2.client.ui.resources.artifacts_search_in
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * A phone's list of files: search, the filter chips and the files in one card. It is a place of the
 * home (whose [search] is in the top bar there), or a bot's own page from its profile ([fixedBot],
 * with no bot chip). A tap opens the file full screen ([onOpen]).
 */
@Composable
internal fun PhoneArtifactsContent(viewModel: ArtifactsViewModel, bots: ArtifactBots, fixedBot: Boolean, onOpen: (Artifact) -> Unit, modifier: Modifier = Modifier, search: PhoneSearch? = null) {
    val shared = if (fixedBot) null else sharedPagesInArtifacts()
    if (shared?.chosen == true) return Column(modifier.fillMaxSize()) {
        ArtifactsTabs(shared, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = if (search != null) Nadi2Spacing.md else 2.dp, bottom = 10.dp))
        SharedPagesList(shared)
    }
    ReadsOnOpen(viewModel)
    val colors = Nadi2Theme.colors
    val state by viewModel.state.collectAsState()
    val typed = rememberSearchSync(viewModel)
    val fixed = state.filters.botId.takeIf { fixedBot }
    val nothingYet = state.ready && state.loaded.isEmpty() && (!state.filters.any || state.filters == ArtifactFilters(botId = fixed)) && state.error == null
    // What is found scrolls by itself, so the files are where they were once the search ends.
    val files = rememberLazyListState()
    val found = rememberLazyListState()
    val list = if (state.filters.query.isEmpty()) files else found
    val atEnd by remember(list) { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == list.layoutInfo.totalItemsCount - 1 } }
    LoadsMoreAtEnd(atEnd, state, viewModel)
    val words = if (fixedBot) stringResource(Res.string.artifacts_search) else spaceWords(Res.string.artifacts_search, Res.string.artifacts_search_in)
    if (search != null) OffersSearch(search, typed, words) {
        typed.clearText()
        // The place may go at once, and with it what tells the list of the words.
        val filters = viewModel.state.value.filters
        if (filters.query.isNotEmpty()) viewModel.filter(filters.copy(query = ""))
    }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (shared != null) ArtifactsTabs(shared, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = if (search != null) Nadi2Spacing.md else 2.dp, bottom = if (search != null) 0.dp else 10.dp))
            if (!nothingYet) {
                if (search == null) SearchField(typed, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 2.dp), placeholder = words, onClear = { typed.clearText() })
                ArtifactFiltersRow(state.filters, bots, fixedBot, viewModel::filter, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp).padding(horizontal = Nadi2Spacing.lg))
            }
            when {
                state.error != null -> RetryLine(stringResource(Res.string.artifacts_load_failed), viewModel::refresh)
                !state.ready -> Spinner()
                state.shown.isEmpty() -> EmptyArtifacts(
                    state.copy(filters = if (nothingYet) ArtifactFilters() else state.filters),
                    onClear = {
                        typed.clearText()
                        viewModel.filter(ArtifactFilters(botId = fixed))
                    },
                    Modifier.fillMaxWidth().padding(top = if (nothingYet) 100.dp else 60.dp),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = 24.dp),
                ) {
                    val last = state.shown.lastIndex
                    itemsIndexed(state.shown, key = { _, file -> file.id }) { index, file ->
                        val corner = Nadi2Radius.group
                        val shape = RoundedCornerShape(
                            topStart = if (index == 0) corner else 0.dp, topEnd = if (index == 0) corner else 0.dp,
                            bottomStart = if (index == last) corner else 0.dp, bottomEnd = if (index == last) corner else 0.dp,
                        )
                        Column(Modifier.clip(shape).background(colors.card)) {
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp), thickness = Nadi2Layout.hairline, color = colors.border)
                            ArtifactRow(file, bots[file.botId], selected = false, onClick = { onOpen(file) })
                        }
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
}

/** A phone's Artifacts over the chat that led to it, with a way back. */
@Composable
internal fun PhoneArtifactsPage(viewModel: ArtifactsViewModel, bots: ArtifactBots, onBack: () -> Unit, onOpen: (Artifact) -> Unit) =
    PhoneFilesPage(onBack) { PhoneArtifactsContent(viewModel, bots, fixedBot = false, onOpen = onOpen, it) }

/** One bot's files on a phone, from its profile: back, the title, and the list with no bot chip. */
@Composable
fun PhoneBotArtifactsPage(viewModel: ArtifactsViewModel, bots: ArtifactBots, onBack: () -> Unit, onOpen: (Artifact) -> Unit) {
    PhoneFilesPage(onBack) { PhoneArtifactsContent(viewModel, bots, fixedBot = true, onOpen = onOpen, it) }
}

@Composable
private fun PhoneFilesPage(onBack: () -> Unit, files: @Composable (Modifier) -> Unit) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    TopBar(
        leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
        center = { TopBarTitle(stringResource(Res.string.rail_artifacts)) },
    )
    files(Modifier.weight(1f))
}

/**
 * A file full screen on a phone. The title says its version and when ("v3, 10 min ago"); Share
 * and "…" (Share, Save to Files, Copy text, Versions, Open the bot, Delete) are at the top.
 */
@Composable
fun PhoneArtifactViewer(viewModel: ArtifactsViewModel, artifact: Artifact, bots: ArtifactBots, onBack: () -> Unit, onOpenBot: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    var notice by remember { mutableStateOf<String?>(null) }
    val view = rememberArtifactView(artifact, viewModel.store)
    val commands = rememberArtifactCommands(view) { notice = it }
    val state by viewModel.state.collectAsState()
    var versions by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val bot = bots[artifact.botId]
    val menus = LocalMenuHost.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val share = stringResource(Res.string.artifact_share)
    val save = stringResource(Res.string.artifact_save_to_files)
    val copy = stringResource(Res.string.artifact_copy_text)
    val versionsWord = stringResource(Res.string.artifact_versions)
    val openBot = bot?.let { stringResource(Res.string.artifact_open_bot, it.name) }
    val delete = stringResource(Res.string.artifact_delete)
    val more = stringResource(Res.string.artifact_more)
    val time = rowTime(view.picked.createdAt)
    val subtitle = if (artifact.versionCount > 1) stringResource(Res.string.artifact_version_ago, view.picked.version, time) else time
    // The list's copy: a refused delete there takes Delete away.
    val canRemove = state.loaded.firstOrNull { it.id == artifact.id }?.canRemove ?: artifact.canRemove
    // Gone from the list, as after Delete: back to it.
    LaunchedEffect(state.loaded) { if (state.ready && state.loaded.none { it.id == artifact.id }) onBack() }
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                hairline = true,
                leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
                center = {
                    Column(Modifier.padding(horizontal = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        TopBarTitle(artifact.name)
                        Text(subtitle, color = colors.mutedForeground, style = Nadi2Theme.type.footnote, maxLines = 1)
                    }
                },
                trailing = {
                    if (commands.canShare && view.kind != ArtifactKind.OTHER) Nadi2IconButton(Nadi2Icons.Share, share, { commands.share(null) }, enabled = commands.ready)
                    Nadi2IconButton(
                        Nadi2Icons.Ellipsis, more,
                        onClick = {
                            menus.open(
                                MenuRequest(
                                    title = more,
                                    items = listOfNotNull(
                                        MenuItem(share, Nadi2Icons.Share) { commands.share(null) }.takeIf { commands.canShare && commands.ready },
                                        MenuItem(save, Nadi2Icons.Download, onClick = commands::save).takeIf { commands.ready },
                                        MenuItem(copy, Nadi2Icons.Copy, onClick = commands::copy).takeIf { commands.canCopy },
                                        MenuItem(versionsWord, Nadi2Icons.History) { versions = true }.takeIf { view.versions.size > 1 || artifact.versionCount > 1 },
                                        openBot?.let { words -> MenuItem(words, Nadi2Icons.Bot) { onOpenBot(artifact.botId!!) } },
                                        MenuItem(delete, Nadi2Icons.Trash2, destructive = true, startsGroup = true) { deleting = true }.takeIf { canRemove },
                                    ),
                                    anchor = anchor,
                                ),
                            )
                        },
                        modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
                    )
                },
            )
            ArtifactBody(view, commands, Modifier.weight(1f).fillMaxWidth())
        }
        ArtifactNotice(notice, { notice = null }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
        ArtifactNotice(state.noticeText(), viewModel::dismissNotice, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
    }
    if (versions) VersionsSheet(view, bot?.name) { versions = false }
    if (deleting) {
        DeleteArtifactDialog(artifact, onConfirm = {
            deleting = false
            viewModel.remove(artifact.id)
        }, onDismiss = { deleting = false })
    }
}
