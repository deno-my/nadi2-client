package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.SearchField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.ui.components.BotAvatar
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
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.botColor
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_profile_title
import com.nadi2.client.ui.resources.bot_load_failed
import com.nadi2.client.ui.resources.bot_message
import com.nadi2.client.ui.resources.bot_edit
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_model_default
import com.nadi2.client.ui.resources.bot_model_account_default
import com.nadi2.client.ui.resources.bot_instructions
import com.nadi2.client.ui.resources.bot_instructions_empty
import com.nadi2.client.ui.resources.bot_edit_instructions
import com.nadi2.client.ui.resources.bot_apps
import com.nadi2.client.ui.resources.bot_apps_connect
import com.nadi2.client.ui.resources.bot_apps_connect_detail
import com.nadi2.client.ui.resources.bot_notifications
import com.nadi2.client.ui.resources.bot_edit_title
import com.nadi2.client.ui.resources.bot_save
import com.nadi2.client.ui.resources.bot_new_title
import com.nadi2.client.ui.resources.bot_create
import com.nadi2.client.ui.resources.bot_busy
import com.nadi2.client.ui.resources.bot_name
import com.nadi2.client.ui.resources.bot_colour
import com.nadi2.client.ui.resources.bot_colour_teal
import com.nadi2.client.ui.resources.bot_colour_amber
import com.nadi2.client.ui.resources.bot_colour_indigo
import com.nadi2.client.ui.resources.bot_colour_violet
import com.nadi2.client.ui.resources.bot_colour_blue
import com.nadi2.client.ui.resources.bot_colour_orange
import com.nadi2.client.ui.resources.bot_colour_pink
import com.nadi2.client.ui.resources.bot_colour_current
import com.nadi2.client.ui.resources.bot_look
import com.nadi2.client.ui.resources.bot_what_it_does
import com.nadi2.client.ui.resources.bot_what_it_does_placeholder
import com.nadi2.client.ui.resources.bot_instructions_placeholder
import com.nadi2.client.ui.resources.bot_search_models
import com.nadi2.client.ui.resources.bot_models_none
import com.nadi2.client.ui.resources.bot_models_no_match
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.common_cancel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Width of the bot profile inspector at the right of the wide layout. */
val InspectorWidth = 340.dp

/** The names a screen reader gives the New bot colours, in the order of [Nadi2Brand.botColorValues]. */
private val ColorNames: List<StringResource> = listOf(
    Res.string.bot_colour_teal,
    Res.string.bot_colour_amber,
    Res.string.bot_colour_indigo,
    Res.string.bot_colour_violet,
    Res.string.bot_colour_blue,
    Res.string.bot_colour_orange,
    Res.string.bot_colour_pink,
)

/**
 * The bot profile, wired to its [BotProfileViewModel]: the inspector at the right of the wide
 * layout, or a pushed page on a phone. [onChanged] runs after each saved change, so the chat list
 * can pick up a new name or colour.
 */
