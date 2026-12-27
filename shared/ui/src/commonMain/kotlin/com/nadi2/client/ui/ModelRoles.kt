package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.thinkingOptions
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ProviderConnection
import com.nadi2.client.data.models.ProviderModel
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.MenuChoice
import com.nadi2.client.ui.components.MenuLine
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.backups_down
import com.nadi2.client.ui.resources.backups_remove
import com.nadi2.client.ui.resources.backups_up
import com.nadi2.client.ui.resources.bot_model_choose
import com.nadi2.client.ui.resources.bot_model_default_named
import com.nadi2.client.ui.resources.bot_thinking
import com.nadi2.client.ui.resources.bot_thinking_default
import com.nadi2.client.ui.resources.role_add_fallback
import com.nadi2.client.ui.resources.role_change
import com.nadi2.client.ui.resources.role_computer_more
import com.nadi2.client.ui.resources.role_fallbacks_count
import com.nadi2.client.ui.resources.role_fallbacks_of
import com.nadi2.client.ui.resources.role_main_note
import com.nadi2.client.ui.resources.role_manage_model
import com.nadi2.client.ui.resources.role_manage_provider
import com.nadi2.client.ui.resources.role_needs_screen
import com.nadi2.client.ui.resources.role_options
import com.nadi2.client.ui.resources.role_remove
import com.nadi2.client.ui.resources.role_same_as_main
import com.nadi2.client.ui.resources.role_source_thinking
import com.nadi2.client.ui.resources.space_models_approval
import com.nadi2.client.ui.resources.space_models_approval_detail
import com.nadi2.client.ui.resources.space_models_computer
import com.nadi2.client.ui.resources.space_models_computer_detail
import com.nadi2.client.ui.resources.space_models_main
import com.nadi2.client.ui.resources.space_models_main_detail
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Leads from a model to the connection that runs it, and to the model's own limits there. */
class ManageModels(
    val connection: (id: String) -> ProviderConnection? = { null },
    val openProvider: (ProviderConnection) -> Unit = {},
    val openModel: (ProviderConnection, ProviderModel) -> Unit = { _, _ -> },
) {
    constructor(providers: ProvidersViewModel) : this({ providers.state.value.connection(it) }, providers::openConnection, providers::openModel)
}

internal val ModelRole.title: StringResource
    get() = when (this) {
        ModelRole.MAIN -> Res.string.space_models_main
        ModelRole.APPROVAL -> Res.string.space_models_approval
        ModelRole.COMPUTER -> Res.string.space_models_computer
    }

internal val ModelRole.detail: StringResource
    get() = when (this) {
        ModelRole.MAIN -> Res.string.space_models_main_detail
        ModelRole.APPROVAL -> Res.string.space_models_approval_detail
        ModelRole.COMPUTER -> Res.string.space_models_computer_detail
    }

