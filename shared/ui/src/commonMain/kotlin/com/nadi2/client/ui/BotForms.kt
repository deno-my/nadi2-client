package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.InstructionVersion
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.data.bots.savedThinking
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_archive
import com.nadi2.client.ui.resources.bot_busy
import com.nadi2.client.ui.resources.bot_colour
import com.nadi2.client.ui.resources.bot_description
import com.nadi2.client.ui.resources.bot_description_placeholder
import com.nadi2.client.ui.resources.bot_history
import com.nadi2.client.ui.resources.bot_instructions
import com.nadi2.client.ui.resources.bot_instructions_placeholder
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_name
import com.nadi2.client.ui.resources.bot_reload
import com.nadi2.client.ui.resources.bot_shape
import com.nadi2.client.ui.resources.bot_thinking_high
import com.nadi2.client.ui.resources.bot_thinking_low
import com.nadi2.client.ui.resources.bot_thinking_medium
import com.nadi2.client.ui.resources.bot_thinking_off
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What the bot form can do. [onArchive] is set when editing, for the Archive bot row. */
@Immutable
class BotFormActions(
    val onColor: (String) -> Unit = {},
    val onShape: (BotShape) -> Unit = {},
    val onPhoto: (String?) -> Unit = {},
    val onProblem: (BotMessage) -> Unit = {},
    val onModel: (ModelChange.To?) -> Unit = {},
    val onThinking: (String?) -> Unit = {},
    /** A provider was connected from the model picker. */
    val onReloadModels: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onArchive: (() -> Unit)? = null,
    /** The bot's earlier instructions, and what puts one back; null where the person may not change the bot. */
    val history: List<InstructionVersion> = emptyList(),
    val onRestore: ((InstructionVersion) -> Unit)? = null,
    /** Brings in instructions that were changed elsewhere. */
    val onReload: () -> Unit = {},
)

/**
 * The bot form in a dialog (computer) or a sheet (phone): New bot when [avatarId] is null, else
 * Edit bot for that bot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotFormHost(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    actions: BotFormActions,
    /** Set for a new bot; an existing bot's models are changed in its profile. */
    models: NewBotModels? = null,
) {
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(actions.onDismiss) { BotFormCard(title, confirmLabel, form, avatarId, actions, models) }
    } else {
        Nadi2BottomSheet(actions.onDismiss) { BotFormSheetContent(title, confirmLabel, form, avatarId, actions) }
    }
}

/**
 * The bot form as a desktop dialog, as in mockup 08: the photo, the name, shape and colour, the
 * instructions and for a new bot its model; editing adds Archive bot. Cancel and the action close it.
 */
@Composable
fun BotFormCard(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    actions: BotFormActions,
    models: NewBotModels? = null,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    var history by rememberSaveable { mutableStateOf(false) }
    DialogSurface(modifier.padding(vertical = Nadi2Spacing.lg), width = 484.dp) {
        if (history) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), { history = false }, Modifier.padding(end = Nadi2Spacing.xs), tint = colors.mutedForeground, square = true)
                Text(stringResource(Res.string.bot_history), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
                CloseButton(actions.onDismiss)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = Nadi2Spacing.lg)) {
                InstructionVersions(actions) { history = false }
            }
            return@DialogSurface
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            CloseButton(actions.onDismiss)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            FormPhoto(form, avatarId, actions, 84.dp, Modifier.padding(top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions)
            FormDescription(form)
            FormInstructions(form, actions) { history = true }
            if (models != null) FormModel(form, models, actions)
            actions.onArchive?.let { ArchiveRow(it, form.busy) }
        }
        // Outside the scroll, so a failed save is read next to the buttons.
        FormError(form, actions)
        HorizontalDivider(Modifier.padding(top = 20.dp, bottom = Nadi2Spacing.lg), thickness = Nadi2Layout.hairline, color = colors.border)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
            Nadi2Button(stringResource(Res.string.common_cancel), actions.onDismiss, variant = ButtonVariant.SECONDARY)
            Nadi2Button(if (form.busy) stringResource(Res.string.bot_busy, confirmLabel) else confirmLabel, actions.onConfirm, enabled = form.canSubmit)
        }
    }
}

/**
 * The bot form as a phone sheet: Cancel, the title and the action on top, as in mockup 08. A new
 * bot starts on the person's default model, which its profile can change.
 */
@Composable
fun BotFormSheetContent(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    actions: BotFormActions,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    var history by rememberSaveable { mutableStateOf(false) }
    if (history) {
        SheetPage(stringResource(Res.string.bot_history), onBack = { history = false }, onClose = actions.onDismiss) { InstructionVersions(actions) { history = false } }
        return
    }
    Column(modifier.fillMaxWidth().imePadding()) {
        SheetHeader(title, actions.onDismiss) {
            SheetAction(confirmLabel, form.canSubmit, actions.onConfirm)
        }
        // Up here, so a failed save is read right under the action that failed.
        Box(Modifier.padding(horizontal = 20.dp)) { FormError(form, actions) }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = Nadi2Spacing.xl)) {
            FormPhoto(form, avatarId, actions, 88.dp, Modifier.padding(top = Nadi2Spacing.lg))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions)
            FormDescription(form)
            FormInstructions(form, actions) { history = true }
            actions.onArchive?.let { ArchiveRow(it, form.busy) }
        }
    }
}