@Composable
fun BotProfilePane(
    repository: BotRepository,
    botId: String,
    wide: Boolean,
    onClose: () -> Unit,
    onMessage: (BotProfile) -> Unit,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = viewModel(key = "bot-profile-$botId") { BotProfileViewModel(repository, botId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedChanges) {
        if (state.savedChanges > 0) onChanged()
    }
    BotProfileContent(
        state = state,
        wide = wide,
        onClose = onClose,
        onMessage = { state.profile?.let(onMessage) },
        onEdit = viewModel::startEdit,
        onChooseModel = viewModel::openModels,
        onNotifications = viewModel::setNotifications,
        onRetry = viewModel::load,
        modifier = modifier,
    )
    state.editing?.let { form ->
        BotFormHost(
            title = stringResource(Res.string.bot_edit_title),
            confirmLabel = stringResource(Res.string.bot_save),
            form = form,
            avatarId = botId,
            onColor = viewModel::setEditColor,
            onLook = {},
            onConfirm = viewModel::saveEdit,
            onDismiss = viewModel::cancelEdit,
        )
    }
    if (state.choosingModel) {
        ModelPickerHost(state.catalog, state.profile, onChoose = viewModel::chooseModel, onDismiss = viewModel::closeModels)
    }
}

/**
 * The bot profile as it looks: avatar, name and what the bot does, Message and Edit, then the
 * model, the instructions, apps and notifications. Stateless, for previews and screenshots.
 */
@Composable
fun BotProfileContent(
    state: BotProfileUiState,
    wide: Boolean,
    onClose: () -> Unit,
    onMessage: () -> Unit,
    onEdit: () -> Unit,
    onChooseModel: () -> Unit,
    onNotifications: (Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    Column(modifier.fillMaxSize().background(colors.background)) {
        if (wide) {
            PaneHeader(hairline = false, actions = { CloseButton(onClose) }) {
                Text(stringResource(Res.string.bot_profile_title), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle)
            }
        } else {
            TopBar(leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onClose, iconSize = 26.dp) })
        }
        val profile = state.profile
        when {
            profile == null && state.loading -> Spinner()
            profile == null -> RetryLine(state.error?.text() ?: stringResource(Res.string.bot_load_failed), onRetry)
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 20.dp else Nadi2Spacing.lg)
                    .padding(bottom = Nadi2Spacing.xl),
            ) {
                ProfileHead(profile, wide, onMessage, onEdit)
                AnimatedVisibility(state.notice != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
                    Text(
                        state.notice?.text().orEmpty(),
                        Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.md),
                        color = colors.destructive,
                        style = Nadi2Theme.type.caption,
                        textAlign = TextAlign.Center,
                    )
                }
                // The section rows are built outside composition, so their words are read here.
                val modelTitle = state.modelLabel ?: stringResource(Res.string.bot_model_account_default)
                val appsTitle = stringResource(Res.string.bot_apps_connect)
                val appsDetail = stringResource(Res.string.bot_apps_connect_detail)
                val notificationsTitle = stringResource(Res.string.bot_notifications)
                Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    ProfileSection(stringResource(Res.string.bot_model)) {
                        SettingsSection(null) {
                            row(
                                title = modelTitle,
                                icon = Nadi2Icons.Cpu,
                                trailing = SettingsTrailing.Custom {
                                    if (state.modelIsDefault) Text(stringResource(Res.string.bot_model_default), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                                },
                                onClick = onChooseModel,
                            )
                        }
                    }
                    ProfileSection(stringResource(Res.string.bot_instructions)) {
                        SettingsSection(null) {
                            custom { InstructionsRow(profile.instructions, onEdit) }
                        }
                    }
                    ProfileSection(stringResource(Res.string.bot_apps)) {
                        SettingsSection(null) {
                            row(
                                title = appsTitle,
                                icon = Nadi2Icons.Plug,
                                subtitle = appsDetail,
                            )
                        }
                    }
                    SettingsSection(null) {
                        row(
                            title = notificationsTitle,
                            icon = Nadi2Icons.Bell,
                            trailing = SettingsTrailing.Switch(profile.notifyOnFinish, onNotifications),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHead(profile: BotProfile, wide: Boolean, onMessage: () -> Unit, onEdit: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(
        Modifier.fillMaxWidth().padding(top = if (wide) 28.dp else Nadi2Spacing.sm, bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BotAvatar(profile.color, profile.id, if (wide) 64.dp else 76.dp)
        Spacer(Modifier.height(Nadi2Spacing.lg))
        Text(
            profile.name,
            Modifier.semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.title,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (profile.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(profile.description, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Nadi2Spacing.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            val size = if (wide) ButtonSize.DEFAULT else ButtonSize.SMALL
            Nadi2Button(stringResource(Res.string.bot_message), onMessage, variant = ButtonVariant.SECONDARY, size = size, icon = Nadi2Icons.MessageSquare)
            Nadi2Button(stringResource(Res.string.bot_edit), onEdit, variant = ButtonVariant.SECONDARY, size = size, icon = Nadi2Icons.Pencil)
        }
    }
}

/** A small muted label over a card, as in the mockups' Model, Instructions and Apps. */
@Composable
private fun ProfileSection(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(
            label,
            Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg).semantics { heading() },
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.caption,
        )
        content()
    }
}

@Composable
private fun InstructionsRow(instructions: String, onEdit: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.xs, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            instructions.ifBlank { stringResource(Res.string.bot_instructions_empty) },
            Modifier.weight(1f).padding(vertical = 10.dp),
            color = if (instructions.isBlank()) colors.mutedForeground else colors.foreground,
            style = Nadi2Theme.type.body,
        )
        Nadi2IconButton(Nadi2Icons.Pencil, stringResource(Res.string.bot_edit_instructions), onEdit, tint = colors.mutedForeground, iconSize = 17.dp)
    }
}

/**
 * The New bot flow, wired to its [NewBotViewModel]: a dialog on a computer, a sheet on a phone.
 * [onCreated] gets the new bot once the server made it.
 */
@Composable
fun NewBotFlow(repository: BotRepository, onDismiss: () -> Unit, onCreated: (BotProfile) -> Unit) {
    val viewModel = viewModel(key = "new-bot") { NewBotViewModel(repository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.created) {
        state.created?.let {
            onCreated(it)
            viewModel.consumeCreated()
        }
    }
    BotFormHost(
        title = stringResource(Res.string.bot_new_title),
        confirmLabel = stringResource(Res.string.bot_create),
        form = state.form,
        avatarId = null,
        onColor = viewModel::setColor,
        onLook = viewModel::setLook,
        onConfirm = viewModel::create,
        onDismiss = {
            viewModel.consumeCreated()
            onDismiss()
        },
    )
}

/** The bot form in a dialog (computer) or a bottom sheet (phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotFormHost(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    onColor: (String) -> Unit,
    onLook: (Int) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onDismiss) { BotFormCard(title, confirmLabel, form, avatarId, onColor, onLook, onConfirm, onDismiss) }
    } else {
        Nadi2BottomSheet(onDismiss) { BotFormSheetContent(title, confirmLabel, form, avatarId, onColor, onLook, onConfirm, onDismiss) }
    }
}

/** The bot form as a desktop dialog card: title and close, then the fields, Cancel and the action. */
@Composable
fun BotFormCard(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    onColor: (String) -> Unit,
    onLook: (Int) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    DialogSurface(modifier, width = 440.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
            CloseButton(onDismiss)
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            FormAvatar(form, avatarId)
            Nadi2TextField(form.name, stringResource(Res.string.bot_name))
            BotFormChoices(form, avatarId, onColor, onLook)
            FormFields(form)
            FormError(form.error)
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
            Nadi2Button(stringResource(Res.string.common_cancel), onDismiss, variant = ButtonVariant.SECONDARY)
            Nadi2Button(if (form.busy) stringResource(Res.string.bot_busy, confirmLabel) else confirmLabel, onConfirm, enabled = form.canSubmit)
        }
    }
}

/** The bot form as a phone sheet: Cancel and the title on top, a wide action at the bottom. */
@Composable
fun BotFormSheetContent(
    title: String,
    confirmLabel: String,
    form: BotForm,
    avatarId: String?,
    onColor: (String) -> Unit,
    onLook: (Int) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().imePadding()) {
        SheetHeader(title, onDismiss)
        // The sheet is nearly full height, so the action sits at its bottom edge, as in the mockup.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            FormAvatar(form, avatarId)
            Nadi2TextField(form.name, stringResource(Res.string.bot_name), textStyle = Nadi2Theme.type.title.copy(textAlign = TextAlign.Center))
            BotFormChoices(form, avatarId, onColor, onLook)
            FormFields(form)
        }
        // Outside the scroll, so a failed save is read next to the button, not below the fold.
        Box(Modifier.padding(horizontal = 20.dp)) { FormError(form.error) }
        Nadi2Button(
            if (form.busy) stringResource(Res.string.bot_busy, confirmLabel) else confirmLabel,
            onConfirm,
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg),
            enabled = form.canSubmit,
            pill = true,
        )
    }
}

