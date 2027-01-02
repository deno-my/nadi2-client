package com.nadi2.client.ui.organization

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.models.ProviderOffer
import com.nadi2.client.data.organizations.ExtraMembersBill
import com.nadi2.client.data.organizations.InvitationsSent
import com.nadi2.client.data.organizations.MembersRefusal
import com.nadi2.client.data.organizations.NewOrganizationModel
import com.nadi2.client.data.organizations.OrganizationApp
import com.nadi2.client.data.organizations.OrganizationInvitation
import com.nadi2.client.data.organizations.OrganizationLogin
import com.nadi2.client.data.organizations.OrganizationMember
import com.nadi2.client.data.organizations.OrganizationModel
import com.nadi2.client.data.organizations.OrganizationPeople
import com.nadi2.client.data.organizations.OrganizationVault
import com.nadi2.client.data.organizations.OrganizationsApi
import com.nadi2.client.data.organizations.PeopleFilter
import com.nadi2.client.data.organizations.TypedBudget
import com.nadi2.client.data.organizations.WebsiteSignIn
import com.nadi2.client.data.organizations.typedAddresses
import com.nadi2.client.data.spaces.Organization
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.OrganizationsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The pages over the organization's first one. */
internal sealed interface OrganizationPage {
    data object Members : OrganizationPage

    data object Invite : OrganizationPage

    data class Member(val userId: String) : OrganizationPage

    data object Domains : OrganizationPage

    data object Models : OrganizationPage

    data object Vault : OrganizationPage

    data object NewLogin : OrganizationPage

    data class Login(val id: String) : OrganizationPage

    data class SignIn(val loginId: String) : OrganizationPage

    data object Apps : OrganizationPage
}

internal sealed interface OrganizationQuestion {
    data object New : OrganizationQuestion

    data object Rename : OrganizationQuestion

    data object Delete : OrganizationQuestion

    data class Budget(val member: OrganizationMember) : OrganizationQuestion

    /** [bill] says what they cost once they have joined. */
    data class Invite(val emails: List<String>, val bill: ExtraMembersBill) : OrganizationQuestion

    data class RemoveMember(val member: OrganizationMember) : OrganizationQuestion

    data class RemoveModel(val model: OrganizationModel) : OrganizationQuestion

    data class SignOut(val login: OrganizationLogin) : OrganizationQuestion

    data class DeleteLogin(val login: OrganizationLogin) : OrganizationQuestion
}

/** Something read from the server, or why it could not be. */
internal data class Part<T>(val value: T? = null, val error: Nadi2Error? = null)

internal data class OrganizationUi(
    /** The organization that the rest is of. */
    val id: String? = null,
    val pages: List<OrganizationPage> = emptyList(),
    val asking: OrganizationQuestion? = null,
    val busy: Boolean = false,
    /** Why the last change failed. */
    val problem: Nadi2Error? = null,
    /** Someone else changed it first, and what shows is how it is now. */
    val changedElsewhere: Boolean = false,
    val people: Part<OrganizationPeople> = Part(),
    /** Null within a part that was read: the server has none for an app. */
    val models: Part<SharedModels> = Part(),
    val vault: Part<OrganizationVault> = Part(),
    val apps: Part<List<OrganizationApp>> = Part(),
    /** The providers whose models can be shared; null until they are read. */
    val offers: List<ProviderOffer>? = null,
    /** What became of the last invitations. */
    val invited: InvitationsSent? = null,
)

/** The shared models; [served] is false on a server that has none for an app. */
internal data class SharedModels(val served: Boolean, val connections: List<OrganizationModel> = emptyList())

/** What signing in to a website takes, while it is typed. */
@Stable
internal class SignInForm(origin: String) {
    val url = TextFieldState(origin)
    val username = TextFieldState()
    val password = TextFieldState()
    val usernameLabel = TextFieldState()
    val passwordLabel = TextFieldState()
    val buttonLabel = TextFieldState()
    val heading = TextFieldState()

    val complete: Boolean get() = listOf(url, username, password, usernameLabel, passwordLabel, buttonLabel, heading).all { it.text.isNotBlank() }

    /** Takes what was typed out of the form; the name and password are gone from it before they are sent. */
    fun take(): WebsiteSignIn {
        fun words(field: TextFieldState) = field.text.toString().trim()
        val form = WebsiteSignIn(words(url), words(usernameLabel), words(username), words(passwordLabel), password.text.toString(), words(buttonLabel), words(heading))
        clearSecrets()
        return form
    }

