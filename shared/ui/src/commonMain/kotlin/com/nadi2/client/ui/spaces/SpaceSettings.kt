package com.nadi2.client.ui.spaces

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.DesktopSettingsPage
import com.nadi2.client.ui.ListGroup
import com.nadi2.client.ui.ListGroupRow
import com.nadi2.client.ui.NameQuestion
import com.nadi2.client.ui.SectionsSidebar
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.computers.DeviceSettings
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.memory.MemoryEditor
import com.nadi2.client.ui.memory.MemoryViewModel
import com.nadi2.client.ui.memory.ProviderFormPage
import com.nadi2.client.ui.memory.SpaceNotes
import com.nadi2.client.ui.memory.memoryTitle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_rename
import com.nadi2.client.ui.resources.home_space_name
import com.nadi2.client.ui.resources.memory_provider
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.rules_limit_tools
import com.nadi2.client.ui.resources.settings_approvals
import com.nadi2.client.ui.resources.settings_computers
import com.nadi2.client.ui.resources.settings_general
import com.nadi2.client.ui.resources.settings_memory
import com.nadi2.client.ui.resources.settings_models
import com.nadi2.client.ui.resources.settings_sections
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.settings_voice
import com.nadi2.client.ui.resources.space_as_account
import com.nadi2.client.ui.resources.space_everyone_in
import com.nadi2.client.ui.resources.space_follows
import com.nadi2.client.ui.resources.space_no_computers
import com.nadi2.client.ui.resources.space_only_you
import com.nadi2.client.ui.resources.space_only_you_in
import com.nadi2.client.ui.resources.space_own
import com.nadi2.client.ui.resources.space_rules
import com.nadi2.client.ui.resources.space_rules_for
import com.nadi2.client.ui.resources.space_settings
import com.nadi2.client.ui.resources.space_settings_of
import com.nadi2.client.ui.resources.spaces_delete
import com.nadi2.client.ui.resources.spaces_delete_body
import com.nadi2.client.ui.resources.spaces_delete_bots_title
import com.nadi2.client.ui.resources.spaces_delete_title
import com.nadi2.client.ui.resources.spaces_members
import com.nadi2.client.ui.resources.spaces_name
import com.nadi2.client.ui.resources.spaces_rename
import com.nadi2.client.ui.theme.Nadi2Spacing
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A section of a Space's settings: first those that hold for everyone in it, then those with an [own] setting of the person's there. */
enum class SpaceSettingsPage(val title: StringResource, val icon: ImageVector, internal val own: OwnSetting? = null) {
    GENERAL(Res.string.settings_general, Nadi2Icons.Settings),
    MEMBERS(Res.string.spaces_members, Nadi2Icons.Users),
    RULES(Res.string.space_rules, Nadi2Icons.ShieldCheck),
    MEMORY(Res.string.settings_memory, Nadi2Icons.Brain),
    COMPUTERS(Res.string.settings_computers, Nadi2Icons.Cloud),
    MODELS(Res.string.settings_models, Nadi2Icons.Cpu, OwnSetting.MODELS),
    APPROVALS(Res.string.settings_approvals, Nadi2Icons.Hand, OwnSetting.APPROVALS),
    VAULT(Res.string.settings_vault, Nadi2Icons.KeyRound, OwnSetting.VAULT),
    VOICE(Res.string.settings_voice, Nadi2Icons.Volume, OwnSetting.VOICE),
}

/** What is asked about a Space over its settings. */
internal enum class SpaceQuestion { RENAME, DELETE }

internal data class SpaceSettingsState(
    /** The Space all that is read here is of. */
    val spaceId: String? = null,
    /** The open section; null is a phone's list of them, and a computer's first. */
    val page: SpaceSettingsPage? = null,
    val asking: SpaceQuestion? = null,
    val busy: Boolean = false,
    val problem: Nadi2Error? = null,
)

/**
 * The settings of the Space that shows, in [store]. The account's are apart from them, in Settings: nothing here
 * changes those. Another Space ([show]) keeps the open section, and what was read for the one before is dropped.
 */
