package com.nadi2.client.ui.organization

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.OPENAI_COMPATIBLE
import com.nadi2.client.data.models.ProviderOffer
import com.nadi2.client.data.organizations.NewOrganizationModel
import com.nadi2.client.data.organizations.OrganizationLogin
import com.nadi2.client.data.organizations.OrganizationVault
import com.nadi2.client.data.organizations.websiteOrigin
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.apps.words
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.modelLogo
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.org_apps_footer
import com.nadi2.client.ui.resources.org_apps_people
import com.nadi2.client.ui.resources.org_apps_shared
import com.nadi2.client.ui.resources.org_apps_space_needed
import com.nadi2.client.ui.resources.org_integrations_none
import com.nadi2.client.ui.resources.org_login_add
import com.nadi2.client.ui.resources.org_login_again
import com.nadi2.client.ui.resources.org_login_bots
import com.nadi2.client.ui.resources.org_login_bots_count
import com.nadi2.client.ui.resources.org_login_bots_none
import com.nadi2.client.ui.resources.org_login_delete
import com.nadi2.client.ui.resources.org_login_every_bot
import com.nadi2.client.ui.resources.org_login_line
import com.nadi2.client.ui.resources.org_login_no_bot
import com.nadi2.client.ui.resources.org_login_save
import com.nadi2.client.ui.resources.org_login_sign_in
import com.nadi2.client.ui.resources.org_login_sign_out
import com.nadi2.client.ui.resources.org_login_sign_out_footer
import com.nadi2.client.ui.resources.org_login_signed_in
import com.nadi2.client.ui.resources.org_login_signed_out
import com.nadi2.client.ui.resources.org_login_website
import com.nadi2.client.ui.resources.org_login_website_wrong
import com.nadi2.client.ui.resources.org_logins
import com.nadi2.client.ui.resources.org_logins_footer
import com.nadi2.client.ui.resources.org_logins_unavailable
import com.nadi2.client.ui.resources.org_model_add
import com.nadi2.client.ui.resources.org_model_add_title
import com.nadi2.client.ui.resources.org_model_compatible
import com.nadi2.client.ui.resources.org_model_id
import com.nadi2.client.ui.resources.org_model_id_hint
import com.nadi2.client.ui.resources.org_model_key
import com.nadi2.client.ui.resources.org_model_key_hint
import com.nadi2.client.ui.resources.org_model_model
import com.nadi2.client.ui.resources.org_model_name
import com.nadi2.client.ui.resources.org_model_name_hint
import com.nadi2.client.ui.resources.org_model_provider
import com.nadi2.client.ui.resources.org_model_remove
import com.nadi2.client.ui.resources.org_model_url
import com.nadi2.client.ui.resources.org_models_footer
import com.nadi2.client.ui.resources.org_models_none
import com.nadi2.client.ui.resources.org_models_title
import com.nadi2.client.ui.resources.org_name
import com.nadi2.client.ui.resources.org_sign_in_button_label
import com.nadi2.client.ui.resources.org_sign_in_button_label_hint
import com.nadi2.client.ui.resources.org_sign_in_heading
import com.nadi2.client.ui.resources.org_sign_in_heading_hint
import com.nadi2.client.ui.resources.org_sign_in_on_page
import com.nadi2.client.ui.resources.org_sign_in_on_page_text
import com.nadi2.client.ui.resources.org_sign_in_page
import com.nadi2.client.ui.resources.org_sign_in_password
import com.nadi2.client.ui.resources.org_sign_in_password_label
import com.nadi2.client.ui.resources.org_sign_in_password_label_hint
import com.nadi2.client.ui.resources.org_sign_in_text
import com.nadi2.client.ui.resources.org_sign_in_username
import com.nadi2.client.ui.resources.org_sign_in_username_label
import com.nadi2.client.ui.resources.org_sign_in_username_label_hint
import com.nadi2.client.ui.resources.org_vault_none
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The models everyone in the organization can choose, and the form that adds one. */
@Composable
internal fun ModelsPage(model: OrganizationSettings, state: OrganizationUi, organization: String) {
    val connections = state.models.value?.connections ?: return state.models.error?.let { RetryLine(it.organizationText(), model::retry) } ?: Spinner()
    val none = stringResource(Res.string.org_models_none)
    val remove = stringResource(Res.string.org_model_remove)
    val compatible = stringResource(Res.string.org_model_compatible)
    val colors = Nadi2Theme.colors
    SettingsSection(stringResource(Res.string.org_models_title), footer = stringResource(Res.string.org_models_footer, organization)) {
        if (connections.isEmpty()) row(none)
        for (one in connections) {
            val name = one.label.ifEmpty { one.modelId }
            val offer = state.offers?.firstOrNull { it.provider == one.provider }
            val provider = if (one.provider == OPENAI_COMPATIBLE) compatible else offer?.name ?: one.provider
            val what = offer?.models?.firstOrNull { it.id == one.modelId }?.label ?: one.modelId
            val logo = modelLogo(ModelChoice(one.provider, one.modelId, what, recommended = false), colors)
            row(name, icon = logo?.first ?: Nadi2Icons.Cpu, iconTint = logo?.second, subtitle = "$provider, $what", trailing = SettingsTrailing.Custom {
                RowMenu(name, listOf(MenuItem(remove, Nadi2Icons.Trash2, destructive = true) { model.ask(OrganizationQuestion.RemoveModel(one)) }))
            })
        }
    }
    val offers = state.offers
    if (offers.isNullOrEmpty()) Problem(state) else NewModelForm(model, state, offers)
}

