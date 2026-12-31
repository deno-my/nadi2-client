package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.bots.BotAccessApi
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.memory.MemoryDocument
import com.nadi2.client.data.voice.VoiceOption
import com.nadi2.client.ui.apps.AppsViewModel
import com.nadi2.client.ui.apps.BotAppsContent
import com.nadi2.client.ui.apps.BotAppsSection
import com.nadi2.client.ui.artifacts.BotArtifactsSection
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.memory.BotMemorySection
import com.nadi2.client.ui.memory.MemoryEditor
import com.nadi2.client.ui.memory.MemoryViewModel
import com.nadi2.client.ui.memory.SuggestedMemoriesSection
import com.nadi2.client.ui.memory.memoryTitle
import com.nadi2.client.ui.openwork.OpenWorkPages
import com.nadi2.client.ui.openwork.OpenWorkSection
import com.nadi2.client.ui.openwork.OpenWorkSheets
import com.nadi2.client.ui.openwork.OpenWorkUndoToast
import com.nadi2.client.ui.openwork.OpenWorkViewModel
import com.nadi2.client.ui.openwork.rememberOpenWorkNav
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.backups_title
import com.nadi2.client.ui.resources.bot_apps_row
import com.nadi2.client.ui.resources.bot_create
import com.nadi2.client.ui.resources.bot_edit
import com.nadi2.client.ui.resources.bot_edit_title
import com.nadi2.client.ui.resources.bot_history
import com.nadi2.client.ui.resources.bot_instructions
import com.nadi2.client.ui.resources.bot_instructions_discard_text
import com.nadi2.client.ui.resources.bot_load_failed
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.bot_new_title
import com.nadi2.client.ui.resources.bot_profile_title
import com.nadi2.client.ui.resources.bot_save
import com.nadi2.client.ui.resources.bot_tools
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.memory_bot
import com.nadi2.client.ui.resources.memory_private
import com.nadi2.client.ui.resources.memory_title
import com.nadi2.client.ui.resources.routine_discard
import com.nadi2.client.ui.resources.routine_discard_title
import com.nadi2.client.ui.resources.routines_title
import com.nadi2.client.ui.routines.ProfileStep
import com.nadi2.client.ui.routines.RoutineListContent
import com.nadi2.client.ui.routines.RoutinePages
import com.nadi2.client.ui.routines.RoutineStartedToast
import com.nadi2.client.ui.routines.RoutinesAddButton
import com.nadi2.client.ui.routines.RoutinesSection
import com.nadi2.client.ui.routines.RoutinesViewModel
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.compose.resources.stringResource

/**
 * The bot profile, wired to its [BotProfileViewModel]: the inspector at the right of the wide
 * layout, or a pushed page on a phone. [onChanged] runs after each saved change, so the chat list
 * can pick up a new name or colour; [onArchived] after the bot was archived from its edit form.
 */