internal class SpaceSettingsViewModel(
    val store: ChatListStore,
    /** A Space is gone, and the server names the one to show in its place. */
    private val onRemoved: (removed: String, next: String) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** The settings a Space can have of its own; null in tests of the rest. */
    ownSettings: ((CoroutineScope) -> SpaceOwnSettings)? = null,
    val parts: SpaceParts = SpaceParts(),
    /** The models a Space's bots can run on. */
    catalogOf: suspend (spaceId: String) -> ModelCatalog? = { null },
    /** What the bots of a Space remember together; null where the server does not give it. */
    private val memoryOf: ((spaceId: String) -> MemoryViewModel)? = null,
    /** The hosted computers of a Space; null where the server has none. */
    private val computersOf: ((spaceId: String) -> DeviceSettings)? = null,
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(SpaceSettingsState())

    val state: StateFlow<SpaceSettingsState> = mutableState.asStateFlow()

    val members = SpaceMembersModel(store.spaces, scope, parts, onLeft = ::left)

    val rules: SpaceRules? = if (parts.rules) SpaceRules(store.spaces, catalogOf, scope) else null

    val own: SpaceOwnSettings? = ownSettings?.invoke(scope)

    var memory: MemoryViewModel? = null
        private set

    var computers: DeviceSettings? = null
        private set

    /**
     * The sections [space] has. While it is the only one, what is the person's own there is no different from the
     * account's, and only shows where the Space has its own ([own]) still, as from when there were others.
     */
    fun pagesOf(space: ChatSpace, several: Boolean, own: Collection<String>): List<SpaceSettingsPage> = SpaceSettingsPage.entries.filter {
        if (it.own != null && (this.own == null || !several && it.own.wire !in own)) return@filter false
        when (it) {
            SpaceSettingsPage.GENERAL -> true
            SpaceSettingsPage.MEMBERS -> parts.members
            // Only the owner may see them.
            SpaceSettingsPage.RULES -> rules != null && space.canRename
            SpaceSettingsPage.MEMORY -> memoryOf != null
            SpaceSettingsPage.COMPUTERS -> computersOf != null || this.own != null && parts.computerSize
            SpaceSettingsPage.MODELS -> parts.models
            SpaceSettingsPage.APPROVALS -> parts.approvals
            SpaceSettingsPage.VAULT -> true
            SpaceSettingsPage.VOICE -> parts.voice
        }
    }

    /** Reads the settings of [spaceId], also when they are the ones read before. */
    fun show(spaceId: String) {
        closePages()
        val page = state.value.page
        mutableState.value = SpaceSettingsState(spaceId, page)
        members.open(spaceId)
        rules?.open(spaceId)
        own?.open(spaceId, owned = space(spaceId)?.canRename == true)
        memory = memoryOf?.invoke(spaceId)
        computers = computersOf?.invoke(spaceId)
        read(page)
    }

    /** Reads what only the section [page] shows. */
    private fun read(page: SpaceSettingsPage?) {
        if (page == SpaceSettingsPage.MEMORY) memory?.load()
        if (page == SpaceSettingsPage.COMPUTERS) computers?.open()
        page?.own?.let { own?.show(it) }
    }

    private fun space(spaceId: String?): ChatSpace? = store.state.value.list.spaces.firstOrNull { it.spaceId == spaceId }

    /** Turns to a section at its first page; null is a phone's list. */
    fun open(page: SpaceSettingsPage?) {
        closePages()
        mutableState.update { it.copy(page = page, asking = null, problem = null) }
        read(page)
    }

    private fun closePages() {
        rules?.back()
        memory?.close()
        computers?.leave()
        own?.hide()
    }

    /** The settings went out of sight: nothing protected stays on them. */
    fun leave() {
        own?.leave()
        computers?.leave()
    }

    /** One page back within the open section; false at its first. */
    fun back(): Boolean = when (state.value.page) {
        null, SpaceSettingsPage.GENERAL, SpaceSettingsPage.RULES -> rules?.back() == true
        SpaceSettingsPage.MEMBERS -> false
        SpaceSettingsPage.MEMORY -> memory?.let { notes -> (notes.state.value.open != null).also { if (it) notes.close() } } == true || own?.memory?.back() == true
        SpaceSettingsPage.COMPUTERS -> computers?.back() == true
        else -> own?.back() == true
    }

    fun ask(question: SpaceQuestion) = mutableState.update { it.copy(asking = question, problem = null) }

    fun answered() = mutableState.update { if (it.busy) it else it.copy(asking = null, problem = null) }

    private fun left(spaceId: String, next: String) {
        gone(spaceId, next)
        scope.launch { store.refresh() }
    }

    private fun gone(spaceId: String, next: String) {
        own?.close()
        rules?.close()
        memory = null
        computers = null
        mutableState.value = SpaceSettingsState()
        onRemoved(spaceId, next)
    }

    fun delete(spaceId: String) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, problem = null) }
        scope.launch {
            when (val gone = store.removeSpace(spaceId)) {
                is Nadi2Result.Success -> gone(spaceId, gone.value)
                is Nadi2Result.Failure -> mutableState.update { if (it.spaceId == spaceId) it.copy(busy = false, problem = gone.error) else it.copy(busy = false) }
            }
        }
    }
}

