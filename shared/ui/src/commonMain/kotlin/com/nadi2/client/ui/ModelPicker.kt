package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.ModelAccount
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.defaultThinking
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.bots.thinkingOptions
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.searchFillInDialog
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.ModelMark
import com.nadi2.client.ui.icons.ModelMarks
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_model_default
import com.nadi2.client.ui.resources.bot_model_default_named
import com.nadi2.client.ui.resources.bot_model_now
import com.nadi2.client.ui.resources.bot_models_no_match
import com.nadi2.client.ui.resources.bot_models_none
import com.nadi2.client.ui.resources.bot_thinking
import com.nadi2.client.ui.resources.models_account_count
import com.nadi2.client.ui.resources.models_accounts
import com.nadi2.client.ui.resources.models_count
import com.nadi2.client.ui.resources.models_default_body
import com.nadi2.client.ui.resources.models_default_confirm
import com.nadi2.client.ui.resources.models_default_title
import com.nadi2.client.ui.resources.models_done
import com.nadi2.client.ui.resources.models_provider
import com.nadi2.client.ui.resources.models_provider_add
import com.nadi2.client.ui.resources.models_results
import com.nadi2.client.ui.resources.models_saved_for
import com.nadi2.client.ui.resources.models_search
import com.nadi2.client.ui.resources.models_shortcuts
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How "+ Provider" connects one. */
class ProviderConnect(val repository: ProviderRepository) {
    /** Opens Settings where a provider is chosen, as on a computer. Set by the home's content. */
    var openSettings: () -> Unit = {}
}

/** Set by the signed-in home; without it there is no "+ Provider". */
val LocalProviderConnect = staticCompositionLocalOf<ProviderConnect?> { null }

/** What the model picker shows. */
@Immutable
data class ModelPickerState(
    val catalog: ModelCatalog,
    /** The providers the bot uses, which count as connected when the server does not say what is. */
    val inUse: Set<String> = emptySet(),
    /** The chosen model; null when none is, or the default is. */
    val selected: BotModel? = null,
    /** Offers the person's default model first; a backup has no such choice. */
    val offersDefault: Boolean = true,
    /** The default is the one chosen. */
    val onDefault: Boolean = false,
    /** Models that cannot be picked, as the bot has them already. */
    val taken: List<BotModel> = emptyList(),
    /** The saved thinking level; null when it is left to the model. */
    val thinking: String? = null,
    /** The bot's name, for "Saved for Writer"; null when nothing is saved yet. */
    val botName: String? = null,
    /** Why the last change was put back, or the models could not be loaded. */
    val problem: BotMessage? = null,
    /** A bot on the default can have a thinking level of its own; one not made yet cannot. */
    val thinkingOnDefault: Boolean = true,
    /** The keys that open the picker and step through the levels work here. */
    val showShortcuts: Boolean = false,
    /** What following the default is called, when not by the default model's name. */
    val defaultLabel: String? = null,
    /** False where the server leaves the thinking level to the model. */
    val offersThinking: Boolean = true,
    /** "Default" is a choice of its own, picked as an empty level. */
    val namesDefaultThinking: Boolean = false,
    /** Says what the choice is for, when that is not one bot. */
    val note: String? = null,
) {
    /** The model the thinking level is for. */
    val running: ModelChoice? get() = if (onDefault) catalog.default else selected?.let { catalog.find(it.provider, it.modelId) }
}

@Immutable
class ModelPickerActions(
    /** A model, and the connection to run it on when its provider has several. */
    val onModel: (ModelChoice, credentialId: String?) -> Unit = { _, _ -> },
    val onDefault: () -> Unit = {},
    val onThinking: (String) -> Unit = {},
    /** A provider was connected: the models and accounts are to be read again. */
    val onConnected: () -> Unit = {},
)

/** Which model the picker changes. */
sealed interface ModelTarget {
    data object Main : ModelTarget

    /** The backup at [index], or a new one when that is one past the last. */
    data class Backup(val index: Int) : ModelTarget
}