@Composable
fun BotProfilePane(
    repository: BotRepository,
    botId: String,
    wide: Boolean,
    onClose: () -> Unit,
    onChanged: () -> Unit,
    onArchived: () -> Unit = {},
    /** Opens the edit form as soon as the bot has loaded, then [onEditOpened] runs. */
    openEdit: Boolean = false,
    onEditOpened: () -> Unit = {},
    /** Opens the bot's routines at once, then [onRoutinesOpened] runs. */
    openRoutines: Boolean = false,
    onRoutinesOpened: () -> Unit = {},
    /** With [openRoutines], opens this one of them too. */
    openRoutine: String? = null,
    /** Opens a new routine with these words at once, then [onNewRoutineOpened] runs. */
    newRoutine: NewRoutine? = null,
    onNewRoutineOpened: () -> Unit = {},
    /** Fires when the server says a routine or a run changed, so open routine lists read again. */
    routineChanges: Flow<Unit> = emptyFlow(),
    /** Opens a group chat, for a routine run that went to one; null hides Open chat. */
    onOpenGroup: ((String) -> Unit)? = null,
    /** Opens the bot's chat (or [groupId]'s) at [messageId], for a run's reply. */
    onOpenRun: (groupId: String?, messageId: String) -> Unit = { _, _ -> },
    /** Opens the list of the files this bot made; null hides the Artifacts section. */
    onOpenArtifacts: (() -> Unit)? = null,
    /** App Connect, for the Apps section and the bot's apps; null hides them. */
    apps: AppsViewModel? = null,
    /** The bots of the bot's space, whom an account can be given to. */
    appBots: List<ChatRow> = emptyList(),
    /** Opens App Connect to connect an app for this bot, given the bot's name. */
    onConnectAnotherApp: (String) -> Unit = {},
    /** What the server can do for an app. */
    routes: Set<ServerRoute> = emptySet(),
    /** The voices the bot can have besides the account's; null on a server that does not give them to an app. */
    readVoices: (suspend () -> List<VoiceOption>)? = null,
    /** Others are in the bot's space, or that is not known. */
    sharedSpace: Boolean = true,
    /** Who can use the bots of the bot's space; null on a server that does not say. */
    access: BotAccessApi? = null,
    /** What that space is called. */
    spaceName: String = "",
    /** The bot's computer, on a phone; null where it is not shown here. */
    computer: (@Composable () -> Unit)? = null,
    /** Where what is typed on the Instructions page and not saved stays while the profile is closed. */
    unsaved: UnsavedInstructions = remember { UnsavedInstructions() },
    modifier: Modifier = Modifier,
) {
    val viewModel = viewModel(key = "bot-profile-$botId") { BotProfileViewModel(repository, botId, unsaved = unsaved) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val models = viewModel(key = "bot-models-$botId") { BotModelsViewModel(repository, botId) }
    val email = viewModel(key = "bot-email-$botId") { BotEmailViewModel(repository, botId) }
    val modelsState by models.state.collectAsStateWithLifecycle()
    var voices by remember(botId) { mutableStateOf(emptyList<VoiceOption>()) }
    LaunchedEffect(botId, readVoices != null) { voices = readVoices?.invoke().orEmpty() }
    val routinesApi = remember(repository) { repository.routines() }
    val artifactsApi = remember(repository) { repository.artifacts() }
    val routines = routinesApi?.let { api -> viewModel(key = "routines-$botId") { RoutinesViewModel(api, botId) } }
    val openWorkApi = remember(repository) { repository.openWork() }
    val openWork = openWorkApi?.let { api -> viewModel(key = "open-work-$botId") { OpenWorkViewModel(api, botId) } }
    val work = rememberOpenWorkNav(botId, wide)
    // The pages opened from the profile, the newest on top; Back leaves the top one.
    var pages by remember(botId) { mutableStateOf(listOf<ProfileStep>()) }
    val open: (ProfileStep) -> Unit = { pages = pages + it }
    val back: () -> Unit = { pages = pages.dropLast(1) }
    LaunchedEffect(openRoutines) {
        if (openRoutines) {
            pages = listOfNotNull(ProfileStep.Routines, openRoutine?.let { ProfileStep.Editor(it) })
            onRoutinesOpened()
        }
    }
    LaunchedEffect(newRoutine) {
        if (newRoutine != null) {
            pages = listOf(ProfileStep.Editor(null, start = newRoutine))
            onNewRoutineOpened()
        }
    }
    val botName = state.profile?.name.orEmpty()
    LaunchedEffect(state.savedChanges) {
        if (state.savedChanges > 0) onChanged()
    }
    if (routines != null) {
        LifecycleResumeEffect(routines) {
            routines.refresh()
            onPauseOrDispose { }
        }
        LaunchedEffect(routines, routineChanges) { routineChanges.collect { routines.refresh() } }
    }
    if (openWork != null) {
        LifecycleResumeEffect(openWork) {
            openWork.refresh()
            onPauseOrDispose { }
        }
        // The same signals tell when a run ends, after which the bot may have changed its list.
        LaunchedEffect(openWork, routineChanges) { routineChanges.collect { openWork.refresh() } }
    }
    val instructionActions = InstructionsActions(
        onSave = viewModel::saveInstructions,
        history = state.profile?.settings?.instructionHistory.orEmpty(),
        onRestore = if (state.profile?.settings?.canEdit == true) viewModel::restoreInstructions else null,
        onReload = viewModel::reloadInstructions,
    )
    // Where to go once "Discard unsaved changes?" is answered with yes.
    var leaving by remember(botId) { mutableStateOf<(() -> Unit)?>(null) }
    val leaveInstructions: (() -> Unit) -> Unit = { go ->
        val form = state.instructing
        when {
            // It is on its way, and stays kept until the server has it.
            form?.busy == true -> go()
            form?.changed == true -> leaving = go
            else -> {
                viewModel.closeInstructions()
                go()
            }
        }
    }
    Box(modifier) {
    if (openWork != null && work.pages.isNotEmpty()) OpenWorkPages(openWork, work, botName, wide, onClose) else when (val page = pages.lastOrNull()) {
        ProfileStep.Apps -> if (apps != null) ProfilePage(stringResource(Res.string.bot_apps_row, botName), wide, onClose, onBack = back) {
            BotAppsContent(apps, botId, botName, appBots, onConnectAnother = { onConnectAnotherApp(botName) })
        }
        ProfileStep.Tools -> state.profile?.let { bot ->
            ProfilePage(stringResource(Res.string.bot_tools), wide, onClose, onBack = back) { BotToolsContent(bot.settings, state.notice, viewModel::setTool) }
        }
        ProfileStep.Instructions -> {
            // Saved, the page closes.
            LaunchedEffect(state.instructing == null) { if (state.instructing == null) back() }
            state.instructing?.let { form ->
                ProfilePage(stringResource(Res.string.bot_instructions), wide, onClose = { leaveInstructions(onClose) }, onBack = { if (!form.busy) leaveInstructions {} }) {
                    BotInstructionsContent(form, canEdit = state.profile?.settings?.canEdit == true, actions = instructionActions, onHistory = { open(ProfileStep.InstructionHistory) })
                }
            }
        }
        ProfileStep.InstructionHistory -> ProfilePage(stringResource(Res.string.bot_history), wide, onClose = { leaveInstructions(onClose) }, onBack = back) { InstructionVersions(instructionActions, onRestored = back) }
        is ProfileStep.Memory -> (if (page.own) viewModel.ownMemory else viewModel.memory)?.let { memory ->
            val memoryState by memory.state.collectAsStateWithLifecycle()
            // Saved or deleted, the note closes.
            LaunchedEffect(memoryState.open == null) { if (memoryState.open == null) back() }
            ProfilePage(
                memoryState.open?.let { memoryTitle(it, memoryState.documents.orEmpty()) }.orEmpty(), wide, onClose,
                onBack = { if (!memoryState.busy) memory.close() },
            ) { MemoryEditor(memory, canEdit = page.own || state.profile?.settings?.canEdit == true) }
        }
        ProfileStep.Backups -> ProfilePage(stringResource(Res.string.backups_title), wide, onClose, onBack = back) {
            BackupModelsContent(models, modelsState, botName)
        }
        ProfileStep.Routines -> if (routines != null) ProfilePage(
            stringResource(Res.string.routines_title), wide, onClose, onBack = back,
            actions = { RoutinesAddButton(onNew = { open(ProfileStep.Editor(null)) }) },
        ) {
            RoutineListContent(routines, botName, onNew = { open(ProfileStep.Editor(null)) }, onOpen = { open(ProfileStep.Editor(it.id)) })
        }
        is ProfileStep.Editor -> if (routines != null) RoutinePages(routines, page, botName, wide, modelsState.catalog, onClose, back, open, onOpenRun)
        is ProfileStep.History -> if (routines != null) RoutinePages(routines, page, botName, wide, modelsState.catalog, onClose, back, open, onOpenRun)
        null -> BotProfileContent(
        state = state,
        wide = wide,
        onClose = onClose,
        onEdit = viewModel::startEdit,
        onInstructions = {
            viewModel.startInstructions()
            open(ProfileStep.Instructions)
        },
        models = { BotModelSection(models, modelsState, botName, onOpenBackups = { open(ProfileStep.Backups) }) },
        computer = computer,
        routines = routines?.let { vm ->
            {
                RoutinesSection(
                    vm,
                    onNew = { open(ProfileStep.Editor(null)) },
                    onOpen = { open(ProfileStep.Editor(it.id)) },
                    onShowAll = { open(ProfileStep.Routines) },
                    label = { text, action -> ProfileSectionLabel(text, action) },
                )
            }
        },
        openWork = openWork?.let { vm -> { OpenWorkSection(vm, work, botName) } },
        artifacts = artifactsApi?.takeIf { onOpenArtifacts != null }?.let { api ->
            { BotArtifactsSection(api, botId, botName) { onOpenArtifacts?.invoke() } }
        },
        apps = apps?.let { model ->
            { BotAppsSection(model, botId, botName, label = { ProfileSectionLabel(it) }) { open(ProfileStep.Apps) } }
        },
        access = state.profile?.takeIf { access != null && it.settings.canManageAccess }?.let { bot ->
            {
                val people = viewModel(key = "bot-access-$botId") { BotAccessViewModel(access!!, botId, onSaved = viewModel::load) }
                BotAccessSection(people, bot, spaceName, onOwnComputer = { viewModel.setSwitch(BotSwitch.OWN_COMPUTER, true, onSaved = people::load) }.takeIf { ServerRoute.BOT_SWITCHES in routes })
            }
        },
        email = { BotEmailSection(email) },
        memory = if (ServerRoute.MEMORY !in routes) null else ({
            val private = state.profile?.settings?.privateChats == true
            val openNote = { from: MemoryViewModel, own: Boolean ->
                { note: MemoryDocument ->
                    from.open(note)
                    open(ProfileStep.Memory(own))
                }
            }
            if (private) viewModel.ownMemory?.let { BotMemorySection(it, stringResource(Res.string.memory_private), openNote(it, true)) }
            viewModel.memory?.let { BotMemorySection(it, stringResource(if (private) Res.string.memory_bot else Res.string.memory_title), openNote(it, false)) }
            if (ServerRoute.MEMORY_SUGGESTIONS in routes && sharedSpace && Nadi2Theme.isDesktop) viewModel.suggestions?.let { SuggestedMemoriesSection(it) }
        }),
        onTools = if (ServerRoute.BOT_SWITCHES in routes) ({ open(ProfileStep.Tools) }) else null,
        switches = BotSwitchActions(ServerRoute.BOT_SWITCHES in routes, sharedSpace, viewModel::setSwitch, viewModel::setPrivateChats, voices, viewModel::setVoice, viewModel::setOwnersComputer),
        onNotifications = viewModel::setNotifications,
        onRetry = viewModel::load,
    )
    }
    if (openWork != null) {
        OpenWorkUndoToast(openWork, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
        OpenWorkSheets(openWork, work, botName)
    }
    if (routines != null) {
        val toast by routines.toast.collectAsStateWithLifecycle()
        RoutineStartedToast(
            toast,
            onOpenChat = onOpenGroup,
            onDismiss = routines::dismissToast,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
        )
    }
    }
    leaving?.let { go ->
        ConfirmDialog(
            title = stringResource(Res.string.routine_discard_title),
            message = stringResource(Res.string.bot_instructions_discard_text),
            confirmLabel = stringResource(Res.string.routine_discard),
            onConfirm = {
                leaving = null
                viewModel.closeInstructions()
                go()
            },
            onDismiss = { leaving = null },
            destructive = true,
        )
    }
    LaunchedEffect(openEdit, state.profile != null) {
        if (openEdit && state.profile != null) {
            viewModel.startEdit()
            onEditOpened()
        }
    }
    LaunchedEffect(state.archived) {
        if (state.archived) onArchived()
    }
    state.editing?.let { form ->
        BotFormHost(
            title = stringResource(Res.string.bot_edit_title),
            confirmLabel = stringResource(Res.string.bot_save),
            form = form,
            avatarId = botId,
            actions = BotFormActions(
                onColor = viewModel::setEditColor,
                onShape = viewModel::setEditShape,
                onPhoto = viewModel::setEditPhoto,
                onProblem = viewModel::showEditProblem,
                onConfirm = viewModel::saveEdit,
                onDismiss = viewModel::cancelEdit,
                onArchive = viewModel::askArchive,
            ),
        )
    }
    if (state.confirmingArchive) {
        ArchiveConfirm(state.profile?.name.orEmpty(), onConfirm = viewModel::archive, onDismiss = viewModel::cancelArchive)
    }
}

/**
 * The bot profile as it looks: avatar, name and what the bot does, and Edit, then the
 * instructions, model, routines, open work, files, apps and notifications. Stateless, for previews
 * and screenshots.
 */
@Composable
fun BotProfileContent(
    state: BotProfileUiState,
    wide: Boolean,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    /** Opens the Instructions page. */
    onInstructions: () -> Unit = {},
    /** The Model section's cards, which save on their own. */
    models: @Composable () -> Unit,
    /** The Computer section, which puts its own label; null where it is not shown here. */
    computer: (@Composable () -> Unit)? = null,
    /** The Routines section, which puts its own label; null where the server has no routines for the app. */
    routines: (@Composable () -> Unit)? = null,
    /** The Open work section, which puts its own label; null where the server has no open work for the app. */
    openWork: (@Composable () -> Unit)? = null,
    /** The Artifacts section, which puts its own label and hides while the bot has made no files. */
    artifacts: (@Composable () -> Unit)? = null,
    /** The Apps section, which puts its own label. */
    apps: (@Composable () -> Unit)? = null,
    /** Who can use the bot; null for someone who may not choose that. */
    access: (@Composable () -> Unit)? = null,
    /** The Email address section, which puts its own label and hides while the bot has none. */
    email: (@Composable () -> Unit)? = null,
    /** What the bot remembers, which puts its own labels and hides while there is nothing. */
    memory: (@Composable () -> Unit)? = null,
    /** Opens the bot's tools; null where the server does not save them for an app. */
    onTools: (() -> Unit)? = null,
    switches: BotSwitchActions = BotSwitchActions(),
    onNotifications: (Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    Column(modifier.fillMaxSize().background(colors.background)) {
        ProfileBar(stringResource(Res.string.bot_profile_title), wide, onClose, onBack = null)
        val profile = state.profile
        when {
            profile == null && state.loading -> Spinner()
            profile == null -> RetryLine(state.error?.text() ?: stringResource(Res.string.bot_load_failed), onRetry)
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 20.dp else Nadi2Spacing.lg)
                    .padding(bottom = Nadi2Spacing.xl),
            ) {
                ProfileHead(profile, wide, onEdit)
                AnimatedVisibility(state.notice != null, enter = fadeIn(tween(Nadi2Motion.COLOR_MS)), exit = fadeOut(tween(Nadi2Motion.COLOR_MS))) {
                    Text(
                        state.notice?.text().orEmpty(),
                        Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.md),
                        color = colors.destructive,
                        style = Nadi2Theme.type.caption,
                        textAlign = TextAlign.Center,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    ProfileSection(stringResource(Res.string.bot_instructions)) { InstructionsCard(profile.instructions, onInstructions) }
                    ProfileSection(stringResource(Res.string.bot_model)) {
                        models()
                    }
                    if (routines != null) Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) { routines() }
                    openWork?.invoke()
                    artifacts?.invoke()
                    apps?.invoke()
                    access?.invoke()
                    computer?.invoke()
                    email?.invoke()
                    memory?.invoke()
                    if (onTools != null && profile.settings.disabledBuiltinTools != null) BotToolsRow(profile.settings, onTools)
                    BotSwitches(profile, switches, onNotifications)
                }
            }
        }
    }
}

