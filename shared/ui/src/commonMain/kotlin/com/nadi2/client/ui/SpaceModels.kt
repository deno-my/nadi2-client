package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.models.MediaChoice
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.MediaModel
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.own_models_keep_many
import com.nadi2.client.ui.resources.own_models_keep_one
import com.nadi2.client.ui.resources.own_models_keep_two
import com.nadi2.client.ui.resources.role_same_as_main
import com.nadi2.client.ui.resources.space_models_none
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What Settings' Models has under the providers: the default models, the media models, and the bots with a model of their own. */
@Composable
internal fun SpaceModelsContent(viewModel: SpaceModelsViewModel, state: SpaceModelsUiState, manage: ManageModels = ManageModels()) {
    val desktop = Nadi2Theme.isDesktop
    var computerOpened by rememberSaveable { mutableStateOf(false) }
    val roles = ModelRole.entries.filter {
        when (it) {
            ModelRole.MAIN -> true
            ModelRole.APPROVAL -> state.fixed || state.approvesByModel
            ModelRole.COMPUTER -> state.fixed || computerOpened || state.computerMatters
        }
    }
    val setting: @Composable (ModelRole) -> Unit = { role ->
        val ownModels: @Composable () -> Unit = { if (desktop && role == ModelRole.MAIN && state.ownModels.isNotEmpty()) OwnModelsMenu(state.ownModels, viewModel::askToSwitch) }
        if (state.fixed) FixedRole(state, role, ownModels) else RoleSetting(viewModel, state, role, manage, ownModels, onComputer = { computerOpened = true }.takeIf { role == ModelRole.MAIN && ModelRole.COMPUTER !in roles })
    }
    if (desktop) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSection(stringResource(Res.string.space_models_default)) { for (role in roles) custom { setting(role) } }
            SwitchResult(state.result)
        }
    } else {
        SettingsSection(stringResource(Res.string.space_models_default)) { custom { setting(ModelRole.MAIN) } }
        if (state.ownModels.isNotEmpty() || state.result != null) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.ownModels.isNotEmpty()) {
                val use = stringResource(Res.string.own_models_use_default)
                val link = Nadi2Theme.colors.link
                val footer = pluralStringResource(Res.plurals.own_models_count, state.ownModels.size, state.ownModels.size, state.ownModels.joinToString(", ") { it.name })
                SettingsSection(stringResource(Res.string.own_models_section), footer = footer) { row(use, titleColor = link, onClick = viewModel::askToSwitch) }
            }
            SwitchResult(state.result)
        }
        for (role in roles - ModelRole.MAIN) SettingsSection(null) { custom { setting(role) } }
    }
    if (state.error != null) RetryLine(state.error.text(), viewModel::retry)
    MediaSettings(state, viewModel::setMedia)
    if (state.confirming) Nadi2Dialog(viewModel::cancelSwitch) {
        ConfirmContent(
            pluralStringResource(Res.plurals.own_models_confirm_title, state.ownModels.size, state.ownModels.size),
            stringResource(Res.string.own_models_confirm_body),
            stringResource(Res.string.own_models_confirm),
            onConfirm = viewModel::switchToDefault, onDismiss = viewModel::cancelSwitch, busy = state.busy,
        )
    }
}

/**
 * Screen work runs on the main model unless it cannot see images, so the computer-use model matters
 * only then or once one is chosen. A main model the server could not check may not see either.
 */
internal val SpaceModelsUiState.computerMatters: Boolean
    get() {
        val computer = roles[ModelRole.COMPUTER]?.models?.chosen
        if (computer?.main != null || computer?.backups.orEmpty().isNotEmpty()) return true
        val main = roles[ModelRole.MAIN]?.models ?: return false
        return (main.chosen.main ?: main.serverDefault) != null && main.seesImages != true
    }

