package com.nadi2.client.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.vault.BotAddress
import com.nadi2.client.data.vault.ImportFileProblem
import com.nadi2.client.data.vault.ImportReason
import com.nadi2.client.data.vault.VaultContact
import com.nadi2.client.data.vault.VaultDrop
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultRules
import com.nadi2.client.data.vault.VaultSecret
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.DataQuestions
import com.nadi2.client.ui.DataStep
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.attach.AttachSource
import com.nadi2.client.ui.attach.rememberAttachmentPicker
import com.nadi2.client.ui.botWriteText
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.vault_activity
import com.nadi2.client.ui.resources.vault_add
import com.nadi2.client.ui.resources.vault_address
import com.nadi2.client.ui.resources.vault_addresses
import com.nadi2.client.ui.resources.vault_all
import com.nadi2.client.ui.resources.vault_also_on
import com.nadi2.client.ui.resources.vault_ask
import com.nadi2.client.ui.resources.vault_basic_is
import com.nadi2.client.ui.resources.vault_bearer
import com.nadi2.client.ui.resources.vault_billing
import com.nadi2.client.ui.resources.vault_block
import com.nadi2.client.ui.resources.vault_bots
import com.nadi2.client.ui.resources.vault_card
import com.nadi2.client.ui.resources.vault_card_name
import com.nadi2.client.ui.resources.vault_card_number
import com.nadi2.client.ui.resources.vault_cards
import com.nadi2.client.ui.resources.vault_chosen_bots
import com.nadi2.client.ui.resources.vault_code
import com.nadi2.client.ui.resources.vault_contact
import com.nadi2.client.ui.resources.vault_contacts
import com.nadi2.client.ui.resources.vault_copy
import com.nadi2.client.ui.resources.vault_done
import com.nadi2.client.ui.resources.vault_drop_also_on
import com.nadi2.client.ui.resources.vault_drop_ask
import com.nadi2.client.ui.resources.vault_drop_block
import com.nadi2.client.ui.resources.vault_drop_bots
import com.nadi2.client.ui.resources.vault_drop_key
import com.nadi2.client.ui.resources.vault_edit
import com.nadi2.client.ui.resources.vault_email
import com.nadi2.client.ui.resources.vault_empty
import com.nadi2.client.ui.resources.vault_expired
import com.nadi2.client.ui.resources.vault_expires
import com.nadi2.client.ui.resources.vault_expiry
import com.nadi2.client.ui.resources.vault_full_name
import com.nadi2.client.ui.resources.vault_header_is
import com.nadi2.client.ui.resources.vault_hidden
import com.nadi2.client.ui.resources.vault_hide
import com.nadi2.client.ui.resources.vault_import
import com.nadi2.client.ui.resources.vault_import_action
import com.nadi2.client.ui.resources.vault_import_added
import com.nadi2.client.ui.resources.vault_import_again
import com.nadi2.client.ui.resources.vault_import_bots
import com.nadi2.client.ui.resources.vault_import_delete
import com.nadi2.client.ui.resources.vault_import_full
import com.nadi2.client.ui.resources.vault_import_help
import com.nadi2.client.ui.resources.vault_import_more
import com.nadi2.client.ui.resources.vault_import_no_logins
import com.nadi2.client.ui.resources.vault_import_no_password
import com.nadi2.client.ui.resources.vault_import_not_https
import com.nadi2.client.ui.resources.vault_import_not_saved
import com.nadi2.client.ui.resources.vault_import_repeat
import com.nadi2.client.ui.resources.vault_import_row
import com.nadi2.client.ui.resources.vault_import_saved
import com.nadi2.client.ui.resources.vault_import_to_add
import com.nadi2.client.ui.resources.vault_import_too_large
import com.nadi2.client.ui.resources.vault_import_unreadable
import com.nadi2.client.ui.resources.vault_items
import com.nadi2.client.ui.resources.vault_key
import com.nadi2.client.ui.resources.vault_keys
import com.nadi2.client.ui.resources.vault_login
import com.nadi2.client.ui.resources.vault_logins
import com.nadi2.client.ui.resources.vault_new_card
import com.nadi2.client.ui.resources.vault_new_contact
import com.nadi2.client.ui.resources.vault_new_key
import com.nadi2.client.ui.resources.vault_new_login
import com.nadi2.client.ui.resources.vault_new_variable
import com.nadi2.client.ui.resources.vault_no_bots
import com.nadi2.client.ui.resources.vault_no_matches
import com.nadi2.client.ui.resources.vault_note
import com.nadi2.client.ui.resources.vault_otp
import com.nadi2.client.ui.resources.vault_password
import com.nadi2.client.ui.resources.vault_phone
import com.nadi2.client.ui.resources.vault_remove
import com.nadi2.client.ui.resources.vault_remove_body
import com.nadi2.client.ui.resources.vault_remove_title
import com.nadi2.client.ui.resources.vault_search
import com.nadi2.client.ui.resources.vault_show
import com.nadi2.client.ui.resources.vault_site
import com.nadi2.client.ui.resources.vault_type
import com.nadi2.client.ui.resources.vault_unreadable
import com.nadi2.client.ui.resources.vault_used
import com.nadi2.client.ui.resources.vault_username
import com.nadi2.client.ui.resources.vault_value
import com.nadi2.client.ui.resources.vault_variable
import com.nadi2.client.ui.resources.vault_variables
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.whenText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Settings, Vault: the section's pages. [account] knows how the person can say who they are. */
class VaultArea(private val viewModel: VaultViewModel, private val account: AccountViewModel) : SettingsArea {
    override fun open() = viewModel.load()

