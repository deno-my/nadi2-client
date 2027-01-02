package com.nadi2.client.ui.organization

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.organizations.MAX_ORGANIZATION_NAME
import com.nadi2.client.data.organizations.MembersRefusal
import com.nadi2.client.data.organizations.OrganizationApp
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.NameQuestion
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.extra_members_refused_plan
import com.nadi2.client.ui.resources.org_and
import com.nadi2.client.ui.resources.org_and_more
import com.nadi2.client.ui.resources.org_apps_other
import com.nadi2.client.ui.resources.org_apps_servers
import com.nadi2.client.ui.resources.org_changed_elsewhere
import com.nadi2.client.ui.resources.org_create
import com.nadi2.client.ui.resources.org_delete
import com.nadi2.client.ui.resources.org_delete_confirm
import com.nadi2.client.ui.resources.org_delete_text
import com.nadi2.client.ui.resources.org_delete_title
import com.nadi2.client.ui.resources.org_delete_type
import com.nadi2.client.ui.resources.org_domains
import com.nadi2.client.ui.resources.org_integrations
import com.nadi2.client.ui.resources.org_integrations_none
import com.nadi2.client.ui.resources.org_invite_people
import com.nadi2.client.ui.resources.org_login_add
import com.nadi2.client.ui.resources.org_login_delete_text
import com.nadi2.client.ui.resources.org_login_delete_title
import com.nadi2.client.ui.resources.org_login_sign_out_confirm
import com.nadi2.client.ui.resources.org_login_sign_out_text
import com.nadi2.client.ui.resources.org_login_sign_out_title
import com.nadi2.client.ui.resources.org_members
import com.nadi2.client.ui.resources.org_model_remove
import com.nadi2.client.ui.resources.org_model_remove_text
import com.nadi2.client.ui.resources.org_model_remove_title
import com.nadi2.client.ui.resources.org_models
import com.nadi2.client.ui.resources.org_models_count
import com.nadi2.client.ui.resources.org_models_none
import com.nadi2.client.ui.resources.org_name
import com.nadi2.client.ui.resources.org_name_label
import com.nadi2.client.ui.resources.org_new
import com.nadi2.client.ui.resources.org_new_text
import com.nadi2.client.ui.resources.org_people
import com.nadi2.client.ui.resources.org_people_count
import com.nadi2.client.ui.resources.org_people_invited
import com.nadi2.client.ui.resources.org_rename
import com.nadi2.client.ui.resources.org_rename_title
import com.nadi2.client.ui.resources.org_shared
import com.nadi2.client.ui.resources.org_shared_footer
import com.nadi2.client.ui.resources.org_sign_in_title
import com.nadi2.client.ui.resources.org_vault
import com.nadi2.client.ui.resources.org_vault_count
import com.nadi2.client.ui.resources.org_vault_none
import com.nadi2.client.ui.resources.settings_people
import com.nadi2.client.ui.spaces.OrganizationsState
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Settings, Organization: the section's pages. */
class OrganizationArea(
    private val model: OrganizationSettings,
    /** The colour or photo of a bot the app knows. */
    private val lookOf: (botId: String) -> String? = { null },
    /** Shows the plans to choose from. */
    private val onPlans: () -> Unit = {},
) : SettingsArea {
    override fun open() = model.open()

    override fun leave() = model.leave()

    override fun back(): Boolean = model.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by model.state.collectAsStateWithLifecycle()
        val all by model.all.collectAsStateWithLifecycle()
        return listOf(SettingsAreaPage("organization", stringResource(Res.string.settings_people)) { Overview(model, state, all) }) +
            state.pages.mapNotNull { page(it, state, all) }
    }

    @Composable
    private fun page(page: OrganizationPage, state: OrganizationUi, all: OrganizationsState): SettingsAreaPage? = when (page) {
        OrganizationPage.Members -> SettingsAreaPage(page, stringResource(Res.string.org_members)) { MembersPage(model, state, onPlans.takeIf { all.active?.canManage == true }) }
        OrganizationPage.Invite -> if (state.people.value?.changesPeopleOn(Nadi2Theme.isDesktop) != true) null else SettingsAreaPage(page, stringResource(Res.string.org_invite_people)) { InvitePage(model, state) }
        is OrganizationPage.Member -> state.people.value?.members?.firstOrNull { it.userId == page.userId }?.let { SettingsAreaPage(page, it.label) { MemberPage(model, state, it) } }
        OrganizationPage.Domains -> SettingsAreaPage(page, stringResource(Res.string.org_domains)) { DomainsPage(model, state) }
        OrganizationPage.Models -> SettingsAreaPage(page, stringResource(Res.string.org_models)) { ModelsPage(model, state, all.active?.name.orEmpty()) }
        OrganizationPage.Vault -> SettingsAreaPage(page, stringResource(Res.string.org_vault)) { VaultPage(model, state) }
        OrganizationPage.NewLogin -> SettingsAreaPage(page, stringResource(Res.string.org_login_add)) { NewLoginPage(model, state) }
        is OrganizationPage.Login -> login(state, page.id)?.let { SettingsAreaPage(page, it.name) { LoginPage(model, state, it, lookOf) } }
        is OrganizationPage.SignIn -> login(state, page.loginId)?.let { login ->
            model.signIn?.let { form -> SettingsAreaPage(page, stringResource(Res.string.org_sign_in_title, login.name)) { SignInPage(model, state, login, form) } }
        }
        OrganizationPage.Apps -> SettingsAreaPage(page, stringResource(Res.string.org_integrations)) { AppsPage(model, state, all.active?.reachable == true) }
    }

    private fun login(state: OrganizationUi, id: String) = state.vault.value?.logins?.firstOrNull { it.id == id }

    @Composable
    override fun Questions() {
        val state by model.state.collectAsStateWithLifecycle()
        val all by model.all.collectAsStateWithLifecycle()
        val now = all.active
        when (val asked = state.asking) {
            null -> Unit
            OrganizationQuestion.New -> NameQuestion(
                stringResource(Res.string.org_new), stringResource(Res.string.org_name_label), stringResource(Res.string.org_create), model::answered,
                message = stringResource(Res.string.org_new_text), onSent = {},
            ) { name -> model.create(name.take(MAX_ORGANIZATION_NAME)).also { if (it is Nadi2Result.Success) model.made(it.value) } }
            OrganizationQuestion.Rename -> NameQuestion(
                stringResource(Res.string.org_rename_title), stringResource(Res.string.org_name_label), stringResource(Res.string.org_rename), model::answered,
                initial = now?.name.orEmpty(),
            ) { model.rename(it.take(MAX_ORGANIZATION_NAME)) }
            OrganizationQuestion.Delete -> if (now != null) DeleteQuestion(now.name, state)
            is OrganizationQuestion.Budget -> BudgetQuestion(model, state, asked.member)
            is OrganizationQuestion.Invite -> InviteQuestion(model, state, asked)
            is OrganizationQuestion.RemoveMember -> RemoveQuestion(model, state, asked.member)
            is OrganizationQuestion.RemoveModel -> Sure(
                stringResource(Res.string.org_model_remove_title, asked.model.label.ifEmpty { asked.model.modelId }), stringResource(Res.string.org_model_remove_text), stringResource(Res.string.org_model_remove), state,
            ) { model.removeModel(asked.model) }
            is OrganizationQuestion.SignOut -> Sure(
                stringResource(Res.string.org_login_sign_out_title, asked.login.name), stringResource(Res.string.org_login_sign_out_text), stringResource(Res.string.org_login_sign_out_confirm), state,
            ) { model.signOut(asked.login) }
            is OrganizationQuestion.DeleteLogin -> Sure(
                stringResource(Res.string.org_login_delete_title, asked.login.name), stringResource(Res.string.org_login_delete_text), stringResource(Res.string.org_delete_confirm), state,
            ) { model.removeLogin(asked.login) }
        }
    }

    @Composable
    private fun Sure(title: String, text: String, confirm: String, state: OrganizationUi, onConfirm: () -> Unit) = Nadi2Dialog(model::answered) {
        ConfirmContent(title, text, confirm, onConfirm, model::answered, destructive = true, busy = state.busy, error = state.problem?.organizationText())
    }

    /** Asks for the name, as everything in the organization goes with it. */
    @Composable
    private fun DeleteQuestion(name: String, state: OrganizationUi) = Nadi2Dialog(model::answered) {
        val typed = rememberTextFieldState()
        ConfirmContent(
            stringResource(Res.string.org_delete_title, name), stringResource(Res.string.org_delete_text), stringResource(Res.string.org_delete_confirm),
            model::delete, model::answered, destructive = true, confirmEnabled = typed.text.toString().trim() == name.trim(), busy = state.busy, error = state.problem?.organizationText(),
        ) {
            Spacer(Modifier.height(Nadi2Spacing.md))
            val label = stringResource(Res.string.org_delete_type, name)
            LabelledField(label) { Nadi2TextField(typed, name, label = label) }
        }
    }
}