@Composable
private fun FormAvatar(form: BotForm, avatarId: String?) {
    val id = avatarId ?: AvatarLooks[form.look ?: DEFAULT_LOOK].previewId
    Box(Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.xl), contentAlignment = Alignment.Center) {
        BotAvatar(form.color, id, 88.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotFormChoices(form: BotForm, avatarId: String?, onColor: (String) -> Unit, onLook: (Int) -> Unit) {
    val palette = form.colors
    FormLabel(stringResource(Res.string.bot_colour))
    // Wraps when a bot's own colour joins the seven, so no swatch is cut off on a phone.
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) Nadi2Spacing.sm else 2.dp)) {
        palette.forEach { value ->
            val index = Nadi2Brand.botColorValues.indexOfFirst { it.equals(value, ignoreCase = true) }
            ColorSwatch(
                color = botColor(value, value),
                name = stringResource(ColorNames.getOrNull(index) ?: Res.string.bot_colour_current),
                selected = value.equals(form.color, ignoreCase = true),
                onClick = { onColor(value) },
            )
        }
    }
    if (avatarId == null && form.look != null) {
        FormLabel(stringResource(Res.string.bot_look))
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            AvatarLooks.forEachIndexed { index, look ->
                LookTile(look, form.color, selected = index == form.look, onClick = { onLook(index) })
            }
        }
    }
}

@Composable
private fun FormFields(form: BotForm) {
    FormLabel(stringResource(Res.string.bot_what_it_does))
    Nadi2TextField(form.description, stringResource(Res.string.bot_what_it_does_placeholder), singleLine = false, minHeight = 72.dp)
    form.instructions?.let { instructions ->
        FormLabel(stringResource(Res.string.bot_instructions))
        Nadi2TextField(instructions, stringResource(Res.string.bot_instructions_placeholder), singleLine = false, minHeight = 120.dp)
    }
}