/**
 * The picker for one model of a bot, wired to its [BotModelsViewModel]. Going back to the default
 * asks first when the bot has backups, as they go with its model.
 */
@Composable
internal fun BotModelPicker(
    viewModel: BotModelsViewModel,
    state: BotModelsUiState,
    botName: String,
    target: ModelTarget,
    onDismiss: () -> Unit,
    /** On a computer: opens over the anchor rather than under it. */
    above: Boolean = false,
    showShortcuts: Boolean = false,
) {
    val models = state.models
    // Read again on opening and on coming back, as from connecting a provider elsewhere.
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        // A refusal read here must not stay behind over the message box.
        onPauseOrDispose { viewModel.clearNotice() }
    }
    var askingDefault by remember { mutableStateOf(false) }
    val backup = (target as? ModelTarget.Backup)?.let { models?.backups?.getOrNull(it.index) }
    val picker = when (target) {
        ModelTarget.Main -> ModelPickerState(
            state.catalog, state.inUse,
            selected = models?.main,
            onDefault = models?.followsDefault == true,
            thinking = models?.thinking,
            botName = botName,
            problem = state.notice ?: state.error,
            showShortcuts = showShortcuts,
        )
        is ModelTarget.Backup -> ModelPickerState(
            state.catalog, state.inUse,
            selected = backup,
            offersDefault = false,
            taken = models?.toSave.orEmpty().filterNot { it == backup },
            thinking = backup?.thinking,
            botName = botName.takeIf { backup != null },
            problem = state.notice ?: state.error,
        )
    }
    val actions = ModelPickerActions(
        onModel = { model, credentialId ->
            when (target) {
                ModelTarget.Main -> viewModel.setMain(model, credentialId)
                is ModelTarget.Backup -> viewModel.setBackup(target.index, model, credentialId)
            }
        },
        onDefault = { if (models?.backups.isNullOrEmpty()) viewModel.useDefault() else askingDefault = true },
        onThinking = { level ->
            when (target) {
                ModelTarget.Main -> viewModel.setThinking(level)
                is ModelTarget.Backup -> viewModel.setBackupThinking(target.index, level)
            }
        },
        onConnected = viewModel::load,
    )
    ModelPicker(picker, actions, onDismiss, above)
    if (askingDefault) {
        val count = models?.backups.orEmpty().size
        ConfirmDialog(
            stringResource(Res.string.models_default_title),
            pluralStringResource(Res.plurals.models_default_body, count, count, botName),
            stringResource(Res.string.models_default_confirm),
            onConfirm = {
                askingDefault = false
                viewModel.useDefault()
            },
            onDismiss = { askingDefault = false },
            destructive = true,
        )
    }
}

/** A window under this width has room for the picker's logos, not for the providers' names. */
private val NARROW_WINDOW = 900.dp

/**
 * The model picker: beside the control it is called in on a computer, and a sheet on a phone. It
 * stays open after a pick, so the thinking level can follow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPicker(state: ModelPickerState, actions: ModelPickerActions, onDismiss: () -> Unit, above: Boolean = false) {
    if (Nadi2Theme.isDesktop) {
        val density = LocalDensity.current
        val logosOnly = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } < NARROW_WINDOW
        val place = remember(density, above) { with(density) { BesideAnchor(gap = (if (above) 2.dp else 8.dp).roundToPx(), margin = 12.dp.roundToPx(), above = above) } }
        Popup(place, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .padding(vertical = 12.dp)
                    .width(if (logosOnly) 366.dp else 480.dp)
                    .heightIn(max = 440.dp)
                    .fillMaxHeight()
                    .menuShadow(shape)
                    .clip(shape)
                    .background(Nadi2Theme.colors.dialog)
                    .hairline(Nadi2Theme.colors.border, shape),
            ) { ModelPickerContent(state, actions, onDismiss, logosOnly) }
        }
    } else {
        Nadi2BottomSheet(onDismiss) {
            Column(Modifier.fillMaxWidth().imePadding().padding(top = Nadi2Spacing.sm).height(546.dp)) { ModelPickerContent(state, actions, onDismiss, logosOnly = true) }
        }
    }
}

/**
 * Over or under the anchor, from its start, or the other side when there is no room, and always
 * inside the window. The popup's own vertical padding is part of [margin].
 */