/**
 * What went wrong. A computer says why people cannot be invited on a plan without them; a phone says
 * nothing of plans.
 */
@Composable
internal fun Nadi2Error.organizationText(state: OrganizationUi? = null): String = when {
    this !is Nadi2Error.Http || code != MembersRefusal.PLAN || !Nadi2Theme.isDesktop -> userText()
    state?.people?.value?.extra != null -> stringResource(Res.string.extra_members_refused_plan)
    message.isNotBlank() -> message
    else -> userText()
}

/** Why the last change failed, or that someone else was first. A question shows its own. */
@Composable
internal fun Problem(state: OrganizationUi) {
    if (state.changedElsewhere) Said(stringResource(Res.string.org_changed_elsewhere))
    else if (state.asking == null) state.problem?.let { ErrorLine(it.organizationText(state)) }
}

@Composable
private fun Overview(model: OrganizationSettings, state: OrganizationUi, all: OrganizationsState) {
    val now = all.active ?: return Spinner()
    val desktop = Nadi2Theme.isDesktop
    val red = Nadi2Theme.colors.destructive
    val parts = model.parts
    val name = stringResource(Res.string.org_name)
    val rename = stringResource(Res.string.org_rename)
    val renames = now.canManage && parts.creates
    val askName = { model.ask(OrganizationQuestion.Rename) }
    SettingsSection(null) {
        row(
            name, icon = Nadi2Icons.Building2, subtitle = now.name,
            trailing = when {
                !renames -> null
                desktop -> SettingsTrailing.Button(rename, askName)
                else -> SettingsTrailing.Chevron
            },
            onClick = askName.takeIf { renames && !desktop },
        )
    }
    if (parts.people) {
        val members = stringResource(Res.string.org_members)
        val people = state.people.value
        val count = people?.members?.size ?: now.memberCount
        val invited = people?.invitations?.size ?: 0
        val said = when {
            invited > 0 -> pluralStringResource(Res.plurals.org_people_invited, count, count, invited)
            count > 0 -> pluralStringResource(Res.plurals.org_people_count, count, count)
            else -> null
        }
        SettingsSection(if (desktop) stringResource(Res.string.org_people) else null) {
            row(members, icon = Nadi2Icons.Users, subtitle = said, trailing = SettingsTrailing.Chevron, onClick = { model.go(OrganizationPage.Members) })
        }
    }
    if (now.administers) SharedSection(model, state, now.reachable)
    val problem = listOf(state.people, state.models, state.vault, state.apps).firstNotNullOfOrNull { it.error }
    if (problem != null) RetryLine(problem.organizationText(), model::retry)
    Problem(state)
    val new = stringResource(Res.string.org_new)
    val delete = stringResource(Res.string.org_delete)
    val creates = parts.creates && all.list.canCreateOrganization
    val deletes = parts.creates && all.canDelete(now)
    if (creates || deletes) SettingsSection(null) {
        if (creates) row(new, icon = Nadi2Icons.Plus, onClick = { model.ask(OrganizationQuestion.New) })
        if (deletes) row(delete, icon = Nadi2Icons.Trash2, titleColor = red, iconTint = red, onClick = { model.ask(OrganizationQuestion.Delete) })
    }
}