@Composable
private fun FormLabel(text: String) {
    Text(
        text,
        Modifier.padding(top = 20.dp, bottom = Nadi2Spacing.sm),
        color = Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.secondary,
    )
}

@Composable
private fun FormError(error: BotMessage?) {
    AnimatedVisibility(error != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
        Text(error?.text().orEmpty(), Modifier.padding(top = Nadi2Spacing.md), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
    }
}

/** One colour of the palette: a filled circle, ringed when chosen. At least 44 points on touch. */
@Composable
private fun ColorSwatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val ring by animateColorAsState(if (selected) colors.foreground else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    val outer: Dp = if (desktop) 36.dp else Nadi2Layout.touchTarget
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
    Box(
        Modifier
            .size(if (Nadi2Theme.isDesktop) 52.dp else 56.dp)
            .clip(RoundedCornerShape(Nadi2Radius.card))
            .background(fill)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BotAvatar(color, look.previewId, 36.dp)
    }
}

/** The model list in a dialog (computer) or sheet (phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerHost(catalog: ModelCatalog, profile: BotProfile?, onChoose: (ModelChange) -> Unit, onDismiss: () -> Unit) {
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onDismiss) {
            DialogSurface(width = 420.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.bot_model), Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
                    CloseButton(onDismiss)
                }
                Spacer(Modifier.height(Nadi2Spacing.md))
                ModelList(catalog, profile, onChoose, Modifier.heightIn(max = ModelListMaxHeight))
            }
        }
    } else {
        Nadi2BottomSheet(onDismiss) {
            SheetHeader(stringResource(Res.string.bot_model), onDismiss)
            ModelList(catalog, profile, onChoose, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.xl).heightIn(max = ModelListMaxHeight))
        }
    }
}

/** Servers with more models than this get a search field above the list. */
private const val MODEL_SEARCH_FROM = 12

/** The model list scrolls inside the dialog or sheet past this height. */
private val ModelListMaxHeight = 520.dp

/**
 * The account's default first, then each model; the one the bot runs on is checked. A server can
 * offer well over a thousand models, so the list is lazy, keyed by provider and id, and searchable.
 * A name more than one provider offers carries the provider under it.
 */
@Composable
fun ModelList(catalog: ModelCatalog, profile: BotProfile?, onChoose: (ModelChange) -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val query = rememberTextFieldState()
    val shown by remember(catalog) { derivedStateOf { catalog.search(query.text.toString()) } }
    val searching by remember { derivedStateOf { query.text.isNotBlank() } }
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(modifier) {
        if (catalog.models.size > MODEL_SEARCH_FROM) {
            SearchField(query, Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.sm), placeholder = stringResource(Res.string.bot_search_models))
        }
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)),
        ) {
            if (!searching) {
                item(key = "default") {
                    ModelRow(
                        title = stringResource(Res.string.bot_model_account_default),
                        subtitle = catalog.default?.label,
                        chosen = profile?.followsDefaultModel == true,
                        first = true,
                        onClick = { onChoose(ModelChange.Default) },
                    )
                }
            }
            itemsIndexed(shown, key = { _, model -> model.key }) { index, model ->
                ModelRow(
                    title = model.label,
                    subtitle = if (model.label in catalog.sharedLabels) model.providerName else null,
                    chosen = profile?.followsDefaultModel == false && profile.modelProvider == model.provider && profile.modelId == model.id,
                    first = searching && index == 0,
                    onClick = { onChoose(ModelChange.To(model.provider, model.id)) },
                )
            }
            if (shown.isEmpty()) {
                item(key = "none") {
                    Text(
                        stringResource(if (catalog.models.isEmpty()) Res.string.bot_models_none else Res.string.bot_models_no_match),
                        Modifier.padding(Nadi2Spacing.lg),
                        color = colors.mutedForeground,
                        style = Nadi2Theme.type.secondary,
                    )
                }
            }
        }
    }
}

/** One model: its name, the provider when the name is shared, and a check when the bot runs on it. */
@Composable
private fun ModelRow(title: String, subtitle: String?, chosen: Boolean, first: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column {
        if (!first) HorizontalDivider(thickness = Nadi2Layout.hairline, color = if (Nadi2Theme.isDesktop) colors.cardOutline else colors.border)
        Row(
            Modifier
                .fillMaxWidth()
                .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = Nadi2Theme.dimens.settingsRowHeight)
                .padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.foreground, style = type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, color = colors.mutedForeground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (chosen) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link)
        }
    }
}

/** The words for a [BotMessage]: the app's own for a known case, the server's as it came. */
@Composable
private fun BotMessage.text(): String = when (this) {
    is BotMessage.Known -> stringResource(text)
    is BotMessage.Server -> text
}