/** What a sheet does, as the words at the right of its header. */
@Composable
internal fun SheetAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Nadi2Spacing.sm, vertical = 10.dp),
        color = if (enabled) Nadi2Theme.colors.link else Nadi2Theme.colors.faintForeground,
        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
private fun FormPhoto(form: BotForm, avatarId: String?, actions: BotFormActions, size: Dp, modifier: Modifier) {
    BotPhotoField(form.photo, form.color, avatarId ?: NEW_BOT, form.logoAvatar, size, actions.onPhoto, actions.onProblem, modifier)
}

/** Stands for the id of a bot that has none yet, which picks its eyes. */
private const val NEW_BOT = "new-bot"

/**
 * The shape and the colour. A photo replaces both (the server keeps one picture for a bot), so they
 * are hidden while the form has one; Remove photo brings them back.
 */
@Composable
private fun FormChoices(form: BotForm, avatarId: String?, actions: BotFormActions) {
    if (form.photo != null) return
    val id = avatarId ?: NEW_BOT
    FormLabel(stringResource(Res.string.bot_shape))
    ShapeChoices(form.color, id, form.logoAvatar, actions.onShape)
    FormLabel(stringResource(Res.string.bot_colour))
    ColorChoices(form.color, id, form.logoAvatar, actions.onColor)
}

/** What the other bots read to know what this one is for. */
@Composable
private fun FormDescription(form: BotForm) {
    val description = form.description ?: return
    val label = stringResource(Res.string.bot_description)
    FormLabel(label)
    Nadi2TextField(description, stringResource(Res.string.bot_description_placeholder), singleLine = false, inputTransformation = InputTransformation.maxLength(MAX_DESCRIPTION), label = label)
}

private const val MAX_DESCRIPTION = 4_000

@Composable
private fun FormInstructions(form: BotForm, actions: BotFormActions, onHistory: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
        FormLabel(stringResource(Res.string.bot_instructions))
        if (actions.history.isNotEmpty()) LinkText(stringResource(Res.string.bot_history), onHistory, Modifier.padding(bottom = if (Nadi2Theme.isDesktop) Nadi2Spacing.sm else 0.dp))
    }
    Nadi2TextField(form.instructions, stringResource(Res.string.bot_instructions_placeholder), singleLine = false, minHeight = 96.dp)
}

/** What the New bot form needs to offer models. */
@Immutable
data class NewBotModels(val catalog: ModelCatalog)

/** The new bot's model, as its profile will show it, with the model picker. */
@Composable
private fun FormModel(form: BotForm, models: NewBotModels, actions: BotFormActions) {
    var picking by remember { mutableStateOf(false) }
    val model = form.model?.let { BotModel(it.provider, it.id, it.credentialId) }
    FormLabel(stringResource(Res.string.bot_model))
    Box {
        SettingsSection(null) {
            custom { ModelSettingRow(models.catalog, model, known = models.catalog !== ModelCatalog.EMPTY, onClick = { picking = true }) }
        }
        if (picking) {
            ModelPicker(
                ModelPickerState(models.catalog, setOfNotNull(model?.provider), model, onDefault = model == null, thinking = form.thinking, thinkingOnDefault = false),
                ModelPickerActions(
                    onModel = { choice, credentialId -> actions.onModel(ModelChange.To(choice.provider, choice.id, credentialId)) },
                    onDefault = { actions.onModel(null) },
                    onThinking = { level -> actions.onThinking(models.catalog.find(model?.provider, model?.modelId)?.savedThinking(level)) },
                    onConnected = actions.onReloadModels,
                ),
                onDismiss = { picking = false },
            )
        }
    }
}

/** The words for a thinking level; one the app does not offer is shown as the server names it. */
@Composable
internal fun thinkingName(level: String): String = when (level) {
    "off" -> stringResource(Res.string.bot_thinking_off)
    "low" -> stringResource(Res.string.bot_thinking_low)
    "medium" -> stringResource(Res.string.bot_thinking_medium)
    "high" -> stringResource(Res.string.bot_thinking_high)
    else -> level.replaceFirstChar { it.uppercase() }
}

/** Archive bot, under the form's fields as in the edit mockup. */
@Composable
private fun ArchiveRow(onArchive: () -> Unit, busy: Boolean) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        Modifier
            .padding(top = 20.dp)
            .fillMaxWidth()
            .clip(shape)
            .hairline(colors.cardOutline, shape)
            .clickable(enabled = !busy, role = Role.Button, onClick = onArchive)
            .heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
            .padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.Archive, 17.dp, colors.foreground)
        Text(stringResource(Res.string.bot_archive), color = colors.foreground, style = Nadi2Theme.type.body)
    }
}

@Composable
internal fun FormLabel(text: String) {
    Text(
        text,
        Modifier.padding(top = 18.dp, bottom = Nadi2Spacing.sm),
        color = Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.secondary,
    )
}

@Composable
private fun FormError(form: BotForm, actions: BotFormActions) {
    AnimatedVisibility(form.error != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
        Row(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(form.error?.text().orEmpty(), Modifier.weight(1f), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption, textAlign = TextAlign.Start)
            if (form.conflict) Nadi2Button(stringResource(Res.string.bot_reload), actions.onReload, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !form.busy)
        }
    }
}
