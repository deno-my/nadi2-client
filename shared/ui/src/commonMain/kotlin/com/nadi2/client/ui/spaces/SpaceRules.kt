package com.nadi2.client.ui.spaces

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.spaces.SpacePolicy
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.artifacts.kind
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.rules_abilities
import com.nadi2.client.ui.resources.rules_all_tools
import com.nadi2.client.ui.resources.rules_apps
import com.nadi2.client.ui.resources.rules_choose_model
import com.nadi2.client.ui.resources.rules_create_bots
import com.nadi2.client.ui.resources.rules_limit_footer
import com.nadi2.client.ui.resources.rules_limit_tools
import com.nadi2.client.ui.resources.rules_no_match
import com.nadi2.client.ui.resources.rules_same_model
import com.nadi2.client.ui.resources.rules_same_model_off
import com.nadi2.client.ui.resources.rules_search
import com.nadi2.client.ui.resources.rules_servers
import com.nadi2.client.ui.resources.rules_tools_new_off
import com.nadi2.client.ui.resources.rules_tools_off
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What of a space's page this server has for an app. */
data class SpaceParts(
    /** The people of a space, and the settings it can have of its own. */
    val members: Boolean = true,
    val removesMembers: Boolean = false,
    val leaves: Boolean = false,
    val enrolls: Boolean = false,
    val rules: Boolean = false,
    val computerSize: Boolean = false,
    val approvals: Boolean = false,
    val voice: Boolean = false,
    val models: Boolean = false,
) {
    constructor(routes: Set<ServerRoute>) : this(
        ServerRoute.RENAME_SPACE in routes,
        ServerRoute.REMOVE_SPACE_MEMBER in routes, ServerRoute.LEAVE_SPACE in routes, ServerRoute.SPACE_ENROLLMENT in routes, ServerRoute.SPACE_POLICY in routes,
        ServerRoute.COMPUTER_SIZE in routes, ServerRoute.APPROVAL_RULES in routes, ServerRoute.VOICE_SETTINGS in routes, models = true,
    )
}

internal data class SpaceRulesState(
    val spaceId: String? = null,
    /** What the switches show; null until it is read, or where the person may not see the rules. */
    val policy: SpacePolicy? = null,
    /** The models the server runs for everyone, to choose the one from. */
    val models: List<ModelChoice> = emptyList(),
    val unread: Nadi2Error? = null,
    val problem: Nadi2Error? = null,
    /** The page with the tools is open. */
    val toolsOpen: Boolean = false,
)

/** The rules of the space whose page is open, for its owner alone. */
class SpaceRules(private val api: SpacesApi, private val catalogOf: suspend (spaceId: String) -> ModelCatalog?, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(SpaceRulesState())

    internal val state: StateFlow<SpaceRulesState> = mutableState.asStateFlow()

    internal val search = TextFieldState()

    private var saved: SpacePolicy? = null
    private var saving: Job? = null
    private var first: ModelChoice? = null

    /** Counts the times a page was opened, so that a save from before does not mix with what is read now. */
    private var visit = 0

    fun open(spaceId: String) {
        visit++
        saving = null
        saved = null
        first = null
        search.clearText()
        mutableState.value = SpaceRulesState(spaceId)
        load()
    }

    fun load() {
        val spaceId = state.value.spaceId ?: return
        scope.launch {
            when (val answer = api.policy(spaceId)) {
                is Nadi2Result.Success -> update(spaceId) {
                    saved = answer.value
                    it.copy(policy = answer.value.takeIf { policy -> policy.canEdit }, unread = null)
                }
                // Someone who may not see the rules is not told of them.
                is Nadi2Result.Failure -> update(spaceId) { it.copy(unread = answer.error.takeUnless { error -> error is Nadi2Error.Http && error.status in setOf(403, 404) }) }
            }
            if (state.value.policy == null) return@launch
            val catalog = catalogOf(spaceId) ?: return@launch
            val managed = catalog.models.filter { it.managed }
            update(spaceId) {
                first = catalog.find(catalog.defaultProvider, catalog.defaultModel)?.takeIf { model -> model.managed } ?: managed.firstOrNull()
                it.copy(models = managed)
            }
        }
    }

    fun close() {
        mutableState.value = SpaceRulesState()
        search.clearText()
    }

    fun back(): Boolean {
        if (!state.value.toolsOpen) return false
        search.clearText()
        mutableState.update { it.copy(toolsOpen = false) }
        return true
    }

    internal fun openTools() = mutableState.update { it.copy(toolsOpen = true) }

    internal fun sameModel(on: Boolean) {
        val model = if (on) first ?: return else null
        change { it.copy(model = model?.let { one -> SpacePolicy.Model(one.provider, one.id) }) }
    }

    internal fun choose(model: ModelChoice) = change { it.copy(model = SpacePolicy.Model(model.provider, model.id)) }

    internal fun letCreate(on: Boolean) = change { it.copy(membersCreateBots = on) }

    internal fun limitTools(on: Boolean) = change { it.limitingTools(on) }

    internal fun allow(tool: SpacePolicy.Tool, on: Boolean) = change { it.allowing(tool, on) }

    /** Shows the change at once and saves the latest there is, one save after another. */
    private fun change(edit: (SpacePolicy) -> SpacePolicy) {
        val spaceId = state.value.spaceId ?: return
        update(spaceId) { it.copy(policy = it.policy?.let(edit), problem = null) }
        if (saving?.isActive == true) return
        val here = visit
        saving = scope.launch {
            while (visit == here && state.value.spaceId == spaceId) {
                val wanted = state.value.policy ?: break
                if (wanted == saved) break
                val answer = api.savePolicy(spaceId, wanted)
                // Opened again meanwhile: what it read may be from before this save.
                if (visit != here) return@launch load()
                when (answer) {
                    is Nadi2Result.Success -> update(spaceId) {
                        // The server's own list of tools stays, as a save may answer without it.
                        saved = wanted
                        it
                    }
                    is Nadi2Result.Failure -> {
                        update(spaceId) { it.copy(policy = saved, problem = answer.error) }
                        break
                    }
                }
            }
        }
    }

    private fun update(spaceId: String, change: (SpaceRulesState) -> SpaceRulesState) = mutableState.update { if (it.spaceId == spaceId) change(it) else it }
}