/** "Work settings", or "Space settings" while there is only one. */
@Composable
internal fun spaceSettingsTitle(): String = spaceWords(Res.string.space_settings, Res.string.space_settings_of)

/**
 * The sections of the settings of [space], in groups: what holds for everyone there, and what holds for the person
 * there alone. With one Space there is one group, without a heading.
 */
@Composable
internal fun spaceSettingsGroups(model: SpaceSettingsViewModel, space: ChatSpace): List<ListGroup<SpaceSettingsPage>> {
    val name = LocalSpaceName.current
    val state by model.state.collectAsStateWithLifecycle()
    val here = state.spaceId == space.spaceId
    val people = model.members.state.collectAsStateWithLifecycle().value.people?.members?.size.takeIf { here }
    val own = model.own?.state?.collectAsStateWithLifecycle()?.value?.own.takeIf { here }
    val alone = stringResource(Res.string.space_only_you)
    val its = stringResource(Res.string.space_own)
    val asAccount = stringResource(Res.string.space_as_account)
    val rows = model.pagesOf(space, several = name != null, own.orEmpty()).map { page ->
        val value = when {
            page == SpaceSettingsPage.MEMBERS -> people?.let { if (it == 1) alone else it.toString() }
            page.own != null -> own?.let { if (page.own.wire in it) its else asAccount }
            else -> null
        }
        ListGroupRow(page, stringResource(page.title), page.icon, value)
    }
    if (name == null) return listOf(ListGroup(null, rows))
    val (mine, everyones) = rows.partition { it.value.own != null }
    val ofMine = if (mine.isEmpty()) emptyList() else listOf(ListGroup(stringResource(Res.string.space_only_you_in, name), mine))
    return listOf(ListGroup(stringResource(Res.string.space_everyone_in, name), everyones)) + ofMine
}

/** A computer's sections of a Space's settings, beside the open one ([SpaceSettingsPane]). */
@Composable
internal fun SpaceSettingsSidebar(model: SpaceSettingsViewModel, space: ChatSpace) {
    val state by model.state.collectAsStateWithLifecycle()
    val groups = spaceSettingsGroups(model, space)
    val footer = LocalSpaceName.current?.takeIf { groups.size > 1 }?.let { stringResource(Res.string.space_follows, it) }
    SectionsSidebar(spaceSettingsTitle(), stringResource(Res.string.settings_sections), groups, shownPage(model, state, space), { model.open(it) }, footer = footer)
}

/** The section a computer shows: the open one, or the first when there is none or [space] does not have it. */
@Composable
private fun shownPage(model: SpaceSettingsViewModel, state: SpaceSettingsState, space: ChatSpace): SpaceSettingsPage {
    // One a link led to stays while what the Space has of its own is read.
    val own = model.own?.state?.collectAsStateWithLifecycle()?.value?.own ?: OwnSetting.entries.map { it.wire }
    return state.page?.takeIf { it in model.pagesOf(space, several = LocalSpaceName.current != null, own) } ?: SpaceSettingsPage.GENERAL
}