/** The bar over the profile, and over a page opened from it, which [onBack] leaves. */
@Composable
internal fun ProfileBar(title: String, wide: Boolean, onClose: () -> Unit, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    if (wide) {
        PaneHeader(hairline = false, startInset = if (onBack != null) -Nadi2Spacing.sm else 0.dp, actions = { actions(); CloseButton(onClose) }) {
            if (onBack != null) Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, tint = colors.mutedForeground, iconSize = 18.dp, square = true)
            Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle)
        }
    } else {
        TopBar(
            leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack ?: onClose, iconSize = 26.dp) },
            center = { if (onBack != null) TopBarTitle(title) },
            trailing = actions,
        )
    }
}

/** A page opened from the profile, in its place. */
@Composable
internal fun ProfilePage(
    title: String,
    wide: Boolean,
    onClose: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        ProfileBar(title, wide, onClose, onBack, actions)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 20.dp else Nadi2Spacing.lg).padding(top = if (wide) 8.dp else 12.dp, bottom = Nadi2Spacing.xl),
        ) { content() }
    }
}

@Composable
private fun ProfileHead(profile: BotProfile, wide: Boolean, onEdit: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(
        Modifier.fillMaxWidth().padding(top = if (wide) 28.dp else Nadi2Spacing.sm, bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BotAvatar(profile.color, profile.id, if (wide) 64.dp else 76.dp)
        Spacer(Modifier.height(Nadi2Spacing.lg))
        Text(
            profile.name,
            Modifier.semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.title,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (profile.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(profile.description, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Nadi2Spacing.lg))
        Nadi2Button(stringResource(Res.string.bot_edit), onEdit, variant = ButtonVariant.SECONDARY, size = if (wide) ButtonSize.DEFAULT else ButtonSize.SMALL, icon = Nadi2Icons.Pencil)
    }
}

/** A section's small muted label, with [action] (such as +) at its end. */
@Composable
internal fun ProfileSectionLabel(label: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg).heightIn(min = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).semantics { heading() }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        Box(Modifier.height(20.dp).wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) { action() }
    }
}