private class BesideAnchor(private val gap: Int, private val margin: Int, private val above: Boolean) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val over = anchorBounds.top - gap - popupContentSize.height + margin
        val under = anchorBounds.bottom + gap - margin
        val fitsOver = over >= 0
        val fitsUnder = under + popupContentSize.height <= windowSize.height
        val y = if (above) (if (fitsOver || !fitsUnder) over else under) else (if (fitsUnder || !fitsOver) under else over)
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
        return IntOffset(
            x.coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    }
}

/** The accounts at the left, by name or with [logosOnly] by logo, the chosen one's models at the right, and the thinking level under both. */
@Composable
internal fun ModelPickerContent(state: ModelPickerState, actions: ModelPickerActions, onDone: () -> Unit, logosOnly: Boolean = !Nadi2Theme.isDesktop) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val catalog = state.catalog
    val accounts = remember(catalog, state.inUse) { catalog.accountsToPick(state.inUse) }
    var picked by remember { mutableStateOf<String?>(null) }
    // The connection just made, shown as soon as the accounts have it.
    var wanted by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(accounts, wanted) {
        wanted?.let { catalog.accountOn(it, accounts) }?.let {
            picked = it.id
            wanted = null
        }
    }
    val connect = LocalProviderConnect.current
    // On a phone the provider screens open over the picker, which stays as it is under them.
    var connecting by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    val search = remember { FocusRequester() }
    // Typing searches at once on a computer; on a phone the keyboard would cover the models.
    LaunchedEffect(desktop) { if (desktop) search.requestFocus() }
    val searching = query.text.isNotBlank()
    val shown = accounts.firstOrNull { it.id == picked } ?: accounts.firstOrNull { it.runs(state) } ?: accounts.firstOrNull { it.provider == state.running?.accountId } ?: accounts.firstOrNull()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AccountColumn(
                accounts,
                selected = shown?.id.takeUnless { searching },
                logosOnly = logosOnly,
                onSelect = {
                    query.clearText()
                    picked = it
                },
                onAdd = connect?.let { {
                    if (desktop) {
                        onDone()
                        it.openSettings()
                    } else {
                        connecting = true
                    }
                } },
            )
            VerticalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
            Column(Modifier.weight(1f).fillMaxHeight().padding(if (desktop) 8.dp else 0.dp).padding(horizontal = if (desktop) 0.dp else 10.dp, vertical = if (desktop) 0.dp else 4.dp)) {
                PickerHead(
                    title = when {
                        searching -> stringResource(Res.string.models_results)
                        else -> shown?.name ?: stringResource(Res.string.bot_model)
                    },
                    subtitle = when {
                        searching -> ""
                        shown == null -> ""
                        else -> {
                            val count = shown.models.count { !it.isOneOf(state.taken) }
                            val models = pluralStringResource(Res.plurals.models_count, count, count)
                            shown.label?.let { stringResource(Res.string.models_account_count, it, models) } ?: models
                        }
                    },
                    onDone = onDone,
                )
                SearchField(query, Modifier.padding(bottom = if (desktop) 6.dp else 8.dp).focusRequester(search), placeholder = stringResource(Res.string.models_search), onClear = { query.clearText() }, fill = searchFillInDialog)
                when {
                    catalog === ModelCatalog.EMPTY -> if (state.problem == null) Spinner()
                    catalog.models.isEmpty() -> PickerNote(stringResource(Res.string.bot_models_none))
                    searching -> SearchResults(state, accounts, query.text.toString(), actions.onModel)
                    else -> key(shown?.id) { AccountModels(state, shown, actions) }
                }
            }
        }
        PickerFoot(state, actions.onThinking)
    }
    if (connecting && connect != null) {
        ProviderSheetHost(
            connect.repository,
            onConnected = { connectionId ->
                picked = null
                query.clearText()
                wanted = connectionId
                actions.onConnected()
            },
            onDismiss = { connecting = false },
        )
    }
}

