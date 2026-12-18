package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.defaultThinking
import com.nadi2.client.data.bots.thinkingOptions
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.backups_default
import com.nadi2.client.ui.resources.backups_default_body
import com.nadi2.client.ui.resources.backups_default_unnamed
import com.nadi2.client.ui.resources.backups_down
import com.nadi2.client.ui.resources.backups_empty
import com.nadi2.client.ui.resources.backups_empty_body
import com.nadi2.client.ui.resources.backups_help
import com.nadi2.client.ui.resources.backups_limit
import com.nadi2.client.ui.resources.backups_none
import com.nadi2.client.ui.resources.backups_remove
import com.nadi2.client.ui.resources.backups_thinking
import com.nadi2.client.ui.resources.backups_title
import com.nadi2.client.ui.resources.backups_up
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_model_choose
import com.nadi2.client.ui.resources.bot_model_default
import com.nadi2.client.ui.resources.bot_model_default_named
import com.nadi2.client.ui.resources.bot_model_in_account
import com.nadi2.client.ui.resources.bot_models_add
import com.nadi2.client.ui.resources.models_load_failed
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The profile's Model section: the bot's model, and in a card of its own how many backups it has. */
@Composable
internal fun BotModelSection(viewModel: BotModelsViewModel, state: BotModelsUiState, botName: String, onOpenBackups: () -> Unit) {
    val colors = Nadi2Theme.colors
    var picking by remember { mutableStateOf(false) }
    val models = state.models
    Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 8.dp else 10.dp)) {
        Box {
            SettingsSection(null) {
                custom { ModelSettingRow(state.catalog, models?.main, known = models != null, onClick = { picking = true }) }
            }
            if (picking) BotModelPicker(viewModel, state, botName, ModelTarget.Main, onDismiss = { picking = false })
        }
        SettingsSection(null) {
            custom {
                SettingLine(onClick = onOpenBackups) {
                    Nadi2Icon(Nadi2Icons.ArrowLeftRight, 18.dp, colors.mutedForeground)
                    Text(stringResource(Res.string.backups_title), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body)
                    Text(
                        when {
                            models == null -> ""
                            models.followsDefault -> stringResource(Res.string.bot_model_default)
                            models.backups.isEmpty() -> stringResource(Res.string.backups_none)
                            else -> models.backups.size.toString()
                        },
                        color = colors.mutedForeground,
                        style = Nadi2Theme.type.secondary,
                    )
                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                }
            }
        }
        ModelProblem(state, viewModel::load)
    }
}

/** "Model" over the account and name of [main], or of the default when it is null. */
@Composable
internal fun ModelSettingRow(catalog: ModelCatalog, main: BotModel?, known: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    SettingLine(onClick) {
        Nadi2Icon(Nadi2Icons.Cpu, 18.dp, colors.mutedForeground)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(Res.string.bot_model), color = colors.foreground, style = Nadi2Theme.type.body)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val account = if (main == null) catalog.default?.accountId else catalog.accountIdOf(main)
                if (known && account != null) AccountMark(account, catalog.accounts.firstOrNull { it.id == account }?.name ?: account, 14.dp)
                Text(
                    when {
                        !known -> ""
                        main == null -> (catalog.default?.name ?: catalog.defaultModel)?.let { stringResource(Res.string.bot_model_default_named, it) } ?: stringResource(Res.string.bot_model_default)
                        else -> stringResource(Res.string.bot_model_in_account, catalog.accountNameOf(main), catalog.nameOf(main))
                    },
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Nadi2Icon(Nadi2Icons.ChevronDown, 15.dp, colors.faintForeground)
    }
}

internal fun ModelCatalog.nameOf(model: BotModel): String = find(model.provider, model.modelId)?.name ?: model.modelId

private fun ModelCatalog.accountIdOf(model: BotModel): String = find(model.provider, model.modelId)?.accountId ?: model.provider

private fun ModelCatalog.accountNameOf(model: BotModel): String =
    accountOf(model.provider, model.modelId)?.name ?: ModelChoice(model.provider, model.modelId, model.modelId, recommended = false).providerName

@Composable
private fun SettingLine(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
            .padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Why the models could not be loaded, with Try again, or why a change was put back. */
@Composable
private fun ModelProblem(state: BotModelsUiState, onRetry: () -> Unit) {
    when {
        state.notice != null -> Text(state.notice.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
        state.models == null && state.error != null -> RetryLine(stringResource(Res.string.models_load_failed), onRetry)
    }
}

/**
 * The Backup models page: the models tried in order when the bot's own fails, each with its
 * thinking level. A bot on the default has none of its own and is offered a model first.
 */
@Composable
internal fun BackupModelsContent(viewModel: BotModelsViewModel, state: BotModelsUiState, botName: String) {
    val models = state.models
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 18.dp else 22.dp)) {
        when {
            models == null -> if (state.error == null) Spinner()
            models.followsDefault -> DefaultBackups(viewModel, state, botName)
            else -> OwnBackups(viewModel, state, models, botName)
        }
        ModelProblem(state, viewModel::load)
    }
}