/** One role: its model, the menu of it, and the fallbacks when they are open. [extra] comes before the model on a computer. */
@Composable
internal fun RoleSetting(viewModel: SpaceModelsViewModel, state: SpaceModelsUiState, role: ModelRole, manage: ManageModels, extra: @Composable () -> Unit = {}, onComputer: (() -> Unit)? = null) {
    val setting = state.roles[role]
    val models = setting?.models?.chosen
    val desktop = Nadi2Theme.isDesktop
    var open by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<ModelTarget?>(null) }
    val pick: @Composable (ModelTarget) -> Unit = { target -> if (picking == target) RolePicker(viewModel, state, role, target) { picking = null } }
    val addFallback = {
        open = true
        picking = ModelTarget.Backup(models?.backups.orEmpty().size)
    }
    val menu: @Composable (BotModel, ModelTarget) -> Unit = { model, target ->
        ModelMenu(
            state, role, model, manage,
            onAdd = addFallback.takeIf { target == ModelTarget.Main && models?.canAddBackup == true },
            onThinking = { if (target is ModelTarget.Backup) viewModel.setFallbackThinking(role, target.index, it) else viewModel.setThinking(role, it) },
            onRemove = { viewModel.removeMain(role) }.takeIf { target == ModelTarget.Main && models?.main != null },
            onComputer = onComputer.takeIf { target == ModelTarget.Main },
            chosen = target != ModelTarget.Main || models?.main != null,
        )
    }
    // The server's own model has a menu too, for the fallbacks behind it.
    val running = models?.main ?: setting?.models?.serverDefault
    val pill: @Composable () -> Unit = { if (models != null && models.backups.isNotEmpty()) FallbacksPill(models.backups.size, open) { open = !open } }
    Column {
        if (desktop) {
            Row(
                Modifier.heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(start = Nadi2Spacing.lg, end = 10.dp, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                RoleTitle(role)
                extra()
                if (setting != null) {
                    Box {
                        RoleModel(state, role) { picking = ModelTarget.Main }
                        pick(ModelTarget.Main)
                    }
                    pill()
                    running?.let { menu(it, ModelTarget.Main) }
                }
            }
        } else {
            Row(
                Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                RoleTitle(role)
                pill()
            }
            if (setting != null) {
                Box {
                    RoleModel(state, role, onClick = { picking = ModelTarget.Main }) { running?.let { menu(it, ModelTarget.Main) } }
                    pick(ModelTarget.Main)
                }
            }
        }
        if (models != null && open && (models.backups.isNotEmpty() || picking is ModelTarget.Backup)) {
            if (!desktop) HorizontalDivider(Modifier.padding(start = Nadi2Spacing.lg), thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
            Column(
                Modifier.padding(start = if (desktop) Nadi2Spacing.lg else 0.dp, end = if (desktop) Nadi2Spacing.lg else 0.dp, top = if (desktop) 0.dp else 10.dp, bottom = Nadi2Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 0.dp),
            ) {
                Text(stringResource(Res.string.role_fallbacks_of, models.backups.size, models.maxBackups), Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
                models.backups.forEachIndexed { index, fallback ->
                    val target = ModelTarget.Backup(index)
                    Box {
                        FallbackRow(
                            state, role, fallback, index, models.backups.lastIndex,
                            onOpen = { picking = target },
                            onMove = { viewModel.moveFallback(role, index, index + it) },
                            onRemove = { viewModel.removeFallback(role, index) },
                            menu = { menu(fallback, target) },
                        )
                        pick(target)
                    }
                }
                if (models.canAddBackup) {
                    Box {
                        AddFallback(addFallback)
                        pick(ModelTarget.Backup(models.backups.size))
                    }
                }
            }
        }
        setting?.notice?.takeIf { picking == null }?.let { ErrorLine(it.text(), Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = 10.dp)) }
    }
}

@Composable
internal fun RowScope.RoleTitle(role: ModelRole) = Column(Modifier.weight(1f)) {
    Text(stringResource(role.title), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
    Text(stringResource(role.detail), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

/** The levels a main model can think at, empty when it has no choice of them. The server leaves the other roles' to the model. */
private fun ModelCatalog.levelsOf(role: ModelRole, model: BotModel): List<String> =
    if (role != ModelRole.MAIN) emptyList() else find(model.provider, model.modelId)?.thinkingOptions(model.thinking).orEmpty()

/** The level's name; null is the model's own. */
@Composable
internal fun levelName(level: String?): String = if (level == null) stringResource(Res.string.bot_thinking_default) else thinkingName(level)

/** The models of every role by name: some of one role are in no other's list. */
private fun SpaceModelsUiState.catalogOf(role: ModelRole, model: BotModel): ModelCatalog {
    val own = options[role]
    return if (own?.find(model.provider, model.modelId) != null) own else catalog ?: own ?: ModelCatalog.EMPTY
}

/** What runs while nothing is chosen for [role]. */
@Composable
private fun SpaceModelsUiState.unchosen(role: ModelRole): String = when {
    role == ModelRole.COMPUTER -> stringResource(if (roles[ModelRole.MAIN]?.models?.seesImages == false) Res.string.role_needs_screen else Res.string.role_same_as_main)
    else -> roles[role]?.models?.serverDefault?.let { stringResource(Res.string.bot_model_default_named, catalogOf(role, it).nameOf(it)) } ?: stringResource(Res.string.bot_model_choose)
}

/** The role's model, which opens the picker. On a phone [trailing] is the model's menu. */
@Composable
private fun RoleModel(state: SpaceModelsUiState, role: ModelRole, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val model = state.roles[role]?.models?.chosen?.main
    val runs = state.roles[role]?.models?.serverDefault != null
    val change = stringResource(Res.string.role_change, stringResource(role.title))
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = change, onClick = onClick).heightIn(min = 56.dp).padding(start = Nadi2Spacing.lg, end = if (model == null && !runs) Nadi2Spacing.lg else 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        if (model == null) {
            val default = state.roles[role]?.models?.serverDefault
            if (role == ModelRole.COMPUTER) Nadi2Icon(Nadi2Icons.Monitor, 20.dp, colors.mutedForeground)
            else ModelLogo(default?.let { state.catalogOf(role, it).choiceOf(it.provider, it.modelId) }, 20.dp)
            Text(state.unchosen(role), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
            if (!runs) Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            trailing()
        } else {
            val catalog = state.catalogOf(role, model)
            val source = catalog.sourceOf(model)
            ModelLogo(catalog.choiceOf(model.provider, model.modelId), 20.dp)
            Column(Modifier.weight(1f)) {
                Text(catalog.nameOf(model), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (catalog.levelsOf(role, model).isEmpty()) source.fullName else stringResource(Res.string.role_source_thinking, source.fullName, levelName(model.thinking)),
                    color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            trailing()
        }
    }
}

/** The same at the end of a computer's row. */
@Composable
private fun RoleModel(state: SpaceModelsUiState, role: ModelRole, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val model = state.roles[role]?.models?.chosen?.main
    val change = stringResource(Res.string.role_change, stringResource(role.title))
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClickLabel = change, onClick = onClick).heightIn(min = 28.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (model == null) {
            Text(state.unchosen(role), color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1)
        } else {
            val catalog = state.catalogOf(role, model)
            ModelLogo(catalog.choiceOf(model.provider, model.modelId), 16.dp)
            Text(catalog.nameOf(model), Modifier.widthIn(max = 220.dp), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
            model.thinking?.takeIf { catalog.levelsOf(role, model).isNotEmpty() }?.let { Text(thinkingName(it), color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1) }
        }
        Nadi2Icon(Nadi2Icons.ChevronDown, 13.dp, colors.mutedForeground)
    }
}

@Composable
private fun FallbacksPill(count: Int, open: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    // Taller to the finger than it looks.
    Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = if (desktop) 24.dp else 44.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.hairline(colors.input, CircleShape).padding(horizontal = if (desktop) 10.dp else 12.dp, vertical = if (desktop) 3.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(pluralStringResource(Res.plurals.role_fallbacks_count, count, count), color = colors.foreground, style = (if (desktop) sized(12, 16) else sized(14, 19)).copy(fontWeight = FontWeight.Medium), maxLines = 1)
            Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, if (desktop) 12.dp else 14.dp, colors.foreground)
        }
    }
}

/** The ⋯ of a model: only what can be done to it. Its thinking levels take the menu's place when asked for. */
@Composable
private fun ModelMenu(state: SpaceModelsUiState, role: ModelRole, model: BotModel, manage: ManageModels, onAdd: (() -> Unit)?, onThinking: (String?) -> Unit, onRemove: (() -> Unit)?, onComputer: (() -> Unit)?, chosen: Boolean) {
    val catalog = state.catalogOf(role, model)
    val offered = if (chosen) catalog.levelsOf(role, model) else emptyList()
    val connection = catalog.sourceOf(model).credentialId?.let(manage.connection)
    val managed = connection?.models?.firstOrNull { it.id == model.modelId }
    if (onAdd == null && offered.isEmpty() && connection == null && onRemove == null && onComputer == null) return
    var open by remember { mutableStateOf(false) }
    var levels by remember { mutableStateOf(false) }
    val close = {
        open = false
        levels = false
    }
    val desktop = Nadi2Theme.isDesktop
    Box {
        Nadi2IconButton(
            Nadi2Icons.Ellipsis, stringResource(Res.string.role_options, catalog.nameOf(model)), { open = true },
            tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp, size = if (desktop) 28.dp else 44.dp, square = desktop,
        )
        Nadi2Dropdown(open, close, minWidth = if (desktop) 214.dp else 260.dp) {
            if (levels && offered.isNotEmpty()) {
                for (choice in listOf(null) + offered) DropdownChoice(levelName(choice), checked = choice == model.thinking, picks = true) {
                    close()
                    onThinking(choice)
                }
                return@Nadi2Dropdown
            }
            if (onAdd != null) DropdownChoice(stringResource(Res.string.role_add_fallback), Nadi2Icons.Plus) {
                close()
                onAdd()
            }
            if (onAdd != null && (offered.isNotEmpty() || connection != null)) MenuLine()
            if (offered.isNotEmpty()) MenuChoice(Nadi2Icons.Brain, stringResource(Res.string.bot_thinking), detail = levelName(model.thinking), opensMore = true) { levels = true }
            if (connection != null) {
                if (managed != null) DropdownChoice(stringResource(Res.string.role_manage_model), Nadi2Icons.SlidersHorizontal) {
                    close()
                    manage.openModel(connection, managed)
                }
                DropdownChoice(stringResource(Res.string.role_manage_provider), Nadi2Icons.Settings) {
                    close()
                    manage.openProvider(connection)
                }
            }
            if (onComputer != null) DropdownChoice(stringResource(Res.string.role_computer_more), Nadi2Icons.Monitor) {
                close()
                onComputer()
            }
            if (onRemove != null) DropdownChoice(stringResource(Res.string.role_remove), Nadi2Icons.Trash2, destructive = true, startsGroup = onAdd != null || offered.isNotEmpty() || connection != null || onComputer != null) {
                close()
                onRemove()
            }
        }
    }
}

@Composable
private fun FallbackRow(state: SpaceModelsUiState, role: ModelRole, model: BotModel, index: Int, last: Int, onOpen: () -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit, menu: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val catalog = state.catalogOf(role, model)
    val source = catalog.sourceOf(model)
    val name = catalog.nameOf(model)
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.control)
    Row(
        Modifier.fillMaxWidth()
            .then(if (desktop) Modifier.clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = if (desktop) 36.dp else 56.dp)
            .padding(start = if (desktop) 10.dp else Nadi2Spacing.lg, end = if (desktop) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 12.dp),
    ) {
        if (desktop) {
            Box(Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(colors.secondary), contentAlignment = Alignment.Center) { Text("${index + 1}", color = colors.mutedForeground, style = sized(12, 16)) }
            ModelLogo(catalog.choiceOf(model.provider, model.modelId), 15.dp)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f, fill = false), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(source.fullName, color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1)
            }
        } else {
            Text("${index + 1}", Modifier.width(10.dp), color = colors.mutedForeground, style = Nadi2Theme.type.body)
            Column(Modifier.weight(1f)) {
                Text(name, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(source.fullName, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowButton(Nadi2Icons.ArrowUp, stringResource(Res.string.backups_up, name), enabled = index > 0) { onMove(-1) }
            RowButton(Nadi2Icons.ArrowDown, stringResource(Res.string.backups_down, name), enabled = index < last) { onMove(1) }
            if (desktop) menu()
            RowButton(Nadi2Icons.X, stringResource(Res.string.backups_remove, name), onClick = onRemove)
        }
    }
}

@Composable
private fun AddFallback(onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val ink = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.link
    Row(
        Modifier.clip(RoundedCornerShape(if (desktop) 6.dp else 0.dp)).clickable(role = Role.Button, onClick = onClick).then(if (desktop) Modifier else Modifier.fillMaxWidth())
            .heightIn(min = if (desktop) 30.dp else 48.dp).padding(horizontal = if (desktop) 8.dp else Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Nadi2Icon(Nadi2Icons.Plus, if (desktop) 14.dp else 18.dp, ink)
        Text(stringResource(Res.string.role_add_fallback), color = ink, style = Nadi2Theme.type.body.copy(fontWeight = if (desktop) FontWeight.Normal else FontWeight.Medium))
    }
}

/** The bots' own picker, for the model or one fallback of a role. */
@Composable
private fun RolePicker(viewModel: SpaceModelsViewModel, state: SpaceModelsUiState, role: ModelRole, target: ModelTarget, onDismiss: () -> Unit) {
    LaunchedEffect(viewModel, role) { viewModel.readOptions(role) }
    DisposableEffect(viewModel) {
        viewModel.setPicking(true)
        onDispose { viewModel.setPicking(false) }
    }
    val setting = state.roles[role] ?: return
    val models = setting.models.chosen
    val isMain = target == ModelTarget.Main
    val selected = if (target is ModelTarget.Backup) models.backups.getOrNull(target.index) else models.main
    // Only a role that runs on something by itself can go back to it.
    val offersDefault = isMain && (role == ModelRole.COMPUTER || role == ModelRole.APPROVAL && setting.models.serverDefault != null)
    val picker = ModelPickerState(
        state.options[role] ?: ModelCatalog.EMPTY,
        inUse = (listOfNotNull(models.main) + models.backups).mapTo(LinkedHashSet()) { it.provider },
        selected = selected,
        offersDefault = offersDefault,
        onDefault = offersDefault && models.main == null,
        taken = if (isMain) emptyList() else (listOfNotNull(models.main ?: setting.models.serverDefault) + models.backups).filterNot { it == selected },
        thinking = selected?.thinking,
        problem = setting.notice,
        defaultLabel = if (role == ModelRole.COMPUTER) state.unchosen(role) else null,
        offersThinking = role == ModelRole.MAIN,
        namesDefaultThinking = true,
        thinkingOnDefault = false,
        note = if (isMain && role == ModelRole.MAIN) stringResource(Res.string.role_main_note) else null,
    )
    val actions = ModelPickerActions(
        onModel = { model, credentialId -> if (target is ModelTarget.Backup) viewModel.setFallback(role, target.index, model, credentialId) else viewModel.setMain(role, model, credentialId) },
        onDefault = { viewModel.useDefault(role) },
        onThinking = {
            val level = it.ifEmpty { null }
            if (target is ModelTarget.Backup) viewModel.setFallbackThinking(role, target.index, level) else viewModel.setThinking(role, level)
        },
        onConnected = { viewModel.readOptions(role) },
    )
    ModelPicker(picker, actions, onDismiss)
}