@Composable
private fun AccountColumn(accounts: List<ModelAccount>, selected: String?, logosOnly: Boolean, onSelect: (String) -> Unit, onAdd: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.models_accounts)
    Column(
        Modifier
            .width(if (!logosOnly) 158.dp else if (desktop) 56.dp else 64.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = if (desktop) 8.dp else 4.dp)
            .selectableGroup()
            .semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (account in accounts) {
            val chosen = account.id == selected
            if (logosOnly) {
                AccountLogo(account.fullName, chosen, onClick = { onSelect(account.id) }, badge = account.badge) { AccountMark(account.provider, account.name, if (desktop) 16.dp else 19.dp) }
            } else {
                AccountItem(account.fullName, chosen, onClick = { onSelect(account.id) }) { AccountMark(account.provider, account.name, 13.dp) }
            }
        }
        if (onAdd != null) {
            if (accounts.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 6.dp, vertical = 5.dp), thickness = Nadi2Layout.hairline, color = colors.border)
            val add = stringResource(Res.string.models_provider_add)
            if (logosOnly) {
                AccountLogo(add, false, onClick = onAdd, dashed = true) { Nadi2Icon(Nadi2Icons.Plus, if (desktop) 15.dp else 19.dp, colors.mutedForeground) }
            } else {
                AccountItem(stringResource(Res.string.models_provider), false, ink = colors.mutedForeground, onClick = onAdd, spoken = add) {
                    Nadi2Icon(Nadi2Icons.Plus, 15.dp, colors.mutedForeground)
                }
            }
        }
    }
}

