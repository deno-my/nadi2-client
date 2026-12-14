package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.lookColor
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_archive
import com.nadi2.client.ui.resources.bot_busy
import com.nadi2.client.ui.resources.bot_colour
import com.nadi2.client.ui.resources.bot_colour_amber
import com.nadi2.client.ui.resources.bot_colour_blue
import com.nadi2.client.ui.resources.bot_colour_current
import com.nadi2.client.ui.resources.bot_colour_indigo
import com.nadi2.client.ui.resources.bot_colour_orange
import com.nadi2.client.ui.resources.bot_colour_pink
import com.nadi2.client.ui.resources.bot_colour_teal
import com.nadi2.client.ui.resources.bot_colour_violet
import com.nadi2.client.ui.resources.bot_instructions
import com.nadi2.client.ui.resources.bot_instructions_placeholder
import com.nadi2.client.ui.resources.bot_look
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_model_change
import com.nadi2.client.ui.resources.bot_model_main
import com.nadi2.client.ui.resources.bot_model_main_thinking
import com.nadi2.client.ui.resources.bot_model_more
import com.nadi2.client.ui.resources.bot_model_remove
import com.nadi2.client.ui.resources.bot_models
import com.nadi2.client.ui.resources.bot_models_add
import com.nadi2.client.ui.resources.bot_models_help
import com.nadi2.client.ui.resources.bot_name
import com.nadi2.client.ui.resources.bot_thinking
import com.nadi2.client.ui.resources.bot_thinking_high
import com.nadi2.client.ui.resources.bot_thinking_low
import com.nadi2.client.ui.resources.bot_thinking_medium
import com.nadi2.client.ui.resources.bot_thinking_off
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The names a screen reader gives the colours, in the order of [Nadi2Brand.botColorValues]. */
private val ColorNames: List<StringResource> = listOf(
    Res.string.bot_colour_teal,
    Res.string.bot_colour_amber,
    Res.string.bot_colour_indigo,
    Res.string.bot_colour_violet,
    Res.string.bot_colour_blue,
    Res.string.bot_colour_orange,
    Res.string.bot_colour_pink,
)

/** What the bot form can do. [onArchive] is set when editing, for the Archive bot row. */
@Immutable
class BotFormActions(
    val onColor: (String) -> Unit = {},
    val onLook: (Int) -> Unit = {},
    val onPhoto: (String?) -> Unit = {},
    val onProblem: (BotMessage) -> Unit = {},
    val onModel: (ModelChange.To?) -> Unit = {},
    val onThinking: (String?) -> Unit = {},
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
    catalog: ModelCatalog,
    avatarId: String?,
    actions: BotFormActions,
) {
    var choosingModel by remember { mutableStateOf(false) }
    val chooseModel = { choosingModel = true }
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(actions.onDismiss) { BotFormCard(title, confirmLabel, form, catalog, avatarId, actions, chooseModel) }
    } else {
        Nadi2BottomSheet(actions.onDismiss) { BotFormSheetContent(title, confirmLabel, form, catalog, avatarId, actions, chooseModel) }
    }
    if (choosingModel) {
        ModelPickerHost(
            catalog,
            chosen = form.model ?: ModelChange.Default,
            onChoose = { change ->
                choosingModel = false
                actions.onModel(change as? ModelChange.To)
            },
            onDismiss = { choosingModel = false },
        )
    }
}

/**
 * The bot form as a desktop dialog, as in mockup 08: the photo, the name, colour and look side by
 * side, the instructions and the models; editing adds Archive bot. Cancel and the action close it.
 */
