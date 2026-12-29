package com.nadi2.client.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultRules
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.LockNote
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.forget
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.vault_add_field
import com.nadi2.client.ui.resources.vault_add_note
import com.nadi2.client.ui.resources.vault_add_otp
import com.nadi2.client.ui.resources.vault_add_sites
import com.nadi2.client.ui.resources.vault_address
import com.nadi2.client.ui.resources.vault_address_2
import com.nadi2.client.ui.resources.vault_allow
import com.nadi2.client.ui.resources.vault_also_on
import com.nadi2.client.ui.resources.vault_archived_bot
import com.nadi2.client.ui.resources.vault_ask
import com.nadi2.client.ui.resources.vault_basic
import com.nadi2.client.ui.resources.vault_bearer
import com.nadi2.client.ui.resources.vault_billing
import com.nadi2.client.ui.resources.vault_block
import com.nadi2.client.ui.resources.vault_bots
import com.nadi2.client.ui.resources.vault_card_name
import com.nadi2.client.ui.resources.vault_card_number
import com.nadi2.client.ui.resources.vault_city
import com.nadi2.client.ui.resources.vault_code
import com.nadi2.client.ui.resources.vault_country
import com.nadi2.client.ui.resources.vault_custom_header
import com.nadi2.client.ui.resources.vault_email
import com.nadi2.client.ui.resources.vault_every_bot
import com.nadi2.client.ui.resources.vault_expiry
import com.nadi2.client.ui.resources.vault_full_name
import com.nadi2.client.ui.resources.vault_header
import com.nadi2.client.ui.resources.vault_hidden
import com.nadi2.client.ui.resources.vault_hidden_of
import com.nadi2.client.ui.resources.vault_hidden_unseen
import com.nadi2.client.ui.resources.vault_label
import com.nadi2.client.ui.resources.vault_label_example
import com.nadi2.client.ui.resources.vault_name
import com.nadi2.client.ui.resources.vault_none
import com.nadi2.client.ui.resources.vault_note
import com.nadi2.client.ui.resources.vault_otp
import com.nadi2.client.ui.resources.vault_otp_unreadable
import com.nadi2.client.ui.resources.vault_phone
import com.nadi2.client.ui.resources.vault_postcode
import com.nadi2.client.ui.resources.vault_region
import com.nadi2.client.ui.resources.vault_remove_field
import com.nadi2.client.ui.resources.vault_save
import com.nadi2.client.ui.resources.vault_site
import com.nadi2.client.ui.resources.vault_sites_wrong
import com.nadi2.client.ui.resources.vault_too_many_sites
import com.nadi2.client.ui.resources.vault_type
import com.nadi2.client.ui.resources.vault_username
import com.nadi2.client.ui.resources.vault_value
import com.nadi2.client.ui.resources.vault_value_kept
import com.nadi2.client.ui.resources.vault_value_unseen
import com.nadi2.client.ui.resources.vault_variable_help
import com.nadi2.client.ui.resources.vault_variable_name
import com.nadi2.client.ui.resources.vault_variable_reserved
import com.nadi2.client.ui.resources.vault_variable_rule
import com.nadi2.client.ui.resources.vault_visible
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The form of a new item, or of a saved one, whose site and type stay as they are. */
@Composable
internal fun VaultEditorPage(viewModel: VaultViewModel, state: VaultState, editor: VaultEditor) {
    val on = !state.busy
    val editing = editor.item != null
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        if (editor.kind == VaultKind.CONTACT) Plain(editor.title, stringResource(Res.string.vault_label), on, VaultRules.MAX_TITLE, stringResource(Res.string.vault_label_example))
        else if (editing) Plain(editor.title, stringResource(Res.string.vault_name), on, VaultRules.MAX_TITLE)
        when (editor.kind) {
            VaultKind.LOGIN -> LoginForm(editor, on)
            VaultKind.CARD -> CardFields(editor, state.items.orEmpty().filter { it.auth?.kind == VaultKind.CONTACT }, on)
            VaultKind.CONTACT -> ContactFields(editor, on)
            VaultKind.API_KEY -> KeyForm(editor, on)
            VaultKind.VARIABLE -> VariableForm(editor, on)
        }
        if (editor.noteShown) Plain(editor.note, stringResource(Res.string.vault_note), on, VaultRules.MAX_NOTE)
        else LinkText(stringResource(Res.string.vault_add_note), { editor.noteShown = true })
    }
    BotsSection(editor, state.bots.orEmpty(), on)
    state.problem?.let { ErrorLine(it.text()) }
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        Nadi2Button(stringResource(Res.string.vault_save), viewModel::save, enabled = editor.result() != null, busy = state.busy)
    }
}