/** What owners and admins look after for everyone. A part the server has none of is left out. */
@Composable
private fun SharedSection(model: OrganizationSettings, state: OrganizationUi, reachable: Boolean) {
    val parts = model.parts
    val shared = state.models.value
    val showsModels = shared?.served == true
    if (!showsModels && !parts.vault && !parts.apps) return
    val models = stringResource(Res.string.org_models)
    val connections = shared?.connections?.size?.let { if (it == 0) stringResource(Res.string.org_models_none) else pluralStringResource(Res.plurals.org_models_count, it, it) }
    val vault = stringResource(Res.string.org_vault)
    val logins = state.vault.value?.logins?.size?.let { if (it == 0) stringResource(Res.string.org_vault_none) else pluralStringResource(Res.plurals.org_vault_count, it, it) }
    val integrations = stringResource(Res.string.org_integrations)
    val apps = state.apps.value?.takeIf { reachable }?.let { appNames(it) }
    SettingsSection(stringResource(Res.string.org_shared), footer = stringResource(Res.string.org_shared_footer)) {
        if (showsModels) row(models, icon = Nadi2Icons.Cpu, subtitle = connections, trailing = SettingsTrailing.Chevron, onClick = { model.go(OrganizationPage.Models) })
        if (parts.vault) row(vault, icon = Nadi2Icons.KeyRound, subtitle = logins, trailing = SettingsTrailing.Chevron, onClick = { model.go(OrganizationPage.Vault) })
        if (parts.apps) row(integrations, icon = Nadi2Icons.Blocks, subtitle = apps, trailing = SettingsTrailing.Chevron, onClick = { model.go(OrganizationPage.Apps) })
    }
}

/** "Google Workspace, Notion and 1 more". */
@Composable
private fun appNames(apps: List<OrganizationApp>): String {
    val names = apps.map { it.title() }
    return when (names.size) {
        0 -> stringResource(Res.string.org_integrations_none)
        1 -> names[0]
        2 -> stringResource(Res.string.org_and, names[0], names[1])
        else -> stringResource(Res.string.org_and_more, names[0], names[1], names.size - 2)
    }
}

@Composable
internal fun OrganizationApp.title(): String = name ?: stringResource(if (isServer) Res.string.org_apps_servers else Res.string.org_apps_other)