@Composable
private fun NewModelForm(model: OrganizationSettings, state: OrganizationUi, offers: List<ProviderOffer>) = FormCard(stringResource(Res.string.org_model_add_title)) {
    val form = model.newModel
    val offer = offers.firstOrNull { it.provider == form.provider } ?: offers.first()
    val server = offer.isServer
    val compatible = stringResource(Res.string.org_model_compatible)
    val url = form.url.text.toString().trim()
    val modelId = if (server || offer.models.isEmpty()) form.modelId.text.toString().trim() else form.model
    val key = form.key.text.toString().trim()
    val name = form.name.text.toString().trim()
    val ready = name.isNotEmpty() && modelId.isNotEmpty() && key.length >= SHORTEST_KEY && (!server || url.startsWith("https://") || url.startsWith("http://"))
    SideBySide(
        {
            val label = stringResource(Res.string.org_model_provider)
            LabelledField(label, it) { SelectField(label, offers.map { one -> SelectOption(one.provider, if (one.isServer) compatible else one.name) }, offer.provider, { chosen -> offers.firstOrNull { one -> one.provider == chosen }?.let(form::choose) }) }
        },
        { Field(form.name, stringResource(Res.string.org_model_name), stringResource(Res.string.org_model_name_hint), it, words = true) },
    )
    val typesModel: @Composable (Modifier) -> Unit = { Field(form.modelId, stringResource(Res.string.org_model_id), stringResource(Res.string.org_model_id_hint), it) }
    if (server) SideBySide({ Field(form.url, stringResource(Res.string.org_model_url), "https://", it) }, typesModel)
    else if (offer.models.isEmpty()) typesModel(Modifier)
    else {
        val label = stringResource(Res.string.org_model_model)
        LabelledField(label) { SelectField(label, offer.models.map { SelectOption(it.id, it.label) }, form.model, { form.model = it }) }
    }
    Field(form.key, stringResource(Res.string.org_model_key), stringResource(Res.string.org_model_key_hint), secret = true)
    if (state.asking == null) state.problem?.let { ErrorLine(it.organizationText()) }
    val add = { model.addModel(NewOrganizationModel(offer.provider, modelId, name, key, url.takeIf { server })) }
    Nadi2Button(stringResource(Res.string.org_model_add), add, if (Nadi2Theme.isDesktop) Modifier.align(Alignment.End) else Modifier.fillMaxWidth(), enabled = ready && !state.busy, busy = state.busy)
}

private const val SHORTEST_KEY = 8

@Composable
private fun Field(state: TextFieldState, label: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, words: Boolean = false, error: String? = null, help: String? = null) =
    LabelledField(label, modifier, help = help, error = error) { ProviderField(state, label, placeholder = hint, secret = secret, words = words, failed = error != null) }