/** The rules of a space. With the number of [people] in it, they show where one is set or there are others to set one for. */
@Composable
internal fun SpaceRulesSection(rules: SpaceRules, heading: String? = null, people: Int? = null) {
    val state by rules.state.collectAsStateWithLifecycle()
    state.unread?.let { RetryLine(it.userText(), rules::load) }
    val policy = state.policy ?: return
    if (people != null && people < 2 && !policy.limits) return
    var choosing by remember { mutableStateOf(false) }
    val same = stringResource(Res.string.rules_same_model)
    val eachItsOwn = stringResource(Res.string.rules_same_model_off)
    val chooses = stringResource(Res.string.rules_choose_model)
    val create = stringResource(Res.string.rules_create_bots)
    val limit = stringResource(Res.string.rules_limit_tools)
    val model = policy.model?.let { set -> state.models.firstOrNull { it.provider == set.provider && it.id == set.modelId }?.label ?: set.modelId }
    val tools = when {
        policy.allowedTools == null -> stringResource(Res.string.rules_all_tools)
        policy.toolsOff == 0 -> stringResource(Res.string.rules_tools_new_off)
        else -> pluralStringResource(Res.plurals.rules_tools_off, policy.toolsOff, policy.toolsOff)
    }
    SettingsSection(heading) {
        if (policy.model != null || state.models.isNotEmpty()) {
            row(same, subtitle = eachItsOwn.takeIf { policy.model == null }, trailing = SettingsTrailing.Switch(policy.model != null, enabled = policy.model != null || state.models.isNotEmpty(), rules::sameModel))
            if (policy.model != null) row(chooses, trailing = SettingsTrailing.ValueChevron(model.orEmpty()), onClick = { choosing = state.models.isNotEmpty() }) {
                Nadi2Dropdown(choosing, { choosing = false }, minWidth = 260.dp) {
                    for (one in state.models) DropdownChoice(one.label, checked = one.provider == policy.model?.provider && one.id == policy.model?.modelId, picks = true) {
                        choosing = false
                        rules.choose(one)
                    }
                }
            }
        }
        row(create, trailing = SettingsTrailing.Switch(policy.membersCreateBots, rules::letCreate))
        row(limit, subtitle = tools, trailing = SettingsTrailing.Chevron, onClick = rules::openTools)
    }
    state.problem?.let { ErrorLine(it.userText()) }
}

/** Which tools every bot in the space may use. */
@Composable
internal fun SpaceToolsPage(rules: SpaceRules, state: SpaceRulesState, policy: SpacePolicy) {
    val limit = stringResource(Res.string.rules_limit_tools)
    val limited = policy.allowedTools != null
    SettingsSection(null, footer = stringResource(Res.string.rules_limit_footer)) { row(limit, trailing = SettingsTrailing.Switch(limited, rules::limitTools)) }
    state.problem?.let { ErrorLine(it.userText()) }
    if (!limited) return
    SearchField(rules.search, placeholder = stringResource(Res.string.rules_search), onClear = { rules.search.clearText() })
    val words = rules.search.text.toString().trim()
    val found = policy.tools.filter { it.name.contains(words, ignoreCase = true) }
    if (found.isEmpty()) Text(stringResource(Res.string.rules_no_match), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    val kinds = found.groupBy { it.kind }
    for ((kind, tools) in kinds) SettingsSection(
        stringResource(
            when (kind) {
                "app" -> Res.string.rules_apps
                "mcp" -> Res.string.rules_servers
                else -> Res.string.rules_abilities
            },
        ),
    ) { for (tool in tools) row(tool.name, trailing = SettingsTrailing.Switch(policy.allows(tool)) { rules.allow(tool, it) }) }
}