/** A field of plain words. */
@Composable
private fun Plain(state: TextFieldState, label: String, enabled: Boolean, max: Int, placeholder: String = "", focuses: Boolean = false) = LabelledField(label) {
    ProviderField(state, label, placeholder = placeholder, enabled = enabled, words = true, focuses = focuses, inputTransformation = InputTransformation.maxLength(max))
}

/** A field whose letters the keyboard leaves alone, and hides when it is [secret]. */
@Composable
private fun Exact(state: TextFieldState, label: String, enabled: Boolean, placeholder: String = "", secret: Boolean = false, pastes: Boolean = secret, number: Boolean = false, mono: Boolean = false, focuses: Boolean = false, help: String? = null, error: String? = null) =
    LabelledField(label, help = help, error = error) { ProviderField(state, label, placeholder = placeholder, secret = secret, pastes = pastes, enabled = enabled, number = number, mono = mono, focuses = focuses, failed = error != null) }

@Composable
private fun LoginForm(editor: VaultEditor, on: Boolean) {
    Exact(editor.origin, stringResource(Res.string.vault_site), on && editor.item == null, "https://www.example.com")
    editor.login.forEachIndexed { index, field -> key(field) { LoginFieldRow(editor, index, field, on) } }
    // Not of all of them: a bot can see a username.
    LockNote(stringResource(Res.string.vault_hidden_unseen))
    if (editor.login.size < VaultRules.MAX_FIELDS) LinkText(stringResource(Res.string.vault_add_field), { editor.login += LoginFieldEditor("", "", hidden = true) })
    if (editor.keyShown) Exact(
        editor.key, stringResource(Res.string.vault_otp), on, secret = true,
        error = if (editor.keyUnreadable) stringResource(Res.string.vault_otp_unreadable) else null,
    ) else LinkText(stringResource(Res.string.vault_add_otp), { editor.keyShown = true })
    val sites = editor.sites
    if (editor.otherSitesShown) Exact(
        editor.otherSites, stringResource(Res.string.vault_also_on), on, "https://login.example.com",
        error = when {
            sites.sites != null -> null
            sites.tooMany -> stringResource(Res.string.vault_too_many_sites, VaultRules.MAX_OTHER_SITES)
            else -> stringResource(Res.string.vault_sites_wrong)
        },
    ) else LinkText(stringResource(Res.string.vault_add_sites), { editor.otherSitesShown = true })
}

