package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.BotAccess
import com.nadi2.client.data.bots.BotAccessApi
import com.nadi2.client.data.bots.BotAccessChange
import com.nadi2.client.data.bots.BotPerson
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRole
import com.nadi2.client.data.bots.RestrictReason
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.organization.PartsRow
import com.nadi2.client.ui.organization.Said
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.access_add
import com.nadi2.client.ui.resources.access_can_edit
import com.nadi2.client.ui.resources.access_can_use
import com.nadi2.client.ui.resources.access_cannot
import com.nadi2.client.ui.resources.access_changed
import com.nadi2.client.ui.resources.access_everyone
import com.nadi2.client.ui.resources.access_failed
import com.nadi2.client.ui.resources.access_give_computer
import com.nadi2.client.ui.resources.access_in_group
import com.nadi2.client.ui.resources.access_owner
import com.nadi2.client.ui.resources.access_people
import com.nadi2.client.ui.resources.access_private_footer
import com.nadi2.client.ui.resources.access_remove
import com.nadi2.client.ui.resources.access_role_of
import com.nadi2.client.ui.resources.access_row
import com.nadi2.client.ui.resources.access_save
import com.nadi2.client.ui.resources.access_selected
import com.nadi2.client.ui.resources.access_selected_footer
import com.nadi2.client.ui.resources.access_team_computer
import com.nadi2.client.ui.resources.access_title
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal data class BotAccessState(
    /** Who has the bot now; null until it is read. */
    val access: BotAccess? = null,
    val failed: Boolean = false,
    /** What the open window holds; null while it is closed. */
    val change: BotAccessChange? = null,
    val busy: Boolean = false,
    val problem: Nadi2Error? = null,
    /** Someone else changed it first, and the window shows how it is now. */
    val changedElsewhere: Boolean = false,
)

/** Who can use or edit one bot. The window's choices are saved together, with its one button. */
class BotAccessViewModel(
    private val api: BotAccessApi,
    private val botId: String,
    /** Goes up with each save, as the bot's profile says who has it too. */
    private val onSaved: () -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BotAccessState())

    internal val state: StateFlow<BotAccessState> = mutableState.asStateFlow()

    init {
        load()
    }

    /** Reads it again. What was chosen in an open window stays. */
    fun load() {
        scope.launch { read() }
    }

    private suspend fun read(): BotAccess? {
        val answer = api.read(botId).getOrNull()
        mutableState.update { if (answer == null) it.copy(failed = it.access == null) else it.copy(access = answer, failed = false, change = it.change?.copy(saved = answer)) }
        return answer
    }

    internal fun open() = mutableState.update { it.copy(change = it.access?.let { now -> BotAccessChange(now) }, problem = null, changedElsewhere = false) }

    internal fun close() = mutableState.update { if (it.busy) it else it.copy(change = null, problem = null, changedElsewhere = false) }

    internal fun edit(change: (BotAccessChange) -> BotAccessChange) = mutableState.update { if (it.busy) it else it.copy(change = it.change?.let(change), problem = null, changedElsewhere = false) }

    internal fun save() {
        val change = state.value.change?.takeIf { !state.value.busy } ?: return
        if (!change.changed) return close()
        mutableState.update { it.copy(busy = true, problem = null, changedElsewhere = false) }
        scope.launch {
            when (val answer = api.save(botId, change)) {
                is Nadi2Result.Success -> {
                    mutableState.value = BotAccessState(answer.value)
                    onSaved()
                }
                is Nadi2Result.Failure -> {
                    val conflict = (answer.error as? Nadi2Error.Http)?.status == 409
                    val now = if (conflict) read() else null
                    mutableState.update { it.copy(busy = false, problem = answer.error.takeIf { now == null }, changedElsewhere = now != null, change = if (now != null) BotAccessChange(now) else it.change) }
                }
            }
        }
    }
}

/** "Who can use it" in the bot's profile, and the window it opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotAccessSection(
    model: BotAccessViewModel,
    profile: BotProfile,
    space: String,
    /** Gives the bot a computer of its own; null where the server has none for an app. */
    onOwnComputer: (() -> Unit)?,
) {
    val state by model.state.collectAsStateWithLifecycle()
    if (state.failed) return RetryLine(stringResource(Res.string.access_failed), model::load)
    val access = state.access ?: return
    val title = stringResource(Res.string.access_row)
    val who = if (access.selected) pluralStringResource(Res.plurals.access_people, access.people, access.people) else stringResource(Res.string.access_everyone, space)
    SettingsSection(null) { row(title, icon = Nadi2Icons.Users, subtitle = who, trailing = SettingsTrailing.Chevron, onClick = model::open) }
    val change = state.change ?: return
    var moving by remember { mutableStateOf(false) }
    val content: @Composable ColumnScope.() -> Unit = {
        AccessChoices(model, state, change, space, profile.settings.privateChats, onGive = { moving = true }.takeIf { onOwnComputer != null && profile.settings.canEdit })
    }
    val save = stringResource(Res.string.access_save)
    if (Nadi2Theme.isDesktop) Nadi2Dialog(model::close) {
        DialogSurface(width = 480.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BotAvatar(profile.color, profile.id, 26.dp, logo = profile.logoAvatar)
                Text(stringResource(Res.string.access_title, profile.name), Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
                CloseButton(model::close)
            }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            Spacer(Modifier.height(20.dp))
            DialogButtons(save, model::save, model::close, enabled = change.changed, busy = state.busy)
        }
    } else Nadi2BottomSheet(model::close) {
        SheetHeader(title, model::close) { Nadi2Button(save, model::save, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = change.changed && !state.busy, busy = state.busy) }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).heightIn(min = 420.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
    }
    if (moving && onOwnComputer != null) MoveComputerQuestion(profile.name, own = true, onConfirm = {
        moving = false
        onOwnComputer()
    }, onDismiss = { moving = false })
}