    fun clearSecrets() {
        for (field in listOf(username, password)) {
            field.clearText()
            field.undoState.clearHistory()
        }
    }
}

/** A model to share, while it is typed. */
@Stable
internal class SharedModelForm {
    var provider by mutableStateOf("")
    var model by mutableStateOf("")
    val name = TextFieldState()
    val url = TextFieldState()
    val modelId = TextFieldState()
    val key = TextFieldState()

    fun choose(offer: ProviderOffer) {
        provider = offer.provider
        model = offer.firstModel?.id.orEmpty()
    }

    fun clear() {
        for (field in listOf(name, url, modelId, key)) field.clearText()
        key.undoState.clearHistory()
    }
}

/** Which parts of an organization this server has for an app. */
internal data class OrganizationParts(private val routes: Set<ServerRoute>) {
    val creates = ServerRoute.CREATE_ORGANIZATION in routes
    val people = ServerRoute.ORGANIZATION_MEMBERS in routes
    val budgets = ServerRoute.MEMBER_BUDGET in routes
    val domains = ServerRoute.ORGANIZATION_DOMAINS in routes
    val vault = ServerRoute.ORGANIZATION_VAULT in routes
    val apps = ServerRoute.ORGANIZATION_APPS in routes
    val any = creates || people || vault || apps
}

/**
 * Settings, Organization: the one in use, its people with what they use, and what they share. The
 * app hides what a role cannot do; the server decides.
 */