/** The open section of a Space's settings on a computer. */
@Composable
internal fun SpaceSettingsPane(model: SpaceSettingsViewModel, account: AccountViewModel, space: ChatSpace) {
    val state by model.state.collectAsStateWithLifecycle()
    val shown = shownPage(model, state, space)
    val pages = spaceSettingsPages(model, account, space, shown)
    val page = pages.last()
    DesktopSettingsPage(page.title, Modifier, onBack = if (pages.size > 1) ({ model.back() }) else null) { page.content() }
    if (state.spaceId == space.spaceId) SpaceSettingsQuestions(model, account, space)
}

/** A phone's list of the sections of a Space's settings, with its Usage at the end: a page over the chat that led to it, or without a way [onBack] a place of the home. The top bar there has the Space's name where there are several, so only one Space needs a title. */
@Composable
internal fun PhoneSpaceSettings(model: SpaceSettingsViewModel, space: ChatSpace, onUsage: () -> Unit, onBack: (() -> Unit)?) {
    val title = spaceSettingsTitle()
    val usage = stringResource(Res.string.rail_usage)
    val groups = spaceSettingsGroups(model, space)
    val sections: @Composable () -> Unit = {
        groups.forEachIndexed { at, group ->
            SettingsSection(group.title) {
                for (entry in group.rows) row(
                    entry.name, icon = entry.icon, trailing = entry.detail?.let { SettingsTrailing.ValueChevron(it) } ?: SettingsTrailing.Chevron,
                    onClick = { model.open(entry.value) },
                )
                if (at == groups.lastIndex) row(usage, icon = Nadi2Icons.ChartColumn, trailing = SettingsTrailing.Chevron, onClick = onUsage)
            }
        }
    }
    if (onBack != null) return PhoneSpaceSettingsPage(title, onBack) { sections() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.md, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (LocalSpaceName.current == null) Text(title, Modifier.padding(horizontal = Nadi2Spacing.lg).semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.title)
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { sections() }
    }
}

/** A page of a Space's settings on a phone. */
@Composable
internal fun PhoneSpaceSettingsPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    TopBar(
        leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
        center = { Box(Modifier.padding(horizontal = 52.dp).semantics { heading() }) { TopBarTitle(title) } },
    )
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) { content() }
}

/** The pages open in the section [shown] of [space], from its first on. Until the Space's own are read, the first is empty. */
@Composable
internal fun spaceSettingsPages(model: SpaceSettingsViewModel, account: AccountViewModel, space: ChatSpace, shown: SpaceSettingsPage): List<SettingsAreaPage> {
    val state by model.state.collectAsStateWithLifecycle()
    val title = stringResource(shown.title)
    val id = "$shown ${space.spaceId}"
    if (state.spaceId != space.spaceId) return listOf(SettingsAreaPage(id, title) { })
    val own = model.own
    return when (shown) {
        SpaceSettingsPage.GENERAL -> listOf(SettingsAreaPage(id, title) { SpaceGeneral(model, space) }) + toolsPages(model)
        SpaceSettingsPage.MEMBERS -> listOf(SettingsAreaPage(id, title) { SpaceMembersSection(model.members, heading = null) })
        SpaceSettingsPage.RULES -> listOf(SettingsAreaPage(id, title) { model.rules?.let { SpaceRulesSection(it) } }) + toolsPages(model)
        SpaceSettingsPage.MEMORY -> memoryPages(model, id, title)
        SpaceSettingsPage.COMPUTERS -> listOfNotNull(
            SettingsAreaPage(id, title) {
                Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 28.dp else 20.dp)) {
                    model.computers?.Lists { EmptyState(stringResource(Res.string.space_no_computers), "", icon = Nadi2Icons.Cloud, compact = true) }
                    if (own != null) SpaceComputerSizeSection(own)
                }
            },
            model.computers?.page(),
        )
        else -> if (own == null || shown.own == null) emptyList() else ownSettingPages(own, account, shown.own, title, id)
    }
}

@Composable
private fun toolsPages(model: SpaceSettingsViewModel): List<SettingsAreaPage> {
    val rules = model.rules ?: return emptyList()
    val state by rules.state.collectAsStateWithLifecycle()
    val policy = state.policy
    return if (state.toolsOpen && policy != null) listOf(SettingsAreaPage("space-tools", stringResource(Res.string.rules_limit_tools)) { SpaceToolsPage(rules, state, policy) }) else emptyList()
}

