package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.spaces.SpaceInvite
import com.nadi2.client.data.spaces.SpaceInvitee
import com.nadi2.client.data.spaces.SpaceMembers
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.spaces_email
import com.nadi2.client.ui.resources.spaces_external
import com.nadi2.client.ui.resources.spaces_invite
import com.nadi2.client.ui.resources.spaces_invite_cancel
import com.nadi2.client.ui.resources.spaces_invite_copied
import com.nadi2.client.ui.resources.spaces_invite_copy
import com.nadi2.client.ui.resources.spaces_invite_email
import com.nadi2.client.ui.resources.spaces_invite_outside
import com.nadi2.client.ui.resources.spaces_invite_sent
import com.nadi2.client.ui.resources.spaces_invite_share
import com.nadi2.client.ui.resources.spaces_members
import com.nadi2.client.ui.resources.spaces_owner
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal data class SpaceMembersState(
    val spaceId: String? = null,
    val people: SpaceMembers? = null,
    /** Why the people could not be read. */
    val unread: Nadi2Error? = null,
    val busy: Boolean = false,
    /** Why the last change failed. */
    val problem: Nadi2Error? = null,
    /** The address is being asked for. */
    val emailing: Boolean = false,
    /** The last invitation was mailed. */
    val sent: Boolean = false,
    /** A new link, to hand over to the person. */
    val link: String? = null,
    /** The last link is on the clipboard. */
    val copied: Boolean = false,
)

/** The people of one space, and inviting more. */
class SpaceMembersModel internal constructor(private val api: SpacesApi, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(SpaceMembersState())

    internal val state: StateFlow<SpaceMembersState> = mutableState.asStateFlow()

    private var work: Job? = null

    fun open(spaceId: String) {
        work?.cancel()
        mutableState.value = SpaceMembersState(spaceId)
        load()
    }

    fun load() {
        val spaceId = state.value.spaceId ?: return
        work = scope.launch { read(spaceId) }
    }

    private suspend fun read(spaceId: String) {
        val answer = api.members(spaceId)
        update(spaceId) {
            when (answer) {
                is Nadi2Result.Success -> it.copy(people = answer.value, unread = null)
                is Nadi2Result.Failure -> it.copy(unread = answer.error)
            }
        }
    }

    /** An answer about a space that is no longer open changes nothing. */
    private fun update(spaceId: String, change: (SpaceMembersState) -> SpaceMembersState) =
        mutableState.update { if (it.spaceId == spaceId) change(it) else it }

    private fun <T> change(ask: suspend (spaceId: String) -> Nadi2Result<T>, done: (SpaceMembersState, T) -> SpaceMembersState = { state, _ -> state }) {
        val now = state.value
        val spaceId = now.spaceId?.takeIf { !now.busy } ?: return
        update(spaceId) { it.copy(busy = true, problem = null, sent = false, copied = false) }
        // Outlives a look at another space, since the invitation is made either way.
        scope.launch {
            when (val answer = ask(spaceId)) {
                is Nadi2Result.Failure -> update(spaceId) { it.copy(busy = false, problem = answer.error) }
                is Nadi2Result.Success -> {
                    update(spaceId) { done(it.copy(busy = false, emailing = false), answer.value) }
                    read(spaceId)
                }
            }
        }
    }

    fun add(userId: String) = change({ api.addMember(it, userId) })

    fun makeLink() = change({ api.invite(it) }, ::invited)

    private fun invited(state: SpaceMembersState, invite: SpaceInvite) = if (invite.emailed) state.copy(sent = true) else state.copy(link = invite.url)

    fun askEmail() = mutableState.update { it.copy(emailing = true, problem = null, sent = false, copied = false) }

    fun dropEmail() = mutableState.update { if (it.busy) it else it.copy(emailing = false, problem = null) }

    fun inviteByEmail(address: String) {
        when (val who = state.value.people?.invitee(address)) {
            null -> Unit
            SpaceInvitee.Member -> dropEmail()
            is SpaceInvitee.Addable -> add(who.userId)
            SpaceInvitee.Outside -> change({ api.invite(it, address) }, ::invited)
        }
    }

    fun cancelInvites() = change({ api.cancelInvites(it) })

    fun handedOver(copied: Boolean) = mutableState.update { it.copy(link = null, copied = copied) }
}