/** A site by its letter, as in the person's own Vault. */
@Composable
private fun Letter(name: String) = Box(Modifier.size(if (Nadi2Theme.isDesktop) 32.dp else 36.dp).clip(RoundedCornerShape(9.dp)).background(Nadi2Theme.colors.foreground), Alignment.Center) {
    Text(name.trim().take(1).uppercase(), color = Nadi2Theme.colors.background, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
}

@Composable
private fun signedInText(login: OrganizationLogin) = stringResource(if (login.hasSession) Res.string.org_login_signed_in else Res.string.org_login_signed_out)

@Composable
private fun botsText(login: OrganizationLogin, vault: OrganizationVault): String {
    val count = vault.agents.count { it.id in login.botIds }
    return when {
        count == 0 -> stringResource(Res.string.org_login_no_bot)
        count == vault.agents.size && count > 1 -> stringResource(Res.string.org_login_every_bot)
        else -> pluralStringResource(Res.plurals.org_login_bots_count, count, count)
    }
}

/** The logins the organization shares. Nothing protected is on this page or read for it. */
@Composable
internal fun VaultPage(model: OrganizationSettings, state: OrganizationUi) {
    val vault = state.vault.value ?: return state.vault.error?.let { RetryLine(it.organizationText(), model::retry) } ?: Spinner()
    val desktop = Nadi2Theme.isDesktop
    val none = stringResource(Res.string.org_vault_none)
    val add = stringResource(Res.string.org_login_add)
    SettingsSection(stringResource(Res.string.org_logins), footer = stringResource(Res.string.org_logins_footer)) {
        if (vault.logins.isEmpty()) row(none)
        for (login in vault.logins) custom {
            PartsRow(onClick = { model.go(OrganizationPage.Login(login.id)) }) {
                val bots = botsText(login, vault)
                Letter(login.name)
                Named(login.name, if (desktop) login.site else stringResource(Res.string.org_login_line, bots, signedInText(login).replaceFirstChar { it.lowercase() }), Modifier.weight(1f))
                if (desktop) {
                    Quiet(bots, Modifier.width(90.dp))
                    Row(Modifier.width(120.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val ink = if (login.hasSession) Nadi2Theme.colors.success else Nadi2Theme.colors.mutedForeground
                        if (login.hasSession) Nadi2Icon(Nadi2Icons.Check, 14.dp, ink)
                        Text(signedInText(login), color = ink, style = Nadi2Theme.type.secondary, maxLines = 1)
                    }
                }
                GoOn()
            }
        }
        if (vault.signInAvailable) row(add, icon = Nadi2Icons.Plus, onClick = { model.go(OrganizationPage.NewLogin) })
    }
    if (!vault.signInAvailable) Quiet(stringResource(Res.string.org_logins_unavailable))
    Problem(state)
}

@Composable
internal fun NewLoginPage(model: OrganizationSettings, state: OrganizationUi) = FormCard(null) {
    val typed = model.loginWebsite.text.toString()
    val origin = websiteOrigin(typed)
    Field(model.loginName, stringResource(Res.string.org_name), "", words = true)
    Field(model.loginWebsite, stringResource(Res.string.org_login_website), "https://", error = stringResource(Res.string.org_login_website_wrong).takeIf { origin == null && typed.trim().length > "https://".length })
    if (state.asking == null) state.problem?.let { ErrorLine(it.organizationText()) }
    Nadi2Button(
        stringResource(Res.string.org_login_save), { origin?.let(model::addLogin) }, if (Nadi2Theme.isDesktop) Modifier.align(Alignment.End) else Modifier.fillMaxWidth(),
        enabled = origin != null && model.loginName.text.isNotBlank() && !state.busy, busy = state.busy,
    )
}

/** One shared login: whether it is signed in, and the bots that may use it. */
@Composable
internal fun LoginPage(model: OrganizationSettings, state: OrganizationUi, login: OrganizationLogin, lookOf: (String) -> String?) {
    val vault = state.vault.value ?: return
    val desktop = Nadi2Theme.isDesktop
    val red = Nadi2Theme.colors.destructive
    val website = stringResource(Res.string.org_login_website)
    SettingsSection(null) {
        row(website, icon = Nadi2Icons.Globe, subtitle = login.site)
        custom {
            PartsRow {
                Nadi2Icon(Nadi2Icons.KeyRound, if (desktop) 18.dp else 22.dp, Nadi2Theme.colors.mutedForeground, Modifier.padding(end = if (desktop) 0.dp else 2.dp))
                Named(signedInText(login), null, Modifier.weight(1f))
                if (vault.signInAvailable) Nadi2Button(
                    stringResource(if (login.hasSession) Res.string.org_login_again else Res.string.org_login_sign_in), { model.go(OrganizationPage.SignIn(login.id)) },
                    variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL,
                )
            }
        }
    }
    val none = stringResource(Res.string.org_login_bots_none)
    val severalSpaces = vault.agents.mapNotNull { it.spaceName }.distinct().size > 1
    SettingsSection(stringResource(Res.string.org_login_bots)) {
        if (vault.agents.isEmpty()) row(none)
        for (bot in vault.agents) row(
            bot.name, subtitle = bot.spaceName.takeIf { severalSpaces }, leading = { BotAvatar(lookOf(bot.id), bot.id, if (desktop) 28.dp else 34.dp) },
            trailing = SettingsTrailing.Switch(bot.id in login.botIds, enabled = !state.busy) { model.setBot(login, bot.id, it) },
        )
    }
    Problem(state)
    val signOut = stringResource(Res.string.org_login_sign_out)
    val delete = stringResource(Res.string.org_login_delete)
    SettingsSection(null, footer = stringResource(Res.string.org_login_sign_out_footer).takeIf { login.hasSession }) {
        if (login.hasSession) row(signOut, icon = Nadi2Icons.LogOut, onClick = { model.ask(OrganizationQuestion.SignOut(login)) })
        row(delete, icon = Nadi2Icons.Trash2, titleColor = red, iconTint = red, onClick = { model.ask(OrganizationQuestion.DeleteLogin(login)) })
    }
}

/** The name and password for a website, sent once. They are gone from the form as soon as it is sent. */
@Composable
internal fun SignInPage(model: OrganizationSettings, state: OrganizationUi, login: OrganizationLogin, form: SignInForm) {
    Text(stringResource(Res.string.org_sign_in_text), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    FormCard(null) {
        Field(form.url, stringResource(Res.string.org_sign_in_page), "https://")
        SideBySide(
            { Field(form.username, stringResource(Res.string.org_sign_in_username), "", it) },
            { Field(form.password, stringResource(Res.string.org_sign_in_password), "", it, secret = true) },
        )
    }
    FormCard(stringResource(Res.string.org_sign_in_on_page), footer = stringResource(Res.string.org_sign_in_on_page_text)) {
        SideBySide(
            { Field(form.usernameLabel, stringResource(Res.string.org_sign_in_username_label), stringResource(Res.string.org_sign_in_username_label_hint), it) },
            { Field(form.passwordLabel, stringResource(Res.string.org_sign_in_password_label), stringResource(Res.string.org_sign_in_password_label_hint), it) },
        )
        SideBySide(
            { Field(form.buttonLabel, stringResource(Res.string.org_sign_in_button_label), stringResource(Res.string.org_sign_in_button_label_hint), it) },
            { Field(form.heading, stringResource(Res.string.org_sign_in_heading), stringResource(Res.string.org_sign_in_heading_hint), it) },
        )
    }
    Problem(state)
    Column(Modifier.fillMaxWidth()) {
        Nadi2Button(
            stringResource(Res.string.org_login_sign_in), { model.signIn(login) }, if (Nadi2Theme.isDesktop) Modifier.align(Alignment.End) else Modifier.fillMaxWidth(),
            enabled = form.complete && !state.busy, busy = state.busy,
        )
    }
}

/** The apps and tool servers the organization's people have connected, by number and not by name of person. */
@Composable
internal fun AppsPage(model: OrganizationSettings, state: OrganizationUi, reachable: Boolean) {
    if (!reachable) return Quiet(stringResource(Res.string.org_apps_space_needed))
    val apps = state.apps.value ?: return state.apps.error?.let { RetryLine(it.organizationText(), model::retry) } ?: Spinner()
    val none = stringResource(Res.string.org_integrations_none)
    val shared = stringResource(Res.string.org_apps_shared)
    val names = apps.map { it.title() }
    val counts = apps.map { pluralStringResource(Res.plurals.org_apps_people, it.connectedMembers, it.connectedMembers) }
    SettingsSection(null, footer = stringResource(Res.string.org_apps_footer)) {
        if (apps.isEmpty()) row(none)
        for ((i, app) in apps.withIndex()) row(names[i], icon = if (app.isServer) Nadi2Icons.Wrench else Nadi2Icons.Blocks, subtitle = counts[i].takeUnless { app.shared && app.connectedMembers == 0 }, trailing = shared.takeIf { app.shared }?.let(SettingsTrailing::Value))
    }
}