@Stable
class OrganizationSettings internal constructor(
    private val api: OrganizationsApi,
    private val organizations: Organizations,
    internal val parts: OrganizationParts,
    /** The providers a model can be shared from. */
    private val loadOffers: suspend () -> List<ProviderOffer>?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(OrganizationUi())

    internal val state: StateFlow<OrganizationUi> = mutableState.asStateFlow()

    internal val all: StateFlow<OrganizationsState> = organizations.state

    internal val search = TextFieldState()
    internal var filter by mutableStateOf(PeopleFilter.EVERYONE)
    internal val invitees = TextFieldState()
    internal val domain = TextFieldState()
    internal val budget = TextFieldState()
    internal val loginName = TextFieldState()
    internal val loginWebsite = TextFieldState()
    internal val newModel = SharedModelForm()

    internal var signIn: SignInForm? by mutableStateOf(null)
        private set

    private val organization: Organization? get() = organizations.state.value.active

    fun open() {
        scope.launch {
            organizations.load()
            val now = organization ?: return@launch
            if (state.value.id != now.id) mutableState.value = OrganizationUi(now.id)
            read(now)
        }
    }

    private suspend fun read(now: Organization) = coroutineScope {
        if (parts.people) launch { readPeople(now.id) }
        if (!now.administers) return@coroutineScope
        launch { readModels(now.id) }
        if (parts.vault) launch { readVault(now.id) }
        if (parts.apps && now.reachable) launch {
            val answer = api.apps(now.id)
            update(now.id) { it.copy(apps = it.apps.with(answer)) }
        }
    }

    private suspend fun readPeople(id: String) {
        val answer = api.people(id)
        update(id) { it.copy(people = it.people.with(answer)) }
    }

    private suspend fun readModels(id: String) {
        val answer = api.models(id).map { if (it == null) SharedModels(served = false) else SharedModels(served = true, it.connections) }
        update(id) { it.copy(models = it.models.with(answer)) }
    }

    private suspend fun readVault(id: String) {
        val answer = api.vault(id)
        update(id) { it.copy(vault = it.vault.with(answer)) }
    }

    private fun <T> Part<T>.with(answer: Nadi2Result<T>): Part<T> = when (answer) {
        is Nadi2Result.Success -> Part(answer.value)
        is Nadi2Result.Failure -> copy(error = answer.error)
    }

    /** An answer about an organization that is no longer shown changes nothing. */
    private fun update(id: String, change: (OrganizationUi) -> OrganizationUi) = mutableState.update { if (it.id == id) change(it) else it }

    /** Out of sight, nothing typed stays: neither a password nor a key. */
    fun leave() {
        mutableState.update { it.copy(pages = emptyList(), asking = null, problem = null, changedElsewhere = false, invited = null) }
        forgetTyped()
    }

    private fun forgetTyped() {
        signIn?.clearSecrets()
        signIn = null
        newModel.clear()
        for (field in listOf(search, invitees, domain, budget, loginName, loginWebsite)) field.clearText()
        filter = PeopleFilter.EVERYONE
    }

    // ---- pages and questions ----

    internal fun go(page: OrganizationPage) {
        mutableState.update { it.copy(pages = it.pages + page, problem = null, changedElsewhere = false, invited = null) }
        when (page) {
            OrganizationPage.Models -> scope.launch {
                val offers = loadOffers()?.filter { it.takesKey && it.baseUrl == null }?.sortedByDescending { it.popular }
                mutableState.update { it.copy(offers = offers) }
                offers?.firstOrNull()?.takeIf { newModel.provider.isEmpty() }?.let(newModel::choose)
            }
            is OrganizationPage.SignIn -> signIn = state.value.vault.value?.logins?.firstOrNull { it.id == page.loginId }?.let { SignInForm(it.origin) }
            else -> Unit
        }
    }

    /** False on the first page. */
    internal fun back(): Boolean {
        val pages = state.value.pages
        when (pages.lastOrNull()) {
            null -> return false
            is OrganizationPage.SignIn -> {
                signIn?.clearSecrets()
                signIn = null
            }
            OrganizationPage.Models -> newModel.clear()
            OrganizationPage.NewLogin -> for (field in listOf(loginName, loginWebsite)) field.clearText()
            OrganizationPage.Invite -> invitees.clearText()
            OrganizationPage.Domains -> domain.clearText()
            else -> Unit
        }
        mutableState.update { it.copy(pages = pages.dropLast(1), problem = null, changedElsewhere = false, invited = null) }
        return true
    }

    internal fun ask(question: OrganizationQuestion) {
        if (question is OrganizationQuestion.Budget) budget.setTextAndPlaceCursorAtEnd(question.member.monthlyUsage?.budgetCents?.let(::typedCents).orEmpty())
        mutableState.update { it.copy(asking = question, problem = null) }
    }

    internal fun answered() = mutableState.update { if (it.busy) it else it.copy(asking = null, problem = null) }

    internal fun retry() {
        val now = organization ?: return open()
        scope.launch { read(now) }
    }

    // ---- changes ----

    /** One change at a time. When it is made the question closes, [done] runs, and [again] reads what it touched. */
    private fun <T> change(ask: suspend (id: String) -> Nadi2Result<T>, again: suspend (id: String) -> Unit = {}, done: (T) -> Unit = {}) {
        val id = state.value.id?.takeIf { !state.value.busy } ?: return
        update(id) { it.copy(busy = true, problem = null, changedElsewhere = false, invited = null) }
        scope.launch {
            when (val answer = ask(id)) {
                is Nadi2Result.Failure -> {
                    val conflict = (answer.error as? Nadi2Error.Http)?.status == 409
                    update(id) { it.copy(busy = false, problem = answer.error.takeUnless { conflict }, changedElsewhere = conflict) }
                    // The plan changed since the page was read, and it says what can be done now.
                    if (conflict || answer.error.refusesMembers) again(id)
                }
                is Nadi2Result.Success -> {
                    // Another organization may show by now, and this answer says nothing of it.
                    if (state.value.id != id) return@launch
                    update(id) { it.copy(busy = false, asking = null) }
                    done(answer.value)
                    again(id)
                }
            }
        }
    }

    internal suspend fun create(name: String): Nadi2Result<String> = api.create(name)

    /** Opens the space of an organization that was just made. */
    internal fun made(spaceId: String) {
        answered()
        organizations.enter(spaceId)
    }

    internal suspend fun rename(name: String): Nadi2Result<Unit> {
        val id = state.value.id ?: return Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        return api.rename(id, name).also { if (it is Nadi2Result.Success) organizations.load() }
    }

    internal fun delete() = change(api::remove) { next -> organizations.enter(next) }

    internal fun setAdmin(member: OrganizationMember, admin: Boolean) = change({ api.setAdmin(it, member.userId, admin) }, ::readPeople)

    internal fun removeMember(member: OrganizationMember) = change({ api.removeMember(it, member.userId) }, again = {
        readPeople(it)
        organizations.load()
    }) {
        mutableState.update { it.copy(pages = it.pages - OrganizationPage.Member(member.userId)) }
    }

    /** False when what was typed is not an amount. */
    internal fun saveBudget(member: OrganizationMember): Boolean {
        val cents = when (val typed = TypedBudget.of(budget.text.toString())) {
            TypedBudget.None -> null
            is TypedBudget.Cents -> typed.cents
            TypedBudget.Unreadable -> return false
        }
        change({ api.setBudget(it, member.userId, cents) }, ::readPeople)
        return true
    }

    /** False when what was typed is not a list of addresses. Whoever pays for them is asked first. */
    internal fun invite(): Boolean {
        val emails = typedAddresses(invitees.text.toString()) ?: return false
        if (state.value.people.value?.extra?.bill == null) send(emails)
        else change({ api.people(it, accepting = emails.size) }) { people ->
            mutableState.update { it.copy(people = Part(people)) }
            people.extra?.bill?.let { ask(OrganizationQuestion.Invite(emails, it)) }
        }
        return true
    }

    internal fun send(emails: List<String>) = change({ api.invite(it, emails) }, ::readPeople) { sent ->
        // The refused ones stay, to be put right.
        invitees.setTextAndPlaceCursorAtEnd(sent.failed.joinToString(", "))
        mutableState.update { it.copy(invited = sent) }
    }

    internal fun cancelInvitation(invitation: OrganizationInvitation) = change({ api.cancelInvitation(it, invitation.id) }, ::readPeople)

    internal fun setDomain(name: String, allowed: Boolean) = change({ api.setDomain(it, name, allowed) }) { domains ->
        if (allowed) domain.clearText()
        mutableState.update { it.copy(people = it.people.copy(value = it.people.value?.copy(allowedDomains = domains))) }
    }

    internal fun addModel(model: NewOrganizationModel) {
        if (state.value.busy) return
        change({ api.addModel(it, model) }, ::readModels) { newModel.clear() }
    }

    internal fun removeModel(model: OrganizationModel) = change({ api.removeModel(it, model.id) }, ::readModels)

    internal fun addLogin(origin: String) {
        val name = loginName.text.toString()
        change({ api.addLogin(it, origin, name, emptyList()) }, ::readVault) { login ->
            back()
            keep(login)
            go(OrganizationPage.Login(login.id))
        }
    }

    private fun keep(login: OrganizationLogin) = mutableState.update { state ->
        val vault = state.vault.value ?: return@update state
        val others = vault.logins.filter { it.id != login.id }
        state.copy(vault = Part(vault.copy(logins = if (others.size == vault.logins.size) others + login else vault.logins.map { if (it.id == login.id) login else it })))
    }

    /** Sends what was typed and forgets it. After a refusal the name and password are typed again. */
    internal fun signIn(login: OrganizationLogin) {
        if (state.value.busy) return
        val typed = signIn?.takeIf { it.complete }?.take() ?: return
        change({ api.signIn(it, login.id, typed) }, ::readVault) {
            keep(it)
            if (state.value.pages.lastOrNull() == OrganizationPage.SignIn(login.id)) back()
        }
    }

    internal fun signOut(login: OrganizationLogin) = change({ api.signOut(it, login.id) }, ::readVault)

    internal fun setBot(login: OrganizationLogin, botId: String, may: Boolean) =
        change({ api.setBots(it, login.id, if (may) login.botIds + botId else login.botIds - botId, expected = login.botIds) }, ::readVault)

    internal fun removeLogin(login: OrganizationLogin) = change({ api.removeLogin(it, login.id) }, ::readVault) {
        mutableState.update { it.copy(pages = it.pages.takeWhile { page -> page != OrganizationPage.Login(login.id) }) }
    }

    override fun onCleared() = forgetTyped()
}

/** The person is in the space the organization's own things are read through, and it is not paused. */
internal val Organization.reachable: Boolean get() = defaultSpaceId in spaceIds && defaultSpaceId !in pausedSpaceIds

private val Nadi2Error.refusesMembers: Boolean get() = this is Nadi2Error.Http && (code == MembersRefusal.PLAN || code == MembersRefusal.VIEW_ONLY)

/** An organization is deleted when nobody else is in it and its owner has another. */
internal fun OrganizationsState.canDelete(organization: Organization): Boolean =
    organization.canManage && organization.memberCount == 1 && list.organizations.count { it.canManage } > 1

private fun typedCents(cents: Long): String = if (cents % 100 == 0L) "${cents / 100}" else "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