    override fun leave() = viewModel.leave()

    override fun back(): Boolean = viewModel.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val item = state.item
        val editor = state.editor
        val review = state.import
        return buildList {
            add(SettingsAreaPage("vault", stringResource(Res.string.settings_vault)) { ItemsPage(viewModel, state) })
            if (state.adding) add(SettingsAreaPage("add", stringResource(Res.string.vault_add)) { AddPage(viewModel) })
            if (item != null) {
                val title = item.shownTitle()
                add(SettingsAreaPage("item:${item.name}", title) { ItemPage(viewModel, state, item, title) })
                if (state.usesOpen) add(SettingsAreaPage("uses", stringResource(Res.string.vault_activity)) { UsesPage(state) })
            }
            if (editor != null) add(SettingsAreaPage(editor, editor.item?.shownTitle() ?: stringResource(editor.kind.newLabel)) { VaultEditorPage(viewModel, state, editor) })
            if (review != null) add(SettingsAreaPage("import", stringResource(Res.string.vault_import)) { ImportPage(viewModel, state, review) })
        }
    }

    @Composable
    override fun Questions() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val item = state.item
        if (state.removing && item != null) ConfirmDialog(
            stringResource(Res.string.vault_remove_title, item.shownTitle()), stringResource(Res.string.vault_remove_body), stringResource(Res.string.vault_remove),
            viewModel::remove, viewModel::keep, destructive = true,
        )
        val identity by viewModel.identity.state.collectAsStateWithLifecycle()
        val signsIn by account.state.collectAsStateWithLifecycle()
        val security = signsIn.security
        if (identity.step == DataStep.ConfirmIdentity) {
            if (security != null) DataQuestions(viewModel.identity, security) else LaunchedEffect(Unit) { account.load() }
        }
    }
}

// ---- how an item shows ----

/** A card without a title of its own is called by its brand and last digits. */
internal fun VaultItem.shownTitle(): String = preview?.card?.let { card -> "${card.brand} ${card.last4}".takeIf { title == "${card.brand} \u00b7\u00b7 ${card.last4}" } } ?: title.ifEmpty { name }

internal val VaultKind.label get() = when (this) {
    VaultKind.LOGIN -> Res.string.vault_login
    VaultKind.CARD -> Res.string.vault_card
    VaultKind.CONTACT -> Res.string.vault_contact
    VaultKind.API_KEY -> Res.string.vault_key
    VaultKind.VARIABLE -> Res.string.vault_variable
}