/** One value of a login, which can be named, hidden and taken away. */
@Composable
private fun LoginFieldRow(editor: VaultEditor, index: Int, field: LoginFieldEditor, on: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val labelWord = stringResource(Res.string.vault_label)
    val name = field.label.text.toString().trim().ifEmpty { stringResource(Res.string.vault_value) }
    val hidden = stringResource(Res.string.vault_hidden)
    val visible = stringResource(Res.string.vault_visible)
    val label: @Composable (Modifier) -> Unit = { ProviderField(field.label, labelWord, it, placeholder = labelWord, enabled = on, words = true, inputTransformation = InputTransformation.maxLength(VaultRules.MAX_LABEL)) }
    val value: @Composable (Modifier) -> Unit = { ProviderField(field.value, name, it, placeholder = name, secret = field.hidden, enabled = on) }
    val buttons: @Composable () -> Unit = {
        Nadi2IconButton(
            if (field.hidden) Nadi2Icons.Lock else Nadi2Icons.Eye, stringResource(Res.string.vault_hidden_of, name), { field.hidden = !field.hidden },
            Modifier.semantics { stateDescription = if (field.hidden) hidden else visible }, tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 15.dp else 19.dp, enabled = on,
        )
        if (editor.login.size > 1) Nadi2IconButton(
            Nadi2Icons.X, stringResource(Res.string.vault_remove_field, name), { editor.login.removeAt(index).value.forget() },
            tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 15.dp else 19.dp, enabled = on,
        )
    }
    if (desktop) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        label(Modifier.width(150.dp))
        value(Modifier.weight(1f))
        buttons()
    } else Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            label(Modifier.weight(1f))
            buttons()
        }
        value(Modifier)
    }
}

/**
 * The fields of a card. [asked] by a bot, in a chat, they are all blank: without examples or an offer
 * to paste, and with no word for a billing address that was not chosen.
 */
@Composable
internal fun CardFields(editor: VaultEditor, contacts: List<VaultItem>, on: Boolean, asked: Boolean = false, focuses: Boolean = false) {
    fun example(text: String) = if (asked) "" else text
    Exact(editor.cardNumber, stringResource(Res.string.vault_card_number), on, example("1234 5678 9012 3456"), number = true, focuses = focuses, help = VaultRules.cardBrand(editor.cardDigits))
    SideBySide(
        { Exact(editor.expiry, stringResource(Res.string.vault_expiry), on, example("MM/YY"), number = true) },
        { Exact(editor.code, stringResource(Res.string.vault_code), on, example("123"), secret = true, pastes = !asked) },
    )
    Plain(editor.cardName, stringResource(Res.string.vault_card_name), on, max = 200)
    if (contacts.isNotEmpty()) {
        val label = stringResource(Res.string.vault_billing)
        LabelledField(label) {
            SelectField(
                label, listOf(SelectOption("", stringResource(Res.string.vault_none))) + contacts.map { SelectOption(it.name, it.shownTitle()) },
                editor.billing.orEmpty(), { editor.billing = it.ifEmpty { null } }, enabled = on, blankWhenEmpty = asked,
            )
        }
    }
}

/** The fields of a contact. [asked] by a bot, in a chat, the short ones share a line, so that the form fits more screens. */
@Composable
internal fun ContactFields(editor: VaultEditor, on: Boolean, asked: Boolean = false, focuses: Boolean = false) {
    val labels = mapOf(
        "name" to Res.string.vault_full_name, "line1" to Res.string.vault_address, "line2" to Res.string.vault_address_2, "city" to Res.string.vault_city, "region" to Res.string.vault_region,
        "postalCode" to Res.string.vault_postcode, "country" to Res.string.vault_country, "phone" to Res.string.vault_phone, "email" to Res.string.vault_email,
    )
    val field: @Composable (String) -> Unit = { part ->
        val label = stringResource(labels.getValue(part))
        if (part == "email") Exact(editor.contact.getValue(part), label, on)
        else Plain(editor.contact.getValue(part), label, on, VaultRules.CONTACT_PARTS.getValue(part), focuses = focuses && part == "name")
    }
    val beside = when {
        !asked -> emptyMap()
        Nadi2Theme.isDesktop -> mapOf("region" to "postalCode", "phone" to "email")
        // Half of a phone's width cuts most email addresses.
        else -> mapOf("region" to "postalCode")
    }
    for (part in VaultRules.CONTACT_PARTS.keys - beside.values.toSet()) {
        val next = beside[part]
        if (next == null) field(part) else SideBySide({ field(part) }, { field(next) })
    }
}