@Composable
private fun DefaultBackups(viewModel: BotModelsViewModel, state: BotModelsUiState, botName: String) {
    var picking by remember { mutableStateOf(false) }
    Blank(
        state.modelName?.let { stringResource(Res.string.backups_default, it) } ?: stringResource(Res.string.backups_default_unnamed),
        stringResource(Res.string.backups_default_body, botName),
    ) {
        Spacer(Modifier.height(Nadi2Spacing.md))
        Box {
            val desktop = Nadi2Theme.isDesktop
            Nadi2Button(
                stringResource(Res.string.bot_model_choose), { picking = true },
                variant = if (desktop) ButtonVariant.OUTLINE else ButtonVariant.SECONDARY,
                size = if (desktop) ButtonSize.DEFAULT else ButtonSize.SMALL,
            )
            if (picking) BotModelPicker(viewModel, state, botName, ModelTarget.Main, onDismiss = { picking = false })
        }
    }
}

@Composable
private fun OwnBackups(viewModel: BotModelsViewModel, state: BotModelsUiState, models: BotModels, botName: String) {
    // The backup the picker is open for; one past the last adds one.
    var picking by remember { mutableStateOf<Int?>(null) }
    if (models.backups.isEmpty()) {
        Blank(stringResource(Res.string.backups_empty), stringResource(Res.string.backups_empty_body, state.modelName.orEmpty(), botName))
    }
    SettingsSection(null, footer = stringResource(if (models.backups.isEmpty()) Res.string.backups_limit else Res.string.backups_help)) {
        models.backups.forEachIndexed { index, backup ->
            custom {
                Box {
                    BackupRow(
                        index, backup, state.catalog,
                        last = index == models.backups.lastIndex,
                        onOpen = { picking = index },
                        onMove = { viewModel.moveBackup(index, index + it) },
                        onRemove = { viewModel.removeBackup(index) },
                    )
                    if (picking == index) BotModelPicker(viewModel, state, botName, ModelTarget.Backup(index), onDismiss = { picking = null })
                }
            }
        }
        if (models.canAddBackup) {
            custom {
                Box {
                    AddBackupRow { picking = models.backups.size }
                    if (picking == models.backups.size) BotModelPicker(viewModel, state, botName, ModelTarget.Backup(models.backups.size), onDismiss = { picking = null })
                }
            }
        }
    }
}

@Composable
private fun BackupRow(index: Int, model: BotModel, catalog: ModelCatalog, last: Boolean, onOpen: () -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val choice = catalog.find(model.provider, model.modelId)
    val name = catalog.nameOf(model)
    val level = model.thinking ?: choice?.defaultThinking()?.takeIf { choice.thinkingOptions(null).isNotEmpty() }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(start = 14.dp, end = 8.dp, top = if (desktop) 9.dp else 8.dp, bottom = if (desktop) 9.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 9.dp else 10.dp),
    ) {
        Text("${index + 1}", Modifier.width(10.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        AccountMark(catalog.accountIdOf(model), catalog.accountNameOf(model), if (desktop) 18.dp else 22.dp)
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.foreground, style = (if (desktop) sized(13, 18) else sized(16, 21)).copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (level != null) {
                Text(
                    stringResource(Res.string.backups_thinking, thinkingName(level)),
                    color = colors.mutedForeground,
                    style = if (desktop) Nadi2Theme.type.caption else sized(13, 18),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row {
            RowButton(Nadi2Icons.ChevronUp, stringResource(Res.string.backups_up, name), enabled = index > 0) { onMove(-1) }
            RowButton(Nadi2Icons.ChevronDown, stringResource(Res.string.backups_down, name), enabled = !last) { onMove(1) }
            RowButton(Nadi2Icons.Trash2, stringResource(Res.string.backups_remove, name), onClick = onRemove)
        }
    }
}

/** Narrower than the app's icon buttons, so that three fit beside a model's name. */
@Composable
internal fun RowButton(icon: ImageVector, name: String, enabled: Boolean = true, onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Box(
        Modifier
            .size(if (desktop) 26.dp else 38.dp, if (desktop) 28.dp else 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name }
            .alpha(if (enabled) 1f else 0.25f),
        contentAlignment = Alignment.Center,
    ) { Nadi2Icon(icon, if (desktop) 16.dp else 20.dp, Nadi2Theme.colors.foreground) }
}

@Composable
private fun AddBackupRow(onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    SettingLine(onClick) {
        Nadi2Icon(Nadi2Icons.Plus, if (Nadi2Theme.isDesktop) 17.dp else 20.dp, colors.foreground)
        Text(stringResource(Res.string.bot_models_add), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
        Nadi2Icon(Nadi2Icons.ChevronsUpDown, 16.dp, colors.mutedForeground)
    }
}

/** The page with nothing of the bot's own on it: what that means, and [action]. */
@Composable
private fun Blank(title: String, body: String, action: @Composable () -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(
        Modifier.fillMaxWidth().padding(horizontal = if (desktop) 12.dp else 20.dp).padding(top = if (desktop) 30.dp else 36.dp, bottom = if (desktop) 24.dp else 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(Nadi2Icons.ArrowLeftRight, 22.dp, colors.mutedForeground)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            title,
            Modifier.semantics { heading() },
            color = colors.foreground,
            style = (if (desktop) sized(14, 20) else sized(17, 22)).copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
        )
        Text(body, Modifier.widthIn(max = 290.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        action()
    }
}