private val VaultKind.manyLabel get() = when (this) {
    VaultKind.LOGIN -> Res.string.vault_logins
    VaultKind.CARD -> Res.string.vault_cards
    VaultKind.CONTACT -> Res.string.vault_contacts
    VaultKind.API_KEY -> Res.string.vault_keys
    VaultKind.VARIABLE -> Res.string.vault_variables
}

private val VaultKind.newLabel get() = when (this) {
    VaultKind.LOGIN -> Res.string.vault_new_login
    VaultKind.CARD -> Res.string.vault_new_card
    VaultKind.CONTACT -> Res.string.vault_new_contact
    VaultKind.API_KEY -> Res.string.vault_new_key
    VaultKind.VARIABLE -> Res.string.vault_new_variable
}

private val VaultKind.icon: ImageVector get() = when (this) {
    VaultKind.LOGIN -> Nadi2Icons.KeyRound
    VaultKind.CARD -> Nadi2Icons.CreditCard
    VaultKind.CONTACT -> Nadi2Icons.User
    VaultKind.API_KEY -> Nadi2Icons.Key
    VaultKind.VARIABLE -> Nadi2Icons.Terminal
}

/** What tells two of a kind apart: the user name and site, when a card expires, who a contact is. */
@Composable
private fun VaultItem.subtitle(): String {
    val site = VaultRules.host(origin).takeIf { origin.isNotEmpty() && it != title }
    return when (auth?.kind) {
        null -> stringResource(Res.string.vault_unreadable)
        VaultKind.LOGIN -> listOfNotNull(preview?.username?.takeIf { it.isNotEmpty() }, site)
        VaultKind.CARD -> {
            val today = Clock.System.now().toLocalDateTime(TimeZone.UTC)
            val card = preview?.card
            val expired = card != null && (card.expYear < today.year || card.expYear == today.year && card.expMonth < today.month.number)
            listOfNotNull(card?.let { stringResource(if (expired) Res.string.vault_expired else Res.string.vault_expires, VaultRules.expiryText(it.expMonth, it.expYear)) }, note.ifEmpty { null })
        }
        VaultKind.CONTACT -> preview?.contact?.let { contact ->
            listOfNotNull(contact.name.takeIf { it != title }, listOfNotNull(contact.line1, contact.city).joinToString(", ").ifEmpty { null }, contact.phone, contact.email).take(2)
        }.orEmpty()
        VaultKind.API_KEY -> listOfNotNull(stringResource(Res.string.vault_key), site)
        VaultKind.VARIABLE -> listOf("$" + VaultRules.variableName(name))
    }.let { if (it is List<*>) it.joinToString(", ") else it.toString() }
}

/** A login's site by its letter, as a site's own mark would stand out; everything else by its kind. */
@Composable
private fun Tile(item: VaultItem, size: Dp = if (Nadi2Theme.isDesktop) 32.dp else 36.dp) {
    val colors = Nadi2Theme.colors
    val letter = if (item.auth?.kind == VaultKind.LOGIN) VaultRules.letter(item.origin, item.title) else null
    Box(
        Modifier.size(size).clip(RoundedCornerShape(9.dp)).background(if (letter != null) colors.foreground else colors.secondary).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null) Text(letter, color = colors.background, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
        else Nadi2Icon(item.auth?.kind?.icon ?: Nadi2Icons.KeyRound, 17.dp, colors.foreground)
    }
}

// ---- the list ----