@Composable
private fun memoryPages(model: SpaceSettingsViewModel, id: String, title: String): List<SettingsAreaPage> {
    val memory = model.memory ?: return listOf(SettingsAreaPage(id, title) { })
    val notes by memory.state.collectAsStateWithLifecycle()
    val provider = model.own?.memory
    val form = provider?.state?.collectAsStateWithLifecycle()?.value
    val several = LocalSpaceName.current != null
    return buildList {
        add(SettingsAreaPage(id, title) {
            SpaceNotes(memory, notes)
            // With one Space the account's provider is this one.
            if (provider != null && form != null && (several || form.config != null)) SpaceMemoryProvider(provider, form)
        })
        notes.open?.let { note -> add(SettingsAreaPage(id + note.id, memoryTitle(note, notes.documents.orEmpty())) { MemoryEditor(memory, canEdit = true) }) }
        if (provider != null && form != null) form.form?.let { add(SettingsAreaPage("own-provider", stringResource(Res.string.memory_provider)) { ProviderFormPage(provider, form, it) }) }
    }
}

/** General: the Space's name, its people and its rules together, and the end of it. */
@Composable
private fun SpaceGeneral(model: SpaceSettingsViewModel, space: ChatSpace) {
    val desktop = Nadi2Theme.isDesktop
    val named = LocalSpaceName.current
    val name = stringResource(Res.string.spaces_name)
    val rename = stringResource(Res.string.home_rename)
    val delete = stringResource(Res.string.spaces_delete)
    val destructive = Nadi2Theme.colors.destructive
    val renames = space.canRename && model.parts.members
    val askName = { model.ask(SpaceQuestion.RENAME) }
    SettingsSection(null) {
        row(
            name,
            trailing = when {
                !renames -> SettingsTrailing.Value(space.title)
                desktop -> SettingsTrailing.Custom {
                    Text(space.title, Modifier.widthIn(max = 320.dp), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Nadi2Button(rename, askName, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
                }
                else -> SettingsTrailing.ValueChevron(space.title)
            },
            onClick = askName.takeIf { renames && !desktop },
        )
    }
    val people = model.members.state.collectAsStateWithLifecycle().value.people?.members?.size ?: 0
    if (model.parts.members && (named != null || people > 1)) SpaceMembersSection(model.members)
    // A person alone sets no rules for others, so only those that are set show.
    model.rules?.let { SpaceRulesSection(it, named?.let { of -> stringResource(Res.string.space_rules_for, of) } ?: stringResource(Res.string.space_rules), people) }
    // The only Space has to stay.
    if (space.canDelete && named != null) SettingsSection(null) {
        row(delete, icon = Nadi2Icons.Trash2, titleColor = destructive, iconTint = destructive, onClick = { model.ask(SpaceQuestion.DELETE) })
    }
}

/** The questions over a Space's settings, in dialogs. */
@Composable
internal fun SpaceSettingsQuestions(model: SpaceSettingsViewModel, account: AccountViewModel, space: ChatSpace) {
    InviteByEmailQuestion(model.members)
    SpaceMembersQuestions(model.members, space.title)
    model.own?.let { OwnSettingQuestions(it, account) }
    model.computers?.Questions()
    val state by model.state.collectAsStateWithLifecycle()
    when (state.asking) {
        null -> Unit
        SpaceQuestion.RENAME -> NameQuestion(
            stringResource(Res.string.spaces_rename), stringResource(Res.string.home_space_name), stringResource(Res.string.home_rename), model::answered, initial = space.title,
        ) { model.store.renameSpace(space.spaceId, it) }
        SpaceQuestion.DELETE -> Nadi2Dialog(model::answered) {
            ConfirmContent(
                if (space.botCount > 0) pluralStringResource(Res.plurals.spaces_delete_bots_title, space.botCount, space.title, space.botCount) else stringResource(Res.string.spaces_delete_title, space.title),
                stringResource(Res.string.spaces_delete_body), stringResource(Res.string.home_delete),
                onConfirm = { model.delete(space.spaceId) }, onDismiss = model::answered, destructive = true, busy = state.busy, error = state.problem?.userText(),
            )
        }
    }
}