@Composable
private fun AccessChoices(model: BotAccessViewModel, state: BotAccessState, change: BotAccessChange, space: String, privateChats: Boolean, onGive: (() -> Unit)?) {
    val everyone = stringResource(Res.string.access_everyone, space)
    val reason = change.saved.cannotRestrict.takeIf { !change.saved.selected }
    SegmentedControl(
        listOf(Segment(false, everyone), Segment(true, stringResource(Res.string.access_selected))), change.selected,
        { selected -> if (!selected || reason == null) model.edit { it.copy(selected = selected) } },
        Modifier.fillMaxWidth(), track = Nadi2Theme.colors.secondary,
    )
    if (change.selected) SelectedPeople(model, change, space, privateChats) else SettingsSection(null) {
        custom {
            PartsRow {
                Nadi2Icon(Nadi2Icons.Users, if (Nadi2Theme.isDesktop) 16.dp else 20.dp, Nadi2Theme.colors.mutedForeground)
                Text(everyone, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
                // In private chats each person has the bot for themselves, and the role says nothing.
                if (!privateChats) RoleMenu(change.spaceRole, everyone, onRole = { role -> model.edit { it.copy(spaceRole = role) } })
            }
        }
    }
    when (reason) {
        null -> Unit
        RestrictReason.TEAM_COMPUTER -> CannotRestrict(stringResource(Res.string.access_team_computer), onGive)
        RestrictReason.IN_GROUP_CHAT -> CannotRestrict(stringResource(Res.string.access_in_group, space), null)
        RestrictReason.OTHER -> CannotRestrict(stringResource(Res.string.access_cannot), null)
    }
    if (state.changedElsewhere) Said(stringResource(Res.string.access_changed))
    state.problem?.let { ErrorLine(it.userText()) }
}

@Composable
private fun SelectedPeople(model: BotAccessViewModel, change: BotAccessChange, space: String, privateChats: Boolean) {
    val add = stringResource(Res.string.access_add)
    val owner = stringResource(Res.string.access_owner)
    var adding by remember { mutableStateOf(false) }
    SettingsSection(null, footer = if (privateChats) stringResource(Res.string.access_private_footer) else stringResource(Res.string.access_selected_footer, space)) {
        for (person in change.saved.owners) custom {
            PersonRow(person) {
                Text(owner, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Spacer(Modifier.width(14.dp))
            }
        }
        for ((person, role) in change.members) custom {
            PersonRow(person) {
                RoleMenu(
                    if (privateChats) BotRole.USE else role, person.label, onRole = { chosen -> model.edit { it.with(person.userId, chosen) } },
                    roles = if (privateChats) listOf(BotRole.USE) else BotRole.entries, onRemove = { model.edit { it.without(person.userId) } },
                )
            }
        }
        if (change.addable.isNotEmpty()) row(add, icon = Nadi2Icons.UserRoundPlus, onClick = { adding = true }) {
            Nadi2Dropdown(adding, { adding = false }, minWidth = 220.dp) {
                for (person in change.addable) DropdownChoice(person.label) {
                    adding = false
                    model.edit { it.with(person.userId, BotRole.USE) }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(person: BotPerson, end: @Composable RowScope.() -> Unit) = PartsRow {
    PersonAvatar(person.label, if (Nadi2Theme.isDesktop) 28.dp else 34.dp, picture = person.image)
    Text(person.label, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
    end()
}

@Composable
private fun roleText(role: BotRole) = stringResource(if (role == BotRole.EDIT) Res.string.access_can_edit else Res.string.access_can_use)

/** What someone may do, with the menu that changes it. */
@Composable
private fun RoleMenu(role: BotRole, whose: String, onRole: (BotRole) -> Unit, roles: List<BotRole> = BotRole.entries, onRemove: (() -> Unit)? = null) = Box {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.access_role_of, whose)
    val said = roleText(role)
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.DropdownList) { open = true }.semantics(mergeDescendants = true) {
            contentDescription = label
            stateDescription = said
        }.padding(vertical = if (Nadi2Theme.isDesktop) 4.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(said, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Nadi2Icon(Nadi2Icons.ChevronsUpDown, 14.dp, Nadi2Theme.colors.faintForeground)
    }
    Nadi2Dropdown(open, { open = false }) {
        for (one in roles) DropdownChoice(roleText(one), checked = one == role, picks = true) {
            open = false
            onRole(one)
        }
        if (onRemove != null) DropdownChoice(stringResource(Res.string.access_remove), Nadi2Icons.X, destructive = true, startsGroup = true) {
            open = false
            onRemove()
        }
    }
}

/** Why the bot cannot be kept to a few people, with the way out where there is one. */
@Composable
private fun CannotRestrict(text: String, onGive: (() -> Unit)?) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) 8.dp else 16.dp)).background(colors.warning.copy(alpha = 0.1f)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = if (desktop) Alignment.CenterVertically else Alignment.Top,
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning)
        val button: @Composable () -> Unit = { onGive?.let { Nadi2Button(stringResource(Res.string.access_give_computer), it, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL) } }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text, color = colors.foreground, style = Nadi2Theme.type.secondary)
            if (!desktop) button()
        }
        if (desktop) button()
    }
}
