package com.nadi2.client.ui.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.data.bots.BotTemplate
import com.nadi2.client.data.bots.BotTemplatesStore
import com.nadi2.client.data.bots.TemplateBot
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.PhonePage
import com.nadi2.client.ui.PhonePages
import com.nadi2.client.ui.SheetFrame
import com.nadi2.client.ui.SheetGap
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.templates_intro
import com.nadi2.client.ui.resources.templates_load_failed
import com.nadi2.client.ui.resources.templates_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import org.jetbrains.compose.resources.stringResource

/**
 * The bot templates and the one open. [openBot] opens a bot's chat and answers whether it could;
 * the work outlives the page that asked for it, so a create pressed just before closing still opens.
 */
class BotTemplatesViewModel(
    val store: BotTemplatesStore,
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val state = store.state

    private val mutableOpen = MutableStateFlow<String?>(null)

    /** The template whose page is open; null shows the list. */
    val open: StateFlow<String?> = mutableOpen.asStateFlow()

    fun refresh() {
        work.launch { store.refresh() }
    }

    fun show(templateId: String) {
        store.clearProblem()
        mutableOpen.value = templateId
    }

    fun back() {
        store.clearProblem()
        mutableOpen.value = null
    }

    /**
     * Create bot, or Open for a template whose bot exists: either way [openBot] gets the bot, and
     * a bot that could not be opened says so.
     */
    fun createOrOpen(template: BotTemplate, openBot: suspend (TemplateBot) -> Boolean) {
        work.launch {
            val existing = template.botId
            if (existing != null) {
                store.clearProblem()
                if (!openBot(TemplateBot(existing, template.name, color = null, logoAvatar = false, spaceId = null))) store.openFailed(template.id)
            } else {
                val bot = store.create(template.id) ?: return@launch
                if (!openBot(bot)) store.openFailed(template.id)
            }
        }
    }
}

/**
 * The templates, read each time this opens: a sheet of rows on a phone ([wide] false) that fills
 * the window but for the status bar, a dialog
 * with a grid of cards on a computer. A template opens its page in place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotTemplatesFlow(
    viewModel: BotTemplatesViewModel,
    wide: Boolean,
    onDismiss: () -> Unit,
    openBot: suspend (TemplateBot) -> Boolean,
) {
    LaunchedEffect(viewModel) {
        // It opens at the list, read again.
        viewModel.back()
        viewModel.refresh()
    }
    val open by viewModel.open.collectAsState()
    if (wide) {
        Nadi2Dialog(onDismiss) {
            DialogSurface(width = 760.dp, padding = PaddingValues(0.dp)) {
                val template = open?.let { viewModel.store.template(it) }
                if (template == null) {
                    TemplateListDialog(viewModel, onDismiss)
                } else {
                    TemplateDetailDialog(viewModel, template, onBack = viewModel::back, onDismiss = onDismiss, openBot = openBot)
                }
            }
        }
    } else {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) onDismiss() } }
        val state by viewModel.state.collectAsState()
        Nadi2BottomSheet(onDismiss, sheetState = sheet, insets = false, closesOnBack = open == null) {
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            // The handle over the pages is 11 points high.
            Box(Modifier.fillMaxWidth().height(height - top - SheetGap - 11.dp)) {
                val pages = buildList {
                    add(PhonePage("templates") { SheetFrame(stringResource(Res.string.templates_title), onBack = null, onClose = close) { TemplateListPhone(viewModel) } })
                    open?.let { id ->
                        state.templates.firstOrNull { it.id == id }?.let { template ->
                            add(PhonePage("template $id") { SheetFrame("", onBack = viewModel::back, onClose = close) { TemplateDetailPhone(viewModel, template, openBot) } })
                        }
                    }
                }
                PhonePages(pages, onBack = viewModel::back, inSheet = true)
            }
        }
    }
}

/** What the list shows before it has templates: nothing while it loads, or why it could not. */
@Composable
private fun ListNotLoaded(viewModel: BotTemplatesViewModel, error: String?) {
    if (error == null) return
    Column(Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(stringResource(Res.string.templates_load_failed), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Nadi2Button(stringResource(Res.string.home_try_again), viewModel::refresh, variant = ButtonVariant.SECONDARY)
    }
}

/** The phone's list: what templates are, and a grouped row for each. */
@Composable
internal fun TemplateListPhone(viewModel: BotTemplatesViewModel) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).navigationBarsPadding().padding(bottom = 12.dp),
    ) {
        Text(
            stringResource(Res.string.templates_intro),
            Modifier.padding(start = Nadi2Spacing.xs, end = Nadi2Spacing.xs, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.md),
            color = colors.mutedForeground,
            style = Nadi2Theme.type.secondary,
        )
        if (state.templates.isEmpty()) {
            ListNotLoaded(viewModel, state.error)
            return@Column
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card)) {
            state.templates.forEachIndexed { index, template ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 62.dp), thickness = Nadi2Layout.hairline, color = colors.border)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { viewModel.show(template.id) }.heightIn(min = 64.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                ) {
                    TemplateTile(template, 34.dp)
                    Column(Modifier.weight(1f)) {
                        Text(template.name, color = colors.foreground, style = Nadi2Theme.type.control)
                        Text(template.summary, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                }
            }
        }
    }
}