/** An account by its logo alone, named to screen readers; the chosen one has a ring on the accent fill. */
@Composable
private fun AccountLogo(name: String, selected: Boolean, onClick: () -> Unit, dashed: Boolean = false, badge: String? = null, mark: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Box(
        Modifier.pickable(selected, RoundedCornerShape(12.dp), Role.Tab, onClick).height(if (desktop) 42.dp else 52.dp).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        val circle = if (desktop) 30.dp else 36.dp
        if (selected && !dashed) Box(Modifier.size(circle + 4.dp).hairline(colors.primary, CircleShape, 2.dp))
        val fill = if (dashed) {
            Modifier.drawBehind {
                val width = 1.5.dp.toPx()
                drawCircle(colors.input, (size.minDimension - width) / 2, style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
            }
        } else {
            Modifier.clip(CircleShape).background(colors.secondary)
        }
        Box(Modifier.size(circle).then(fill), contentAlignment = Alignment.Center) { mark() }
        if (badge != null) {
            val small = if (desktop) 14.dp else 16.dp
            Box(
                Modifier.size(circle + 6.dp).clearAndSetSemantics { },
                contentAlignment = Alignment.BottomEnd,
            ) {
                Box(Modifier.size(small).clip(CircleShape).background(colors.foreground).hairline(colors.dialog, CircleShape, 1.5.dp), contentAlignment = Alignment.Center) {
                    Text(badge, color = colors.dialog, style = sized(if (desktop) 8 else 9, 10).copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** An account by its logo and name, where there is room for both. */
@Composable
private fun AccountItem(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    ink: Color = Nadi2Theme.colors.foreground,
    /** What screen readers say, when [name] alone would not be clear. */
    spoken: String = name,
    mark: @Composable () -> Unit,
) {
    Row(
        Modifier.pickable(selected, RoundedCornerShape(9.dp), Role.Tab, onClick).heightIn(min = 36.dp).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Nadi2Theme.colors.secondary), contentAlignment = Alignment.Center) { mark() }
        Text(
            name,
            Modifier.weight(1f).then(if (spoken == name) Modifier else Modifier.clearAndSetSemantics { contentDescription = spoken }),
            color = ink,
            style = sized(13, 17).copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** An account's logo and its colour: Nadi Bot Credit's coin or the provider's own mark. Null when there is no artwork for it. A model has its maker's, see [modelLogo]. */
internal fun accountLogo(accountId: String, colors: Nadi2Colors): Pair<ImageVector, Color>? {
    if (accountId == ModelAccount.CREDIT) return Nadi2Icons.CircleDollarSign to colors.success
    return ModelMarks.ofProvider(accountId)?.inked(colors)
}

/** The logo of the company that made [model] and its colour, whichever account runs or pays for it. Null when the company is not known or has no artwork. */
internal fun modelLogo(model: ModelChoice, colors: Nadi2Colors): Pair<ImageVector, Color>? = ModelMarks.ofModel(model.provider, model.id, model.label)?.inked(colors)

private fun ModelMark.inked(colors: Nadi2Colors): Pair<ImageVector, Color> = icon to if (tinted) colors.foreground else Color.Unspecified

/** A model's logo, or a chip where there is none or the model is not known yet. Both take the same room. */
@Composable
internal fun ModelLogo(model: ModelChoice?, size: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val (icon, ink) = model?.let { modelLogo(it, colors) } ?: (Nadi2Icons.Cpu to colors.mutedForeground)
    Nadi2Icon(icon, size, ink, modifier)
}

/** The mark of an account: its logo, or the first letter of its [name]. */
@Composable
internal fun AccountMark(accountId: String, name: String, size: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val logo = accountLogo(accountId, colors)
    if (logo == null) {
        Box(modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            val letter = with(LocalDensity.current) { (size * 0.9f).toSp() }
            Text(name.take(1).uppercase(), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontSize = letter, lineHeight = letter, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
        }
        return
    }
    Nadi2Icon(logo.first, size, logo.second, modifier)
}

@Composable
private fun PickerHead(title: String, subtitle: String, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        // The same height with and without the second line, so the list does not jump when a search starts.
        (if (desktop) Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp) else Modifier.padding(start = 8.dp, top = 2.dp, bottom = 10.dp))
            .heightIn(min = if (desktop) 35.dp else 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                Modifier.semantics { heading() },
                color = colors.foreground,
                style = (if (desktop) sized(14, 19) else sized(17, 22)).copy(fontWeight = FontWeight.SemiBold),
                maxLines = if (subtitle.isEmpty()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) Text(subtitle, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!desktop) {
            Box(Modifier.clip(RoundedCornerShape(Nadi2Radius.card)).clickable(role = Role.Button, onClick = onDone).height(44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(Res.string.models_done), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
            }
        }
    }
}

/** One account's models, with the person's default over them. A long list opens at the chosen model. */
@Composable
private fun AccountModels(state: ModelPickerState, account: ModelAccount?, actions: ModelPickerActions) {
    val models = remember(account, state.taken) { account?.models.orEmpty().filterNot { it.isOneOf(state.taken) } }
    val list = rememberLazyListState(
        initialFirstVisibleItemIndex = models.indexOfFirst { state.chose(it, account) }.let { if (it > 5) it - 2 else 0 },
    )
    LazyColumn(Modifier.fillMaxWidth().selectableGroup(), state = list) {
        if (state.offersDefault) {
            item(key = "default") {
                Column {
                    val name = state.catalog.defaultName
                    ModelOption(
                        state.defaultLabel ?: if (name == null) stringResource(Res.string.bot_model_default) else stringResource(Res.string.bot_model_default_named, name),
                        // A default with a label of its own names no model.
                        state.catalog.defaultChoice.takeIf { state.defaultLabel == null },
                        state.onDefault,
                        actions.onDefault,
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
                }
            }
        }
        modelOptions(state, account, models, actions.onModel)
    }
}

private fun LazyListScope.modelOptions(state: ModelPickerState, account: ModelAccount?, models: List<ModelChoice>, onModel: (ModelChoice, String?) -> Unit) {
    items(models, key = { "${account?.id} ${it.key}" }) { model ->
        ModelOption(model.name, model, selected = state.chose(model, account), onClick = { onModel(model, account?.credentialId) })
    }
}

/** "OpenRouter (Work)", where the provider has several connections. */
internal val ModelAccount.fullName: String get() = if (credentialId == null || label == null) name else if (label.orEmpty().startsWith(name)) label.orEmpty() else "$name ($label)"

/** The chosen model is this one, on this account's connection. One saved without a connection runs where the server puts it. */
private fun ModelPickerState.chose(model: ModelChoice, account: ModelAccount?): Boolean {
    if (selected == null || !model.isOneOf(listOf(selected))) return false
    return account?.credentialId == null || if (selected.credentialId == null) account.runsUnnamed else selected.credentialId == account.credentialId
}

/** The bot's model runs on this account. */
private fun ModelAccount.runs(state: ModelPickerState): Boolean = models.any { state.chose(it, this) }

private fun ModelChoice.isOneOf(models: List<BotModel>): Boolean = models.isNotEmpty() && BotModel(provider, id).let { model -> models.any { it.sameModel(model) } }

/** The models of every account that match, under their account. */
@Composable
private fun SearchResults(state: ModelPickerState, accounts: List<ModelAccount>, query: String, onModel: (ModelChoice, String?) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val found = remember(state.catalog, state.taken, accounts, query) {
        val matches = state.catalog.search(query).filterNot { it.isOneOf(state.taken) }.toSet()
        accounts.map { account -> account to account.models.filter { it in matches } }.filter { (_, models) -> models.isNotEmpty() }
    }
    if (found.isEmpty()) return PickerNote(stringResource(Res.string.bot_models_no_match))
    LazyColumn(Modifier.fillMaxWidth().selectableGroup()) {
        found.forEachIndexed { index, (account, models) ->
            item(key = "account-${account.id}") {
                Row(
                    Modifier.padding(start = 8.dp, end = 8.dp, top = if (index == 0) 4.dp else if (desktop) 8.dp else 12.dp, bottom = 4.dp).semantics { heading() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountMark(account.provider, account.name, if (desktop) 13.dp else 15.dp)
                    Text(account.fullName, color = Nadi2Theme.colors.mutedForeground, style = (if (desktop) sized(12, 16) else sized(13, 18)).copy(fontWeight = FontWeight.SemiBold))
                }
            }
            modelOptions(state, account, models, onModel)
        }
    }
}

/** One model, or the default, with a radio button and the logo of [model]. */
@Composable
private fun ModelOption(name: String, model: ModelChoice?, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier
            .pickable(selected, RoundedCornerShape(8.dp), Role.RadioButton, onClick)
            .heightIn(min = if (desktop) 32.dp else 46.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val size = if (desktop) 16.dp else 22.dp
        Box(Modifier.size(size).hairline(if (selected) colors.primary else colors.input, CircleShape, 1.5.dp), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(if (desktop) 8.dp else 12.dp).clip(CircleShape).background(colors.primary))
        }
        ModelLogo(model, if (desktop) 16.dp else 20.dp)
        Text(name, Modifier.weight(1f), color = colors.foreground, style = if (desktop) sized(13, 18) else sized(15, 21), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A row that can be picked: the accent fill when it is, or is under the pointer. */
@Composable
private fun Modifier.pickable(selected: Boolean, shape: RoundedCornerShape, role: Role, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val colors = Nadi2Theme.colors
    val base = fillMaxWidth().clip(shape).background(if (selected) colors.accent else if (hovered) colors.accent.copy(alpha = colors.accent.alpha * 0.5f) else Color.Transparent).hoverable(interaction)
    return if (role == Role.Button) base.clickable(role = role, onClick = onClick) else base.selectable(selected, role = role, onClick = onClick)
}

@Composable
private fun PickerNote(text: String) {
    Text(text, Modifier.padding(8.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** The thinking level of the chosen model, what the choice applies to, and why a change failed. */
@Composable
private fun PickerFoot(state: ModelPickerState, onThinking: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val running = state.running
    val level = state.thinking ?: running?.defaultThinking()
    val levels = if (!state.offersThinking || state.onDefault && !state.thinkingOnDefault) emptyList() else running?.thinkingOptions(level).orEmpty()
    val note = state.note ?: if (!state.onDefault && state.botName != null && state.selected != null) stringResource(Res.string.models_saved_for, state.botName) else null
    val shortcuts = desktop && state.showShortcuts
    val problem = state.problem?.text()
    if (levels.isEmpty() && note == null && problem == null && !shortcuts) return
    HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
    Column(
        Modifier.fillMaxWidth().padding(if (desktop) PaddingValues(14.dp, 10.dp, 14.dp, 11.dp) else PaddingValues(16.dp, 12.dp, 16.dp, 8.dp)),
        verticalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 10.dp),
    ) {
        if (problem != null) {
            Text(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.caption)
        }
        if (levels.isNotEmpty()) {
            val title: @Composable (Modifier) -> Unit = { Text(stringResource(Res.string.bot_thinking), it, color = colors.foreground, style = Nadi2Theme.type.secondary) }
            val segments: @Composable (Modifier) -> Unit = { width ->
                SegmentedControl(
                    listOfNotNull(Segment("", levelName(null)).takeIf { state.namesDefaultThinking }) + levels.map { Segment(it, thinkingName(it)) },
                    selected = if (state.namesDefaultThinking) state.thinking.orEmpty() else level.orEmpty(),
                    onSelect = onThinking,
                    modifier = width,
                    labelStyle = if (desktop) sized(12, 18) else sized(13, 18),
                    track = colors.secondary,
                )
            }
            if (state.namesDefaultThinking && !desktop) {
                // Five names need a phone's whole width.
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    title(Modifier)
                    segments(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    title(Modifier.weight(1f))
                    // Equal segments wide enough for the longest name in any language.
                    segments(Modifier.widthIn(min = if (desktop) 236.dp else 252.dp).width(IntrinsicSize.Max))
                }
            }
        }
        if (note != null || shortcuts) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.orEmpty(), Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (shortcuts) {
                    Text(stringResource(Res.string.models_shortcuts, "⇧⌘M", "⇧⌘E"), color = colors.faintForeground, style = Nadi2Theme.type.footnote, maxLines = 1)
                }
            }
        }
    }
}

/** A text size of the picker's own, from its mockups, on the theme's typeface. */
@Composable
internal fun sized(size: Int, line: Int): TextStyle = Nadi2Theme.type.body.copy(fontSize = size.sp, lineHeight = line.sp)

/** The model button of the message box: which model the bot runs on, with its logo, and the picker when pressed. */
@Composable
internal fun ModelChip(name: String, model: ModelChoice?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.bot_model_now, name)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier
            .heightIn(min = if (desktop) 28.dp else 34.dp)
            .clip(CircleShape)
            .background(if (hovered) colors.accent else Color.Transparent)
            .hoverable(interaction)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 8.dp, end = if (desktop) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 4.dp else 3.dp),
    ) {
        ModelLogo(model, if (desktop) 14.dp else 16.dp)
        Text(
            // A phone has little room beside the buttons, so the maker's word goes: "Sonnet 5.5".
            if (desktop) name else name.removePrefix("Claude "),
            Modifier.weight(1f, fill = false).clearAndSetSemantics { contentDescription = label },
            color = colors.mutedForeground,
            style = (if (desktop) sized(12, 16) else sized(13, 16)).copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Nadi2Icon(Nadi2Icons.ChevronDown, if (desktop) 12.dp else 13.dp, colors.mutedForeground)
    }
}