@Composable
fun BotFormCard(
    title: String,
    confirmLabel: String,
    form: BotForm,
    catalog: ModelCatalog,
    avatarId: String?,
    actions: BotFormActions,
    onChooseModel: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    DialogSurface(modifier, width = 500.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            CloseButton(actions.onDismiss)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            FormPhoto(form, avatarId, actions, 76.dp, Modifier.padding(top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions, sideBySide = true)
            FormInstructions(form)
            FormModels(form, catalog, actions, onChooseModel)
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
 * The bot form as a phone sheet: Cancel, the title and the action on top, as in mockup 08. A new
 * bot leaves its model to the account's default; the model can be set when editing.
 */
@Composable
fun BotFormSheetContent(
    title: String,
    confirmLabel: String,
    form: BotForm,
    catalog: ModelCatalog,
    avatarId: String?,
    actions: BotFormActions,
    onChooseModel: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    Column(modifier.fillMaxWidth().imePadding()) {
        SheetHeader(title, actions.onDismiss) {
            Text(
                confirmLabel,
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = form.canSubmit, role = Role.Button, onClick = actions.onConfirm)
                    .padding(horizontal = Nadi2Spacing.sm, vertical = 10.dp),
                color = if (form.canSubmit) colors.link else colors.faintForeground,
                style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        // Up here, so a failed save is read right under the action that failed.
        Box(Modifier.padding(horizontal = 20.dp)) { FormError(form.error) }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = Nadi2Spacing.xl)) {
            FormPhoto(form, avatarId, actions, 88.dp, Modifier.padding(top = Nadi2Spacing.lg))
            FormLabel(stringResource(Res.string.bot_name))
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            FormChoices(form, avatarId, actions, sideBySide = false)
            FormInstructions(form)
            if (avatarId != null) FormModels(form, catalog, actions, onChooseModel)
            actions.onArchive?.let { ArchiveRow(it, form.busy) }
        }
    }
}

@Composable
private fun FormPhoto(form: BotForm, avatarId: String?, actions: BotFormActions, size: Dp, modifier: Modifier) {
    val id = avatarId ?: AvatarLooks[form.look ?: DEFAULT_LOOK].previewId
    BotPhotoField(form.photo, form.color, id, form.logoAvatar, size, actions.onPhoto, actions.onProblem, modifier)
}

/**
 * The colour, and for a new bot the look. A photo replaces both (the server keeps one picture
 * for a bot), so they are hidden while the form has one; Remove photo brings them back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormChoices(form: BotForm, avatarId: String?, actions: BotFormActions, sideBySide: Boolean) {
    if (form.photo != null) return
    val desktop = Nadi2Theme.isDesktop
    val colour: @Composable () -> Unit = {
        Column {
            FormLabel(stringResource(Res.string.bot_colour))
            // Wraps when a bot's own colour joins the seven, so no swatch is cut off on a phone.
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (desktop) 4.dp else 2.dp)) {
                form.colors.forEach { value ->
                    val index = Nadi2Brand.botColorValues.indexOfFirst { it.equals(value, ignoreCase = true) }
                    ColorSwatch(
                        color = botLook(value, value).color,
                        name = stringResource(ColorNames.getOrNull(index) ?: Res.string.bot_colour_current),
                        selected = value.equals(lookColor(form.color), ignoreCase = true),
                        onClick = { actions.onColor(value) },
                    )
                }
            }
        }
    }
    val look: @Composable () -> Unit = {
        Column {
            FormLabel(stringResource(Res.string.bot_look))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (desktop) 4.dp else Nadi2Spacing.sm)) {
                AvatarLooks.forEachIndexed { index, choice ->
                    LookTile(choice, form.color, selected = index == form.look, onClick = { actions.onLook(index) })
                }
            }
        }
    }
    val showLook = avatarId == null && form.look != null
    if (sideBySide && showLook) {
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xl)) {
            Box(Modifier.weight(1f)) { colour() }
            look()
        }
    } else {
        colour()
        if (showLook) look()
    }
}

@Composable
private fun FormInstructions(form: BotForm) {
    FormLabel(stringResource(Res.string.bot_instructions))
    Nadi2TextField(form.instructions, stringResource(Res.string.bot_instructions_placeholder), singleLine = false, minHeight = 96.dp)
}

/**
 * The Models card: the bot's model, numbered, with "Main" and its thinking level, and a menu to
 * change it, set the thinking or remove it; Add model when it follows the default.
 */
@Composable
private fun FormModels(form: BotForm, catalog: ModelCatalog, actions: BotFormActions, onChooseModel: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    FormLabel(stringResource(Res.string.bot_models))
    Column(Modifier.fillMaxWidth().clip(shape).hairline(colors.cardOutline, shape)) {
        val model = form.model
        if (model != null) {
            val label = catalog.find(model.provider, model.id)?.label ?: model.id
            ModelEntry(label, form.thinking, onChooseModel, actions)
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onChooseModel)
                    .heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
                    .padding(horizontal = Nadi2Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                Nadi2Icon(Nadi2Icons.Plus, 16.dp, colors.link)
                Text(stringResource(Res.string.bot_models_add), color = colors.link, style = Nadi2Theme.type.body)
            }
        }
    }
    Text(
        stringResource(Res.string.bot_models_help),
        Modifier.padding(top = Nadi2Spacing.sm),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.caption,
    )
}

@Composable
private fun ModelEntry(label: String, thinking: String?, onChange: () -> Unit, actions: BotFormActions) {
    val colors = Nadi2Theme.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) {
            Text("1", color = colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold))
        }
        Column(Modifier.weight(1f).padding(vertical = Nadi2Spacing.sm)) {
            Text(label, color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (thinking == null) stringResource(Res.string.bot_model_main) else stringResource(Res.string.bot_model_main_thinking, thinkingName(thinking)),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption,
            )
        }
        Box {
            Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.bot_model_more, label), { menu = true }, tint = colors.mutedForeground, iconSize = 18.dp)
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = colors.dialog) {
                MenuItem(stringResource(Res.string.bot_model_change), Nadi2Icons.Cpu) {
                    menu = false
                    onChange()
                }
                HorizontalDivider(color = colors.border)
                Text(
                    stringResource(Res.string.bot_thinking),
                    Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs).semantics { heading() },
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.caption,
                )
                ThinkingLevels.forEach { level ->
                    DropdownMenuItem(
                        text = { Text(thinkingName(level), color = colors.foreground, style = Nadi2Theme.type.body) },
                        onClick = {
                            menu = false
                            actions.onThinking(level)
                        },
                        modifier = Modifier.semantics { selected = level == thinking },
                        trailingIcon = if (level == thinking) ({ Nadi2Icon(Nadi2Icons.Check, 16.dp, colors.link) }) else null,
                    )
                }
                HorizontalDivider(color = colors.border)
                MenuItem(stringResource(Res.string.bot_model_remove), Nadi2Icons.Trash2, colors.destructive) {
                    menu = false
                    actions.onModel(null)
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, ink: Color = Nadi2Theme.colors.foreground, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = ink, style = Nadi2Theme.type.body) },
        leadingIcon = { Nadi2Icon(icon, 17.dp, ink) },
        onClick = onClick,
    )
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
private fun FormError(error: BotMessage?) {
    AnimatedVisibility(error != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
        Text(
            error?.text().orEmpty(),
            Modifier.fillMaxWidth().padding(top = Nadi2Spacing.md),
            color = Nadi2Theme.colors.destructive,
            style = Nadi2Theme.type.caption,
            textAlign = TextAlign.Start,
        )
    }
}

/** One colour of the palette: a filled circle, ringed when chosen. At least 44 points on touch. */
@Composable
private fun ColorSwatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val ring by animateColorAsState(if (selected) colors.foreground else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    val outer: Dp = if (desktop) 30.dp else Nadi2Layout.touchTarget
    Box(
        Modifier
            .size(outer)
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .border(2.dp, ring, CircleShape)
            .padding(if (desktop) 4.dp else 5.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/** One look: the body drawn in the chosen colour, on a soft tile when chosen. */
@Composable
private fun LookTile(look: AvatarLook, color: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val label = stringResource(look.label)
    val fill by animateColorAsState(if (selected) colors.secondary else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    val desktop = Nadi2Theme.isDesktop
    Box(
        Modifier
            .size(if (desktop) 36.dp else Nadi2Layout.touchTarget + 8.dp)
            .clip(RoundedCornerShape(if (desktop) 8.dp else Nadi2Radius.card))
            .background(fill)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BotAvatar(color, look.previewId, if (desktop) 26.dp else 34.dp)
    }
}
