package com.nadi2.client.ui.spaces

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.NameQuestion
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_new_space
import com.nadi2.client.ui.resources.home_rename
import com.nadi2.client.ui.resources.home_space_name
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.rules_limit_tools
import com.nadi2.client.ui.resources.spaces_apart
import com.nadi2.client.ui.resources.spaces_delete
import com.nadi2.client.ui.resources.spaces_delete_body
import com.nadi2.client.ui.resources.spaces_delete_bots_title
import com.nadi2.client.ui.resources.spaces_delete_title
import com.nadi2.client.ui.resources.spaces_name
import com.nadi2.client.ui.resources.spaces_rename
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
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

/** What Settings, Spaces asks before it acts. */
enum class SpaceQuestion { NEW, RENAME, DELETE }

data class SpacesState(
    /** The space whose page is open. */
    val open: String? = null,
    val asking: SpaceQuestion? = null,
    val busy: Boolean = false,
    /** Why the last try to delete the space failed. */
    val problem: Nadi2Error? = null,
)

/** Settings, Spaces: every space of [store] by name, and one of them to manage. */
class SpacesViewModel(
    val store: ChatListStore,
    /** The space shown now, whose organization a new one joins. */
    val shown: () -> String?,
    /** Shows a space in the chat list. */
    private val onShow: (String) -> Unit,
    /** A space is gone, and the server names the one to show in its place. */
    private val onRemoved: (removed: String, next: String) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** The settings a space can have of its own; null in tests of the rest. */
    ownSettings: ((CoroutineScope) -> SpaceOwnSettings)? = null,
    parts: SpaceParts = SpaceParts(),
    /** The models a space's bots can run on. */
    catalogOf: suspend (spaceId: String) -> ModelCatalog? = { null },
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(SpacesState())

    val state: StateFlow<SpacesState> = mutableState.asStateFlow()

    /** The people of the space whose page is open. */
    val members = SpaceMembersModel(store.spaces, scope, parts, onLeft = ::left)

    val rules: SpaceRules? = if (parts.rules) SpaceRules(store.spaces, catalogOf, scope) else null

    val own: SpaceOwnSettings? = ownSettings?.invoke(scope)

    fun load() {
        scope.launch { store.refresh() }
    }

    fun open(spaceId: String) {
        mutableState.update { SpacesState(open = spaceId) }
        members.open(spaceId)
        rules?.open(spaceId)
        own?.open(spaceId, owned = store.state.value.list.spaces.firstOrNull { it.spaceId == spaceId }?.canRename == true)
    }

    fun back(): Boolean {
        val open = state.value.open ?: return false
        if (own?.back() == true || rules?.back() == true) return true
        own?.close()
        rules?.close()
        mutableState.update { SpacesState() }
        // One deleted elsewhere has no page to leave.
        return store.state.value.list.spaces.any { it.spaceId == open }
    }

    fun ask(question: SpaceQuestion) = mutableState.update { it.copy(asking = question, problem = null) }

    fun answered() = mutableState.update { if (it.busy) it else it.copy(asking = null, problem = null) }

    fun made(spaceId: String) {
        open(spaceId)
        onShow(spaceId)
    }

    private fun left(spaceId: String, next: String) {
        own?.close()
        rules?.close()
        mutableState.update { SpacesState() }
        onRemoved(spaceId, next)
        load()
    }

    fun delete(spaceId: String) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, problem = null) }
        scope.launch {
            when (val gone = store.removeSpace(spaceId)) {
                is Nadi2Result.Success -> {
                    mutableState.update { SpacesState() }
                    onRemoved(spaceId, gone.value)
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(busy = false, problem = gone.error) }
            }
        }
    }
}

/** Settings, Spaces: the section's pages. [account] knows how the person can say who they are, for a space's own vault. */
class SpacesArea(private val viewModel: SpacesViewModel, private val account: AccountViewModel? = null) : SettingsArea {
    override fun open() = viewModel.load()

    override fun leave() {
        viewModel.own?.leave()
    }

    override fun back(): Boolean = viewModel.back()