@Composable
private fun SideBySide(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Column(Modifier.weight(1f)) { first() }
        Column(Modifier.weight(1f)) { second() }
    }
}

@Composable
private fun KeyForm(editor: VaultEditor, on: Boolean) {
    val new = on && editor.item == null
    Exact(editor.origin, stringResource(Res.string.vault_site), new, "https://api.example.com")
    val type = stringResource(Res.string.vault_type)
    val types = listOf(Res.string.vault_bearer, Res.string.vault_custom_header, Res.string.vault_basic)
    LabelledField(type) { SelectField(type, VaultEditor.API_TYPES.zip(types) { value, label -> SelectOption(value, stringResource(label)) }, editor.authType, { editor.authType = it }, enabled = new) }
    if (editor.authType == "header") Exact(editor.header, stringResource(Res.string.vault_header), new, "X-Api-Key")
    if (editor.authType == "basic") Exact(editor.username, stringResource(Res.string.vault_username), new)
    ValueField(editor, on)
}

@Composable
private fun VariableForm(editor: VaultEditor, on: Boolean) {
    val variable = "$" + VaultRules.variableName(editor.variable.text.trim().toString())
    val problem = editor.variableProblem.takeIf { editor.variable.text.isNotBlank() }
    Exact(
        editor.variable, stringResource(Res.string.vault_variable_name), on && editor.item == null, "DEPLOY_TOKEN", mono = true,
        help = if (problem == null && editor.variable.text.isNotBlank()) stringResource(Res.string.vault_variable_help, variable) else stringResource(Res.string.vault_variable_rule),
        error = if (problem == VaultRules.VariableProblem.RESERVED) stringResource(Res.string.vault_variable_reserved, variable) else null,
    )
    ValueField(editor, on)
}

/** The protected value. A saved one is never read back into the field; left empty, it stays. */
@Composable
private fun ValueField(editor: VaultEditor, on: Boolean) {
    val saved = editor.item != null
    val label = stringResource(Res.string.vault_value)
    LabelledField(label, help = if (saved) stringResource(Res.string.vault_value_kept) else null) {
        ProviderField(editor.value, label, placeholder = if (saved) "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022" else "", secret = true, enabled = on)
        LockNote(stringResource(Res.string.vault_value_unseen))
    }
}

/** Whether bots may use it, and which. */
@Composable
private fun BotsSection(editor: VaultEditor, bots: List<VaultBot>, on: Boolean) {
    val policies = editor.policies
    val choices = if (editor.choosesBots(bots)) editor.choices(bots) else emptyList()
    if (policies.isEmpty() && choices.isEmpty()) return
    val labels = mapOf(VaultItem.ALLOW to stringResource(Res.string.vault_allow), VaultItem.ASK to stringResource(Res.string.vault_ask), VaultItem.BLOCK to stringResource(Res.string.vault_block))
    val every = stringResource(Res.string.vault_every_bot)
    val severalSpaces = bots.distinctBy { it.spaceId }.size > 1
    val names = choices.map { if (it.archived) stringResource(Res.string.vault_archived_bot, it.name) else it.name }
    SettingsSection(stringResource(Res.string.vault_bots)) {
        if (policies.isNotEmpty()) custom {
            SegmentedControl(policies.map { Segment(it, labels.getValue(it)) }, editor.policy, { if (on && it != null) editor.policy = it }, Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md))
        }
        if (choices.isNotEmpty()) row(every, trailing = SettingsTrailing.Switch(editor.allBots, enabled = on) { editor.turnAllBots(it, bots) })
        if (!editor.allBots) choices.forEachIndexed { index, bot ->
            row(
                names[index], subtitle = bot.spaceName.takeIf { severalSpaces && it.isNotEmpty() }, leading = { BotAvatar(bot.color, bot.id, 28.dp) },
                trailing = SettingsTrailing.Switch(bot.id in editor.botIds, enabled = on) { editor.turnBot(bot.id, it) },
            )
        }
    }
}
