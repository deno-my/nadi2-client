package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelChoice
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
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What Settings' Models has under the providers: the default models, the media models, and the bots with a model of their own. */
@Composable
internal fun SpaceModelsContent(viewModel: SpaceModelsViewModel, state: SpaceModelsUiState) {
    val desktop = Nadi2Theme.isDesktop
    val soon = comingSoon()
    val main = stringResource(Res.string.space_models_main)
    val mainDetail = stringResource(Res.string.space_models_main_detail)
    val approval = stringResource(Res.string.space_models_approval)
    val approvalDetail = stringResource(Res.string.space_models_approval_detail)
    val computer = stringResource(Res.string.space_models_computer)
    val computerDetail = stringResource(Res.string.space_models_computer_detail)
    if (desktop) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSection(stringResource(Res.string.space_models_default)) {
                row(main, subtitle = mainDetail, trailing = SettingsTrailing.Custom {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                        if (state.ownModels.isNotEmpty()) OwnModelsMenu(state.ownModels, viewModel::askToSwitch)
                        if (state.catalog != null) MainModel(state.catalog.default)
                    }
                })
                row(approval, subtitle = approvalDetail, trailing = soon)
                row(computer, subtitle = computerDetail, trailing = soon)
            }
            SwitchResult(state.result)
        }
    } else {
        val model = state.catalog?.default
        val unset = stringResource(Res.string.space_models_main_unset)
        SettingsSection(stringResource(Res.string.space_models_default)) {
            row(main, subtitle = mainDetail)
            if (model != null) row(model.label, subtitle = model.providerName, leading = { ProviderTile(model.accountId, model.providerName, 36.dp) })
            else if (state.catalog != null) row(unset)
        }
        if (state.ownModels.isNotEmpty() || state.result != null) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.ownModels.isNotEmpty()) {
                val use = stringResource(Res.string.own_models_use_default)
                val link = Nadi2Theme.colors.link
                val footer = pluralStringResource(Res.plurals.own_models_count, state.ownModels.size, state.ownModels.size, state.ownModels.joinToString(", ") { it.name })
                SettingsSection(stringResource(Res.string.own_models_section), footer = footer) { row(use, titleColor = link, onClick = viewModel::askToSwitch) }
            }
            SwitchResult(state.result)
        }
        SettingsSection(null) {
            row(approval, subtitle = approvalDetail, trailing = soon)
            row(computer, subtitle = computerDetail, trailing = soon)
        }
    }
    val image = stringResource(Res.string.space_models_image)
    val video = stringResource(Res.string.space_models_video)
    SettingsSection(stringResource(Res.string.space_models_media)) {
        row(image, trailing = soon)
        row(video, trailing = soon)
    }
    if (state.confirming) Nadi2Dialog(viewModel::cancelSwitch) {
        ConfirmContent(
            pluralStringResource(Res.plurals.own_models_confirm_title, state.ownModels.size, state.ownModels.size),
            stringResource(Res.string.own_models_confirm_body),
            stringResource(Res.string.own_models_confirm),
            onConfirm = viewModel::switchToDefault, onDismiss = viewModel::cancelSwitch, busy = state.busy,
        )
    }
}

/** The main model's account and name, at the end of a computer's row. It is only shown: the App API cannot change it yet. */
@Composable
private fun MainModel(model: ModelChoice?) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    val colors = Nadi2Theme.colors
    if (model != null) ProviderTile(model.accountId, model.providerName, 20.dp)
    Text(
        model?.label ?: stringResource(Res.string.space_models_main_unset),
        Modifier.widthIn(max = 260.dp),
        color = if (model == null) colors.mutedForeground else colors.foreground,
        style = Nadi2Theme.type.control,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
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