/** A small muted label over a card, as in the mockups' Model and Apps. */
@Composable
private fun ProfileSection(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(
            label,
            Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg).semantics { heading() },
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.caption,
        )
        content()
    }
}

/**
 * The New bot flow, wired to its [NewBotViewModel]: a dialog on a computer, a sheet on a phone.
 * [onCreated] gets the new bot once the server made it.
 */
@Composable
fun NewBotFlow(repository: BotRepository, onDismiss: () -> Unit, onCreated: (BotProfile) -> Unit) {
    val viewModel = viewModel(key = "new-bot") { NewBotViewModel(repository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = LocalHaptics.current
    LaunchedEffect(state.created) {
        state.created?.let {
            haptics.perform(HapticMoment.SUCCESS)
            onCreated(it)
            viewModel.consumeCreated()
        }
    }
    BotFormHost(
        title = stringResource(Res.string.bot_new_title),
        confirmLabel = stringResource(Res.string.bot_create),
        form = state.form,
        avatarId = null,
        actions = BotFormActions(
            onColor = viewModel::setColor,
            onShape = viewModel::setShape,
            onPhoto = viewModel::setPhoto,
            onProblem = viewModel::showProblem,
            onConfirm = viewModel::create,
            onDismiss = {
                viewModel.consumeCreated()
                onDismiss()
            },
        ),
    )
}

/** The words for a [BotMessage]: the app's own for a known case, the server's as it came. */
@Composable
internal fun BotMessage.text(): String = when (this) {
    is BotMessage.Known -> stringResource(text)
    is BotMessage.Server -> text
}