/** The people of a space on its page, with the ways to invite more. */
@Composable
internal fun SpaceMembersSection(model: SpaceMembersModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val people = state.people
    if (people == null) {
        state.unread?.let { RetryLine(it.userText(), model::load) }
        return
    }
    val shares = !Nadi2Theme.isDesktop && rememberFileActions().canShare
    var open by remember { mutableStateOf(false) }
    val owner = stringResource(Res.string.spaces_owner)
    val external = stringResource(Res.string.spaces_external)
    val invite = stringResource(Res.string.spaces_invite)
    val cancel = stringResource(Res.string.spaces_invite_cancel)
    val destructive = Nadi2Theme.colors.destructive
    SettingsSection(stringResource(Res.string.spaces_members)) {
        for (person in people.members) {
            val tag = if (person.isOwner) owner else external.takeIf { person.guest }
            row(
                person.label, subtitle = person.email.takeIf { it != person.label }, trailing = tag?.let(SettingsTrailing::Value),
                leading = { PersonAvatar(person.label, 32.dp, picture = person.image) },
            )
        }
        if (people.canManage && (people.takesSpaceInvites || people.addable.isNotEmpty())) {
            row(invite, icon = Nadi2Icons.UserRoundPlus, onClick = { if (!state.busy) open = true }) {
                fun choose(action: () -> Unit): () -> Unit = {
                    open = false
                    action()
                }
                Nadi2Dropdown(open, { open = false }, minWidth = 220.dp) {
                    for (person in people.addable) DropdownChoice(person.label, onClick = choose { model.add(person.userId) })
                    if (people.takesSpaceInvites) {
                        DropdownChoice(stringResource(Res.string.spaces_invite_email), Nadi2Icons.Mail, startsGroup = people.addable.isNotEmpty(), onClick = choose(model::askEmail))
                        DropdownChoice(stringResource(if (shares) Res.string.spaces_invite_share else Res.string.spaces_invite_copy), Nadi2Icons.Link, onClick = choose(model::makeLink))
                    }
                }
            }
        }
        if (people.canManage && people.openInvites > 0) row(cancel, icon = Nadi2Icons.X, titleColor = destructive, iconTint = destructive, onClick = model::cancelInvites)
    }
    HandOverLink(model, state, shares)
    val problem = state.problem ?: state.unread
    when {
        state.emailing -> Unit
        problem != null -> ErrorLine(problem.userText())
        state.sent -> Notice(stringResource(Res.string.spaces_invite_sent))
        state.copied -> Notice(stringResource(Res.string.spaces_invite_copied))
    }
}

@Composable
private fun Notice(text: String) =
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

/** Gives a new link to a phone's share sheet or a computer's clipboard. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun HandOverLink(model: SpaceMembersModel, state: SpaceMembersState, shares: Boolean) {
    val actions = rememberFileActions()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(state.link) {
        val link = state.link ?: return@LaunchedEffect
        if (shares) actions.shareLink(link) else clipboard.setText(AnnotatedString(link))
        model.handedOver(copied = !shares)
    }
}

/** Asks whom to invite, and says what someone from outside the organization will see. */
@Composable
internal fun InviteByEmailQuestion(model: SpaceMembersModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val people = state.people?.takeIf { state.emailing } ?: return
    val address = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val who = people.invitee(address.text.toString())
    val outside = who == SpaceInvitee.Outside
    // Without invitations from outside, only people of the organization can be added.
    val ready = who != null && !state.busy && (people.takesSpaceInvites || !outside)
    val confirm = { if (ready) model.inviteByEmail(address.text.toString()) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Nadi2Dialog(model::dropEmail) {
        val desktop = Nadi2Theme.isDesktop
        DialogSurface(width = if (desktop) 360.dp else null) {
            Text(stringResource(Res.string.spaces_invite_email), Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
            Spacer(Modifier.height(Nadi2Spacing.md))
            val label = stringResource(Res.string.spaces_email)
            Nadi2TextField(
                address, label,
                Modifier.focusRequester(focus).onPreviewKeyEvent {
                    if (it.key != Key.Enter && it.key != Key.NumPadEnter) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) confirm()
                    true
                },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
                label = label,
            )
            val organization = people.organizationName
            if (outside && people.takesSpaceInvites && organization != null) Text(
                stringResource(Res.string.spaces_invite_outside, organization), Modifier.padding(top = Nadi2Spacing.sm),
                color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption,
            )
            state.problem?.let { Text(it.userText(), Modifier.padding(top = Nadi2Spacing.sm), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
            Spacer(Modifier.height(Nadi2Spacing.lg))
            DialogButtons(stringResource(Res.string.spaces_invite), confirm, model::dropEmail, enabled = ready, busy = state.busy)
        }
    }
}
