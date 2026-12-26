package com.nadi2.client.ui.spaces

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.spaces.Organization
import com.nadi2.client.data.spaces.OrganizationList
import com.nadi2.client.data.spaces.organizations
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.spaces_switch_failed
import com.nadi2.client.ui.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The space that stands for the organization in use, kept between launches; empty for none. */
private const val HOME_KEY = "organization.home"

@Immutable
data class OrganizationsState(
    val list: OrganizationList = OrganizationList(),
    /** The space that stands for the organization in use; null leaves the choice to the server. */
    val home: String? = null,
    /** Goes up with each switch, after which the app starts over in the other organization. */
    val turn: Int = 0,
    /** The switch that failed, and why. */
    val failed: Pair<Organization, Nadi2Error>? = null,
    /** What to open after the last switch, for something found in the other organization. */
    val target: SearchTarget? = null,
) {
    val active: Organization? get() = list.active(home)

    /** The organizations to choose from: none where there is only one. */
    val choices: List<Organization> get() = list.organizations.takeIf { it.size > 1 }.orEmpty()
}

/**
 * The organization in use. Everything the app asks for without naming a space, such as billing,
 * the vault or the list of spaces, is asked in it, so its spaces never show among another's.
 */
class Organizations(private val session: SessionManager, private val preferences: LocalPreferences, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(OrganizationsState(home = preferences.string(HOME_KEY)?.ifEmpty { null }))

    val state: StateFlow<OrganizationsState> = mutableState.asStateFlow()

    private var switching: Job? = null

    init {
        session.actIn(state.value.home)
        // The server refused the space: the person has left it, or someone else signed in here.
        scope.launch {
            session.homeSpace.collect { home ->
                if (home != null || state.value.home == null) return@collect
                preferences.setString(HOME_KEY, "")
                mutableState.update { it.copy(home = null, turn = it.turn + 1) }
                load()
            }
        }
    }

    suspend fun load() {
        val list = session.appTransport().organizations().getOrNull() ?: return
        mutableState.update { it.copy(list = list) }
        if (state.value.home != null || list.organizations.size < 2) return
        // Left to itself the server opens the organization of the latest reply, which may change.
        val shown = list.active(preferences.string(SPACE_KEY)) ?: return
        use(shown)
        if (shown.id != list.activeOrganizationId) mutableState.update { it.copy(turn = it.turn + 1) }
    }

    private fun use(organization: Organization) {
        preferences.setString(HOME_KEY, organization.home)
        mutableState.update { it.copy(home = organization.home) }
        session.actIn(organization.home)
    }

    private fun lastSpace(organization: Organization) = "organization.${organization.id}.space"

    /** A chat or space of another organization was opened from the unified inbox, which lists them all. */
    fun follow(space: ChatSpace) {
        val to = state.value.list.organizations.firstOrNull { it.id == space.organization?.id } ?: return
        if (to.id != state.value.active?.id) use(to)
    }

    /** Opens [to] where it was left on this device. The latest choice wins. */
    fun switch(to: Organization) {
        mutableState.update { it.copy(failed = null) }
        if (to.id == state.value.active?.id) return
        switching?.cancel()
        switching = scope.launch {
            // Asked first, so an organization that does not open leaves the one in use as it is.
            when (val answer = Nadi2AppApi(session.appTransport { to.home }).spacesList(inbox = true)) {
                is Nadi2Result.Failure -> mutableState.update { it.copy(failed = to to answer.error) }
                is Nadi2Result.Success -> {
                    state.value.active?.let(::leave)
                    preferences.setString(SPACE_KEY, to.landing(preferences.string(lastSpace(to))))
                    use(to)
                    mutableState.update { it.copy(turn = it.turn + 1, target = null) }
                }
            }
        }
    }

    /** Whether the person is in the space [spaceId], in any of their organizations. */
    suspend fun has(spaceId: String?): Boolean {
        fun listed() = state.value.list.organizations.any { spaceId in it.spaceIds }
        if (spaceId == null || listed()) return spaceId != null
        load()
        return listed()
    }

    /** Opens a space the person has just joined, or [target] in it, in whichever organization it is. */
    fun enter(spaceId: String, target: SearchTarget? = null) {
        switching?.cancel()
        switching = scope.launch {
            load()
            val now = state.value
            now.active?.let(::leave)
            preferences.setString(SPACE_KEY, spaceId)
            // One that was in use may be gone, and a single one left is then the one to use.
            val open = if (now.home == null) now.choices else now.list.organizations
            open.firstOrNull { spaceId in it.spaceIds }?.let(::use)
            mutableState.update { it.copy(turn = it.turn + 1, target = target) }
        }
    }

    /**
     * The person's other spaces than [here], with their chats, each from its own organization. A
     * space they are a guest in is listed under every organization, so it does not tell which one is here.
     */
    suspend fun spacesElsewhere(here: List<ChatSpace>): Nadi2Result<List<ChatSpace>> {
        val known = here.mapTo(HashSet()) { it.spaceId }
        val found = mutableListOf<ChatSpace>()
        for (organization in state.value.choices) {
            val missing = (organization.spaceIds - organization.pausedSpaceIds.toSet()).filter { it !in known }
            if (missing.isEmpty()) continue
            when (val answer = Nadi2AppApi(session.appTransport { organization.home }).spacesList(inbox = true)) {
                is Nadi2Result.Failure -> return answer
                is Nadi2Result.Success -> found += ChatList.from(answer.value).spaces.filter { it.spaceId in missing && known.add(it.spaceId) }
                    .map { it.copy(isCurrent = false, organization = SpaceOrganization(organization.id, organization.name)) }
            }
        }
        return Nadi2Result.Success(found)
    }

    /** Remembers the space to open when the person comes back to [from]. */
    private fun leave(from: Organization) {
        val shown = preferences.string(SPACE_KEY)
        if (shown != null && shown in from.spaceIds) preferences.setString(lastSpace(from), shown)
    }

    fun stay() = mutableState.update { it.copy(failed = null) }

    /** Signed out: the next person starts in an organization of their own. */
    fun forget() = preferences.setString(HOME_KEY, "")
}

/** Says that a switch failed, over the organization that stays open. */
@Composable
internal fun SwitchFailed(organizations: Organizations, state: OrganizationsState) {
    val (to, error) = state.failed ?: return
    ConfirmDialog(
        stringResource(Res.string.spaces_switch_failed), error.userText(), stringResource(Res.string.home_try_again),
        onConfirm = { organizations.switch(to) }, onDismiss = organizations::stay,
    )
}
