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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_archive
import com.nadi2.client.ui.resources.bot_busy
import com.nadi2.client.ui.resources.bot_colour
import com.nadi2.client.ui.resources.bot_name
import com.nadi2.client.ui.resources.bot_reload
import com.nadi2.client.ui.resources.bot_shape
import com.nadi2.client.ui.resources.bot_thinking_high
import com.nadi2.client.ui.resources.bot_thinking_low
import com.nadi2.client.ui.resources.bot_thinking_medium
import com.nadi2.client.ui.resources.bot_thinking_off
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
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onArchive: (() -> Unit)? = null,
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
) {
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(actions.onDismiss) { BotFormCard(title, confirmLabel, form, avatarId, actions) }
    } else {
        Nadi2BottomSheet(actions.onDismiss) { BotFormSheetContent(title, confirmLabel, form, avatarId, actions) }
    }
}

/**
 * The bot form as a desktop dialog: how the bot looks, which is its photo, name, shape and colour;
 * editing adds Archive bot. What it does is set in its profile. Cancel and the action close it.
 */
@Composable
fun BotFormCard(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    actions: BotFormActions,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    DialogSurface(modifier.padding(vertical = Nadi2Spacing.lg), width = 484.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            CloseButton(actions.onDismiss)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            FormPhoto(form, avatarId, actions, 84.dp, Modifier.padding(top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions)
            actions.onArchive?.let { ArchiveRow(it, form.busy) }
        }
        // Outside the scroll, so a failed save is read next to the buttons.
        FormError(form.error)
        HorizontalDivider(Modifier.padding(top = 20.dp, bottom = Nadi2Spacing.lg), thickness = Nadi2Layout.hairline, color = colors.border)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
            Nadi2Button(stringResource(Res.string.common_cancel), actions.onDismiss, variant = ButtonVariant.SECONDARY)
            Nadi2Button(if (form.busy) stringResource(Res.string.bot_busy, confirmLabel) else confirmLabel, actions.onConfirm, enabled = form.canSubmit)
        }
    }
}

/**
 * The bot form as a phone sheet: Cancel, the title and the action on top. A new bot starts on the
 * person's default model and with no instructions, which its profile can change.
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
    Column(modifier.fillMaxWidth().imePadding()) {
        SheetHeader(title, actions.onDismiss) {
            SheetAction(confirmLabel, form.canSubmit, actions.onConfirm)
        }
        // Up here, so a failed save is read right under the action that failed.
        Box(Modifier.padding(horizontal = 20.dp)) { FormError(form.error) }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = Nadi2Spacing.xl)) {
            FormPhoto(form, avatarId, actions, 88.dp, Modifier.padding(top = Nadi2Spacing.lg))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions)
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
    BotPhotoField(form.photo, form.color, avatarId ?: NEW_BOT, size, actions.onPhoto, actions.onProblem, modifier)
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
    ShapeChoices(form.color, id, actions.onShape)
    FormLabel(stringResource(Res.string.bot_colour))
    ColorChoices(form.color, id, actions.onColor)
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

/** Why a form was not saved, with Reload beside it where [onReload] can help. */
@Composable
internal fun FormError(error: BotMessage?, onReload: (() -> Unit)? = null, busy: Boolean = false) {
    AnimatedVisibility(error != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
        Row(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(error?.text().orEmpty(), Modifier.weight(1f), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption, textAlign = TextAlign.Start)
            if (onReload != null) Nadi2Button(stringResource(Res.string.bot_reload), onReload, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, enabled = !busy)
        }
    }
}