@Composable
private fun ItemsPage(viewModel: VaultViewModel, state: VaultState) {
    val items = state.items
    if (items == null) {
        if (state.loadError != null) RetryLine(state.loadError.text(), viewModel::load) else Spinner()
        return
    }
    val kind = state.shownKind
    val typed = if (state.searches) viewModel.search.text.trim().toString().lowercase() else ""
    val rows = items.filter { kind == null || it.auth?.kind == kind }.map { Triple(it, it.shownTitle(), it.subtitle()) }
        .filter { (item, title, line) -> typed.isEmpty() || listOf(title, line, item.origin, item.name).any { typed in it.lowercase() } }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        if (state.loadError != null) RetryLine(state.loadError.text(), viewModel::load)
        if (state.searches) SearchField(viewModel.search, Modifier.fillMaxWidth(), stringResource(Res.string.vault_search), onClear = { viewModel.search.edit { replace(0, length, "") } })
        if (state.counts.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Filter(stringResource(Res.string.vault_all), items.size, kind == null) { viewModel.show(null) }
            for ((each, count) in state.counts) Filter(stringResource(each.manyLabel), count, kind == each) { viewModel.show(each) }
        }
        val add = stringResource(Res.string.vault_add)
        SettingsSection(stringResource(Res.string.vault_items), footer = if (items.isEmpty()) stringResource(Res.string.vault_empty) else null) {
            for ((item, title, line) in rows) {
                row(
                    title, subtitle = line.ifEmpty { null }, trailing = SettingsTrailing.Chevron, onClick = { viewModel.open(item) },
                    leading = { Tile(item) }, subtitleLines = 1,
                )
            }
            row(add, icon = Nadi2Icons.Plus, onClick = viewModel::chooseNew)
        }
        if (rows.isEmpty() && typed.isNotEmpty()) EmptyState(stringResource(Res.string.vault_no_matches), "", Modifier.fillMaxWidth(), icon = Nadi2Icons.SearchX, compact = true)
    }
    if (state.addresses.isNotEmpty()) Addresses(state.addresses)
}

@Composable
private fun Filter(label: String, count: Int, chosen: Boolean, onClick: () -> Unit) =
    Nadi2Button("$label $count", onClick, Modifier.semantics { this.selected = chosen }, variant = if (chosen) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = true)

/** The addresses the bots sign up and receive mail with, beside the logins they use. */
@Composable
private fun Addresses(rows: List<BotAddress>) = SettingsSection(stringResource(Res.string.vault_addresses)) {
    for (row in rows) row(row.botName, icon = Nadi2Icons.Mail, subtitle = row.address, trailing = SettingsTrailing.Custom { CopyIcon(row.address, row.address) })
}

@Composable
private fun AddPage(viewModel: VaultViewModel) {
    val kinds = VaultKind.entries.map { it to stringResource(it.label) }
    val labels = stringResource(Res.string.vault_username) to stringResource(Res.string.vault_password)
    val import = stringResource(Res.string.vault_import)
    val picker = rememberAttachmentPicker { files -> files.firstOrNull()?.let { viewModel.review(it.body, it.discard) } }
    SettingsSection(null) { for ((kind, label) in kinds) row(label, icon = kind.icon, trailing = SettingsTrailing.Chevron, onClick = { viewModel.add(kind, labels) }) }
    if (AttachSource.FILES in picker.sources) SettingsSection(null, footer = stringResource(Res.string.vault_import_help)) {
        row(import, icon = Nadi2Icons.FileUp, trailing = SettingsTrailing.Chevron, onClick = { picker.pick(AttachSource.FILES, 1) })
    }
}

// ---- one item ----

/** One line of an item. [copy] is what Copy takes, only while the value itself is in sight. */
private class Detail(val label: String, val value: String, val copy: String? = null, val mono: Boolean = false, val reveals: Boolean = false)

private const val MASK = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022"