    /** Turns to the voice that [spaceId] has of its own. False where there is no page for it. */
    internal fun showVoice(spaceId: String): Boolean {
        val own = viewModel.own?.takeIf { it.parts.voice && account != null } ?: return false
        if (viewModel.store.state.value.list.spaces.none { it.spaceId == spaceId }) return false
        viewModel.open(spaceId)
        own.show(OwnSetting.VOICE)
        return true
    }

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val chats by viewModel.store.state.collectAsStateWithLifecycle()
        val list = chats.list
        val open = list.spaces.firstOrNull { it.spaceId == state.open }
        return buildList {
            add(SettingsAreaPage("spaces", stringResource(Res.string.home_spaces)) { SpacesPage(viewModel, list.spaces, list.origins) })
            if (open != null) {
                add(SettingsAreaPage(open.spaceId, open.title) { SpacePage(viewModel, open) })
                val own = viewModel.own
                viewModel.rules?.let { rules ->
                    val rulesState by rules.state.collectAsStateWithLifecycle()
                    val policy = rulesState.policy
                    if (rulesState.toolsOpen && policy != null) add(SettingsAreaPage("space-tools", stringResource(Res.string.rules_limit_tools)) { SpaceToolsPage(rules, rulesState, policy) })
                }
                if (own != null && account != null) addAll(ownSettingPages(own, account))
            }
        }
    }

    @Composable
    override fun Questions() {
        InviteByEmailQuestion(viewModel.members)
        val own = viewModel.own
        if (own != null && account != null) OwnSettingQuestions(own, account)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val chats by viewModel.store.state.collectAsStateWithLifecycle()
        val space = chats.list.spaces.firstOrNull { it.spaceId == state.open }
        if (space != null) SpaceMembersQuestions(viewModel.members, space.title)
        when (state.asking) {
            null -> Unit
            SpaceQuestion.NEW -> NewSpaceQuestion(viewModel.store, viewModel.shown(), onDone = viewModel::answered, onMade = viewModel::made)
            SpaceQuestion.RENAME -> if (space != null) NameQuestion(
                stringResource(Res.string.spaces_rename), stringResource(Res.string.home_space_name), stringResource(Res.string.home_rename), viewModel::answered,
                initial = space.title,
            ) { viewModel.store.renameSpace(space.spaceId, it) }
            SpaceQuestion.DELETE -> if (space != null) Nadi2Dialog(viewModel::answered) {
                ConfirmContent(
                    if (space.botCount > 0) pluralStringResource(Res.plurals.spaces_delete_bots_title, space.botCount, space.title, space.botCount) else stringResource(Res.string.spaces_delete_title, space.title),
                    stringResource(Res.string.spaces_delete_body), stringResource(Res.string.home_delete),
                    onConfirm = { viewModel.delete(space.spaceId) }, onDismiss = viewModel::answered, destructive = true, busy = state.busy, error = state.problem?.userText(),
                )
            }
        }
    }
}

@Composable
private fun SpacesPage(viewModel: SpacesViewModel, spaces: List<ChatSpace>, origins: Map<String, String>) {
    val new = stringResource(Res.string.home_new_space)
    SettingsSection(null, footer = stringResource(Res.string.spaces_apart)) {
        for (space in spaces) row(origins[space.spaceId] ?: space.title, icon = space.icon, trailing = SettingsTrailing.Chevron, onClick = { viewModel.open(space.spaceId) })
        row(new, icon = Nadi2Icons.Plus, onClick = { viewModel.ask(SpaceQuestion.NEW) })
    }
}

@Composable
private fun SpacePage(viewModel: SpacesViewModel, space: ChatSpace) {
    val desktop = Nadi2Theme.isDesktop
    val name = stringResource(Res.string.spaces_name)
    val rename = stringResource(Res.string.home_rename)
    val delete = stringResource(Res.string.spaces_delete)
    val destructive = Nadi2Theme.colors.destructive
    val askName = { viewModel.ask(SpaceQuestion.RENAME) }
    SettingsSection(null) {
        row(
            name, icon = space.icon, subtitle = space.title,
            trailing = when {
                !space.canRename -> null
                desktop -> SettingsTrailing.Button(rename, askName)
                else -> SettingsTrailing.Chevron
            },
            onClick = askName.takeIf { space.canRename && !desktop },
        )
    }
    SpaceMembersSection(viewModel.members)
    viewModel.rules?.let { rules ->
        val members by viewModel.members.state.collectAsStateWithLifecycle()
        SpaceRulesSection(rules, members.people?.members?.size ?: 0)
    }
    viewModel.own?.let { SpaceOwnSection(it) }
    if (space.canDelete) SettingsSection(null) {
        row(delete, icon = Nadi2Icons.Trash2, titleColor = destructive, iconTint = destructive, onClick = { viewModel.ask(SpaceQuestion.DELETE) })
    }
}