/** A role on a server that cannot change it: the main model is named, and the others are to come. */
@Composable
private fun FixedRole(state: SpaceModelsUiState, role: ModelRole, extra: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val model = state.catalog?.default.takeIf { role == ModelRole.MAIN }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        RoleTitle(role)
        extra()
        if (model != null) AccountMark(model.accountId, model.providerName, 16.dp)
        Text(
            model?.name ?: stringResource(if (role == ModelRole.MAIN) Res.string.space_models_main_unset else Res.string.coming_soon_title),
            Modifier.widthIn(max = 220.dp),
            color = if (model == null) colors.mutedForeground else colors.foreground,
            style = Nadi2Theme.type.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The image and video models, each shown once one of the person's connections makes them. */
@Composable
private fun MediaSettings(state: SpaceModelsUiState, onChoose: (MediaKind, MediaModel?) -> Unit) {
    val media = state.media ?: return
    val kinds = MediaKind.entries.filter { media[it].options.isNotEmpty() }.ifEmpty { return }
    val titles = kinds.associateWith { stringResource(if (it == MediaKind.IMAGE) Res.string.space_models_image else Res.string.space_models_video) }
    val notice: @Composable () -> Unit = { state.mediaNotice?.let { ErrorLine(it.text()) } }
    if (Nadi2Theme.isDesktop) {
        Column {
            SettingsSection(stringResource(Res.string.space_models_media)) {
                for (kind in kinds) row(titles.getValue(kind), trailing = SettingsTrailing.Custom { MediaField(media[kind], titles.getValue(kind)) { onChoose(kind, it) } })
            }
            notice()
        }
    } else {
        for (kind in kinds) SettingsSection(titles.getValue(kind)) { custom { MediaRow(media[kind], titles.getValue(kind)) { onChoose(kind, it) } } }
        notice()
    }
}

private val MediaModel.key: String get() = "$credentialId $modelId"

/** What runs while no model is chosen, as the server says. */
@Composable
private fun MediaChoice.emptyLabel(): String = stringResource(if (usesMainModel) Res.string.role_same_as_main else Res.string.space_models_none)

/** The models, after the choice of none. */
@Composable
private fun MediaChoice.toOptions() = listOf(SelectOption("", emptyLabel())) + options.map { SelectOption(it.key, it.label, it.connectionLabel) }

private fun MediaChoice.find(key: String) = options.firstOrNull { it.key == key }

@Composable
private fun MediaField(choice: MediaChoice, title: String, onChoose: (MediaModel?) -> Unit) =
    SelectField(title, choice.toOptions(), choice.chosen?.key.orEmpty(), { onChoose(choice.find(it)) }, Modifier.width(270.dp))

@Composable
private fun MediaRow(choice: MediaChoice, title: String, onChoose: (MediaModel?) -> Unit) = Box {
    val colors = Nadi2Theme.colors
    val chosen = choice.chosen
    var open by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.DropdownList, onClickLabel = title) {
            query.clearText()
            open = true
        }.heightIn(min = 56.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(chosen?.label ?: choice.emptyLabel(), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (chosen != null) Text(chosen.connectionLabel, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
    SelectMenu(open, query, choice.toOptions(), chosen?.key.orEmpty(), { onChoose(choice.find(it)) }, onClose = { open = false }, stringResource(Res.string.models_search))
}

/** A computer's count of the bots with their own model, which opens their names and the way back to the main model. */
@Composable
private fun OwnModelsMenu(bots: List<OwnModelBot>, onSwitch: () -> Unit) = Box {
    val colors = Nadi2Theme.colors
    val title = stringResource(Res.string.own_models_title)
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { open = true }.semantics { contentDescription = title }.heightIn(min = 28.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Nadi2Icon(Nadi2Icons.Bot, 14.dp, colors.mutedForeground)
        Text("${bots.size}", color = colors.mutedForeground, style = sized(13, 18))
    }
    Nadi2Dropdown(open, { open = false }, minWidth = 240.dp) {
        Text(title, Modifier.padding(horizontal = 6.dp, vertical = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        for (bot in bots) Text(bot.name, Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp), color = colors.foreground, style = sized(13, 18), maxLines = 1, overflow = TextOverflow.Ellipsis)
        DropdownChoice(stringResource(Res.string.own_models_use_main), startsGroup = true) {
            open = false
            onSwitch()
        }
    }
}

@Composable
private fun SwitchResult(result: OwnModelsResult?) {
    if (result == null) return
    if (result.switched > 0) {
        Text(
            pluralStringResource(Res.plurals.own_models_done, result.switched, result.switched),
            Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.secondary,
        )
    }
    if (result.failed.isNotEmpty()) ErrorLine(stringResource(Res.string.own_models_failed, result.failed.joinToString(", ")))
}

private const val NOTICE_MS = 10_000L

/**
 * Over the bottom of Models after the main model changed: which bots keep their own, and the way to
 * put them on it. It goes by itself, and when the page does.
 */
@Composable
internal fun KeepOwnNotice(viewModel: SpaceModelsViewModel, state: SpaceModelsUiState, modifier: Modifier = Modifier) {
    DisposableEffect(viewModel) { onDispose { viewModel.dismissKeepOwn() } }
    val bots = state.keepOwn.takeUnless { state.picking || it.isEmpty() } ?: return
    LaunchedEffect(bots) {
        delay(NOTICE_MS)
        viewModel.dismissKeepOwn()
    }
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val text = when (bots.size) {
        1 -> stringResource(Res.string.own_models_keep_one, bots[0].name)
        2 -> stringResource(Res.string.own_models_keep_two, bots[0].name, bots[1].name)
        else -> stringResource(Res.string.own_models_keep_many, bots.joinToString(", ") { it.name })
    }
    Row(
        modifier.padding(Nadi2Spacing.lg).then(if (desktop) Modifier.widthIn(max = 560.dp) else Modifier.fillMaxWidth())
            .clip(RoundedCornerShape(14.dp)).background(colors.primary).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.sm, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Text(
            text,
            Modifier.weight(1f, fill = !desktop).padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.primaryForeground, style = Nadi2Theme.type.secondary, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = viewModel::useMainModel).heightIn(min = if (desktop) 32.dp else 44.dp).padding(horizontal = Nadi2Spacing.sm),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(Res.string.own_models_use_main), color = colors.primaryForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1) }
    }
}