@Composable
private fun ItemPage(viewModel: VaultViewModel, state: VaultState, item: VaultItem, title: String) {
    val colors = Nadi2Theme.colors
    val identity by viewModel.identity.state.collectAsStateWithLifecycle()
    val revealing = identity.busy || identity.step != null
    val kind = item.kind
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Tile(item, 40.dp)
        Text(stringResource(kind?.label ?: Res.string.vault_unreadable), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
    // Asking who is there says what is wrong in its own dialog.
    if (identity.step == null) identity.issue?.let { ErrorLine(it.botWriteText().text()) }
    if (!state.removing) state.problem?.let { ErrorLine(it.text()) }
    for (drop in state.drops) Text(stringResource(drop.words), color = colors.warning, style = Nadi2Theme.type.secondary)
    val details = item.details(state)
    if (details.isNotEmpty()) SettingsSection(null) {
        for (detail in details) custom { DetailRow(detail, shown = state.secret != null, revealing = revealing, onReveal = if (state.secret != null) viewModel::hide else viewModel::reveal) }
    }
    val latest = state.uses.firstOrNull()
    if (state.usesError != null) RetryLine(state.usesError.text(), viewModel::readUses)
    else if (latest != null) {
        val used = stringResource(Res.string.vault_used, whenText(latest.at), latest.botName)
        SettingsSection(null) { row(used, icon = Nadi2Icons.History, trailing = SettingsTrailing.Chevron, onClick = viewModel::openUses) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Button(stringResource(Res.string.vault_remove), viewModel::askToRemove, variant = ButtonVariant.SECONDARY, ink = colors.destructive, icon = Nadi2Icons.Trash2, enabled = !state.busy, busy = state.busy)
        Spacer(Modifier.weight(1f))
        if (kind != null) Nadi2Button(stringResource(Res.string.vault_edit), { viewModel.edit(title) }, enabled = !state.busy && !revealing)
    }
}

@Composable
private fun VaultItem.details(state: VaultState): List<Detail> {
    val secret = state.secret
    return buildList {
        when (kind) {
            null -> Unit
            VaultKind.LOGIN -> loginDetails(this@details, secret)
            VaultKind.CARD -> {
                val card = preview?.card
                val shown = secret?.card
                if (card != null) {
                    add(Detail(stringResource(Res.string.vault_card_number), shown?.number?.chunked(4)?.joinToString(" ") ?: "\u2022\u2022\u2022\u2022 ${card.last4}", shown?.number, mono = true, reveals = true))
                    val expiry = VaultRules.expiryText(card.expMonth, card.expYear)
                    add(Detail(stringResource(Res.string.vault_expiry), expiry, expiry))
                    add(Detail(stringResource(Res.string.vault_code), if (shown != null) shown.cvc.orEmpty() else "\u2022\u2022\u2022", shown?.cvc, mono = true))
                    card.name?.let { add(Detail(stringResource(Res.string.vault_card_name), it, it)) }
                    // A contact removed since the card was saved is no billing address.
                    state.items.orEmpty().firstOrNull { it.name == card.billing && it.auth?.kind == VaultKind.CONTACT }?.let { add(Detail(stringResource(Res.string.vault_billing), it.shownTitle())) }
                }
            }
            VaultKind.CONTACT -> preview?.contact?.let { contact ->
                contact.name?.let { add(Detail(stringResource(Res.string.vault_full_name), it, it)) }
                contact.address().takeIf { it.isNotEmpty() }?.let { add(Detail(stringResource(Res.string.vault_address), it, it)) }
                contact.phone?.let { add(Detail(stringResource(Res.string.vault_phone), it, it)) }
                contact.email?.let { add(Detail(stringResource(Res.string.vault_email), it, it)) }
            }
            VaultKind.API_KEY, VaultKind.VARIABLE -> {
                if (kind == VaultKind.VARIABLE) {
                    val variable = "$" + VaultRules.variableName(name)
                    add(Detail(stringResource(Res.string.vault_variable), variable, variable, mono = true))
                } else {
                    add(Detail(stringResource(Res.string.vault_site), origin, origin))
                    val type = when (auth?.type) {
                        "header" -> stringResource(Res.string.vault_header_is, auth?.name.orEmpty())
                        "basic" -> stringResource(Res.string.vault_basic_is, auth?.username.orEmpty())
                        else -> stringResource(Res.string.vault_bearer)
                    }
                    add(Detail(stringResource(Res.string.vault_type), type))
                }
                add(Detail(stringResource(Res.string.vault_value), secret?.value ?: MASK, secret?.value, mono = true, reveals = true))
            }
        }
        if (note.isNotEmpty()) add(Detail(stringResource(Res.string.vault_note), note))
        if (kind != null) botsLine(state).takeIf { it.isNotEmpty() }?.let { add(Detail(stringResource(Res.string.vault_bots), it)) }
    }
}

@Composable
private fun MutableList<Detail>.loginDetails(item: VaultItem, secret: VaultSecret?) {
    add(Detail(stringResource(Res.string.vault_site), VaultRules.host(item.origin), item.origin))
    if (!item.alsoOn.isNullOrEmpty()) add(Detail(stringResource(Res.string.vault_also_on), item.alsoOn.orEmpty().joinToString(", ") { it.substringAfter("://").substringBefore('/') }))
    val fields = secret?.fields
    if (fields != null) fields.forEachIndexed { index, field -> add(Detail(field.label, field.value, field.value, mono = field.hidden, reveals = index == 0)) }
    else {
        item.preview?.username?.let { add(Detail(stringResource(Res.string.vault_username), it, it)) }
        add(Detail(stringResource(Res.string.vault_password), MASK, mono = true, reveals = true))
    }
    // Shown and hidden with the password: one answer holds both.
    if (item.preview?.otp == true || secret?.otp != null) add(Detail(stringResource(Res.string.vault_otp), secret?.otp ?: MASK, secret?.otp, mono = true))
}

private fun VaultContact.address(): String = listOfNotNull(
    line1, line2, listOfNotNull(city, listOfNotNull(region, postalCode).joinToString(" ").ifEmpty { null }).joinToString(", ").ifEmpty { null }, country,
).joinToString("\n")

/** Which bots may use it, or nothing when every bot may. */
@Composable
private fun VaultItem.botsLine(state: VaultState): String {
    val limit = when {
        kind == VaultKind.CONTACT -> null
        policy == VaultItem.BLOCK -> stringResource(Res.string.vault_block)
        policy == VaultItem.ASK -> stringResource(Res.string.vault_ask)
        else -> null
    }
    val bots = if (policy == VaultItem.BLOCK || allBots != false) null else {
        val names = state.bots?.filter { it.id in botIds }?.map { it.name }
        // Never "No bots" before their names are known.
        when {
            botIds.isEmpty() || names?.isEmpty() == true -> stringResource(Res.string.vault_no_bots)
            names == null -> stringResource(Res.string.vault_chosen_bots)
            else -> names.joinToString(", ")
        }
    }
    return listOfNotNull(limit, bots).joinToString("\n")
}

@Composable
private fun DetailRow(detail: Detail, shown: Boolean, revealing: Boolean, onReveal: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val hidden = stringResource(Res.string.vault_hidden)
    Row(
        Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
    ) {
        Column(Modifier.weight(1f)) {
            Text(detail.label, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            Text(
                detail.value, if (detail.value.startsWith("\u2022")) Modifier.semantics { contentDescription = hidden } else Modifier, color = colors.foreground,
                style = if (detail.mono) Nadi2Theme.type.secondary.copy(fontFamily = FontFamily.Monospace) else Nadi2Theme.type.body,
            )
        }
        if (detail.reveals) Nadi2IconButton(
            if (shown) Nadi2Icons.EyeOff else Nadi2Icons.Eye, stringResource(if (shown) Res.string.vault_hide else Res.string.vault_show), onReveal,
            tint = colors.mutedForeground, iconSize = if (desktop) 16.dp else 20.dp, size = if (desktop) 28.dp else 40.dp, enabled = !revealing,
        )
        if (!detail.copy.isNullOrEmpty()) CopyIcon(detail.copy, detail.label)
    }
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun CopyIcon(text: String, label: String) {
    val clipboard = LocalClipboardManager.current
    val desktop = Nadi2Theme.isDesktop
    var copied by remember(text) { mutableStateOf(false) }
    Nadi2IconButton(
        if (copied) Nadi2Icons.Check else Nadi2Icons.Copy, if (copied) stringResource(Res.string.chat_copied) else stringResource(Res.string.vault_copy, label),
        {
            clipboard.setText(AnnotatedString(text))
            copied = true
        },
        tint = Nadi2Theme.colors.mutedForeground, iconSize = if (desktop) 15.dp else 19.dp, size = if (desktop) 28.dp else 40.dp,
    )
}

private val VaultDrop.words get() = when (this) {
    VaultDrop.ASK -> Res.string.vault_drop_ask
    VaultDrop.BLOCK -> Res.string.vault_drop_block
    VaultDrop.BOTS -> Res.string.vault_drop_bots
    VaultDrop.ALSO_ON -> Res.string.vault_drop_also_on
    VaultDrop.KEY -> Res.string.vault_drop_key
}

@Composable
private fun UsesPage(state: VaultState) {
    val rows = state.uses.map { use ->
        val where = listOfNotNull(use.chat?.title?.takeIf { it != use.botName }, use.site?.let(VaultRules::host)).joinToString("\n")
        Triple(use.botName, where, whenText(use.at))
    }
    SettingsSection(null) { for ((bot, where, at) in rows) row(bot, subtitle = where.ifEmpty { null }, trailing = SettingsTrailing.Value(at)) }
}

// ---- logins from another password manager ----

private val ImportReason.label get() = when (this) {
    ImportReason.DUPLICATE -> Res.string.vault_import_saved
    ImportReason.REPEAT -> Res.string.vault_import_repeat
    ImportReason.NOT_HTTPS -> Res.string.vault_import_not_https
    ImportReason.NO_PASSWORD -> Res.string.vault_import_no_password
    ImportReason.LIMIT -> Res.string.vault_import_full
    ImportReason.INVALID -> Res.string.vault_import_not_saved
}

@Composable
private fun ImportPage(viewModel: VaultViewModel, state: VaultState, review: VaultImportReview) {
    val colors = Nadi2Theme.colors
    val plan = review.plan
    val result = review.result
    if (plan == null) ErrorLine(
        stringResource(
            when (review.problem) {
                ImportFileProblem.TOO_LARGE -> Res.string.vault_import_too_large
                ImportFileProblem.NO_LOGINS -> Res.string.vault_import_no_logins
                else -> Res.string.vault_import_unreadable
            },
        ),
    ) else {
        val rows = listOf(stringResource(if (result != null) Res.string.vault_import_added else Res.string.vault_import_to_add) to plan.adds(result)) +
            plan.counts(result).map { (reason, count) -> stringResource(reason.label) to count }
        SettingsSection(null) { for ((label, count) in rows) row(label, trailing = SettingsTrailing.Value(count.toString())) }
        val problems = plan.problems(result)
        if (problems.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
            for (problem in problems.take(PROBLEMS_SHOWN)) {
                val words = listOf(problem.label, stringResource(problem.reason.label)).filter { it.isNotEmpty() }.joinToString(", ")
                Text(stringResource(Res.string.vault_import_row, problem.line, words), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            if (problems.size > PROBLEMS_SHOWN) Text(stringResource(Res.string.vault_import_more, problems.size - PROBLEMS_SHOWN), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        if (result != null || plan.rows.isNotEmpty()) {
            Text(stringResource(if (result != null) Res.string.vault_import_delete else Res.string.vault_import_bots), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
    state.problem?.let {
        ErrorLine(it.text())
        Text(stringResource(Res.string.vault_import_again), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        if (plan == null || result != null) Nadi2Button(stringResource(Res.string.vault_done), { viewModel.back() })
        else Nadi2Button(stringResource(Res.string.vault_import_action), viewModel::import, enabled = plan.rows.isNotEmpty(), busy = state.busy)
    }
}

/** The counts already say how many; a long export would bury the review. */
private const val PROBLEMS_SHOWN = 5