/** The computer's dialog: the title, what templates are, and a card for each in two columns. */
@Composable
private fun TemplateListDialog(viewModel: BotTemplatesViewModel, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(Res.string.templates_title),
            Modifier.weight(1f).semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.headline.copy(fontWeight = FontWeight.SemiBold),
        )
        CloseButton(onDismiss)
    }
    Text(
        stringResource(Res.string.templates_intro),
        Modifier.padding(start = 20.dp, end = 20.dp, top = Nadi2Spacing.xxs, bottom = 14.dp),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.secondary,
    )
    if (state.templates.isEmpty()) {
        ListNotLoaded(viewModel, state.error)
        return
    }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        state.templates.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                pair.forEach { TemplateCard(it, Modifier.weight(1f)) { viewModel.show(it.id) } }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** A computer's card: the tile, name and summary, and a faded glimpse of what the bot sends. */
@Composable
private fun TemplateCard(template: BotTemplate, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.row)
    Column(
        modifier.clip(shape).hairline(colors.cardOutline, shape).background(colors.dialog).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TemplateTile(template, 36.dp)
            Column(Modifier.weight(1f)) {
                Text(template.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(template.summary, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SampleGlimpse(template.sample, colors.muted, RoundedCornerShape(Nadi2Radius.control), 118.dp, PaddingFor.card, fixedHeight = true)
    }
}

/** Padding inside a sample's box. */
internal object PaddingFor {
    val card = PaddingValues(horizontal = Nadi2Spacing.md, vertical = 10.dp)
    val page = PaddingValues(horizontal = Nadi2Spacing.lg, vertical = 14.dp)
}

/**
 * A template's sample message in the chat's markdown, on [fill]. With [maxHeight] it is cut there
 * and fades out, when it is longer; a [fixedHeight] box is that high however short the sample.
 */
@Composable
internal fun SampleGlimpse(
    sample: String,
    fill: Color,
    shape: RoundedCornerShape,
    maxHeight: Dp?,
    padding: PaddingValues,
    fixedHeight: Boolean = false,
) {
    var fullHeight by remember { mutableIntStateOf(0) }
    val limit = maxHeight?.let { with(LocalDensity.current) { it.roundToPx() } }
    Box(
        Modifier.fillMaxWidth().clip(shape).background(fill)
            .then(
                when {
                    maxHeight == null -> Modifier
                    fixedHeight -> Modifier.height(maxHeight).clipToBounds()
                    else -> Modifier.heightIn(max = maxHeight).clipToBounds()
                },
            ),
    ) {
        Column(
            Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged { fullHeight = it.height }.padding(padding),
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) { MarkdownContent(sample) }
        if (limit != null && fullHeight > limit) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp)
                    .background(Brush.verticalGradient(listOf(fill.copy(alpha = 0f), fill))),
            )
        }
    }
}

/** A template's icon on a muted tile. */
@Composable
internal fun TemplateTile(template: BotTemplate, size: Dp) {
    val colors = Nadi2Theme.colors
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(colors.secondary),
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(templateIcon(template.id), size / 2, colors.foreground)
    }
}

/** The icon of each template the server has, and a general one for any it adds later. */
fun templateIcon(id: String): ImageVector = when (id) {
    "morning-briefing" -> Nadi2Icons.Sun
    "inbox-triage" -> Nadi2Icons.Inbox
    "pr-reviewer" -> Nadi2Icons.GitPullRequest
    "topic-watch" -> Nadi2Icons.Telescope
    else -> Nadi2Icons.LayoutTemplate
}

/** The icon of an app a template works with. */
fun templateAppIcon(slug: String): ImageVector = when {
    "calendar" in slug -> Nadi2Icons.Calendar
    "mail" in slug || "outlook" in slug -> Nadi2Icons.Mail
    "github" in slug || "gitlab" in slug -> Nadi2Icons.GitBranch
    else -> Nadi2Icons.Blocks
}

/** The width of the right column of the computer's template page. */
internal val DetailSideWidth = 300.dp
