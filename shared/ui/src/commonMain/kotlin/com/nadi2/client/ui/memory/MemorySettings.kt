package com.nadi2.client.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.memory.MemoryProviderConfig
import com.nadi2.client.data.memory.ProviderFormRules
import com.nadi2.client.data.memory.ProviderSetting
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_advanced
import com.nadi2.client.ui.resources.memory_connect
import com.nadi2.client.ui.resources.memory_connected
import com.nadi2.client.ui.resources.memory_disconnect
import com.nadi2.client.ui.resources.memory_disconnect_body
import com.nadi2.client.ui.resources.memory_disconnect_title
import com.nadi2.client.ui.resources.memory_edit
import com.nadi2.client.ui.resources.memory_load_failed
import com.nadi2.client.ui.resources.memory_nothing
import com.nadi2.client.ui.resources.memory_provider
import com.nadi2.client.ui.resources.memory_provider_body
import com.nadi2.client.ui.resources.memory_provider_name
import com.nadi2.client.ui.resources.memory_save
import com.nadi2.client.ui.resources.memory_saved_secret
import com.nadi2.client.ui.resources.memory_scope
import com.nadi2.client.ui.resources.memory_scope_isolated
import com.nadi2.client.ui.resources.memory_scope_shared
import com.nadi2.client.ui.resources.memory_shared_one
import com.nadi2.client.ui.resources.spaces_use_account
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** Settings, Memory provider: the account's, for every Space without its own. */
class MemoryProviderArea(private val viewModel: MemorySettingsViewModel) : SettingsArea {
    override fun open() = viewModel.loadProvider()

    override fun back(): Boolean = viewModel.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsStateWithLifecycle()
        return buildList {
            add(SettingsAreaPage("memory", stringResource(Res.string.memory_provider)) { ProviderSection(viewModel, state) })
            state.form?.let { form ->
                add(SettingsAreaPage("provider", if (state.config == null) stringResource(Res.string.memory_provider) else form.option.displayName) { ProviderFormPage(viewModel, state, form) })
            }
        }
    }

    @Composable
    override fun Questions() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        if (state.askingToDisconnect) ConfirmDialog(
            title = stringResource(Res.string.memory_disconnect_title),
            message = stringResource(Res.string.memory_disconnect_body),
            confirmLabel = stringResource(Res.string.memory_disconnect),
            onConfirm = viewModel::disconnect, onDismiss = viewModel::keep, destructive = true,
        )
    }
}

/** The connected provider, or the way to connect one. That [ofSpace] gives way to the account's when it is let go of. */
@Composable
internal fun ProviderSection(viewModel: MemorySettingsViewModel, state: MemorySettingsState, ofSpace: Boolean = false) {
    val options = state.options
    val config = state.config
    val heading = stringResource(Res.string.memory_provider)
    val body = stringResource(Res.string.memory_provider_body)
    val connect = stringResource(Res.string.memory_connect)
    val connected = stringResource(Res.string.memory_connected)
    val edit = stringResource(Res.string.memory_edit)
    val disconnect = stringResource(if (ofSpace) Res.string.spaces_use_account else Res.string.memory_disconnect)
    val destructive = Nadi2Theme.colors.destructive
    when {
        state.loadError != null -> RetryLine(state.loadError.text(), viewModel::loadProvider)
        options == null -> Spinner()
        config != null -> Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            state.problem?.let { ErrorLine(it.text()) }
            SettingsSection(heading) {
                val option = options.firstOrNull { it.id == config.provider }
                row(option?.displayName ?: config.provider, icon = Nadi2Icons.Link, subtitle = config.connectionLabel ?: config.provider, trailing = SettingsTrailing.Value(connected))
                custom { ScopePicker(config.defaultMemoryScope, enabled = !state.busy, Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md), viewModel::setScope) }
                if (option != null) row(edit, trailing = SettingsTrailing.Chevron, onClick = viewModel::openForm)
                row(disconnect, titleColor = destructive, onClick = viewModel::askToDisconnect)
            }
        }
        options.isNotEmpty() -> SettingsSection(heading, footer = body) { row(connect, icon = Nadi2Icons.Plus, trailing = SettingsTrailing.Chevron, onClick = viewModel::openForm) }
    }
}

@Composable
private fun ScopePicker(scope: String, enabled: Boolean, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val label = stringResource(Res.string.memory_scope)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(label, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control)
        SegmentedControl(
            listOf(Segment(MemoryProviderConfig.ISOLATED, stringResource(Res.string.memory_scope_isolated)), Segment(MemoryProviderConfig.SHARED, stringResource(Res.string.memory_scope_shared))),
            scope, { if (enabled) onChange(it) }, Modifier.fillMaxWidth(),
        )
    }
}

/** What the bots of a Space remember together, a row for each note. */
@Composable
internal fun SpaceNotes(viewModel: MemoryViewModel, state: MemoryState) {
    val documents = state.documents
    when {
        documents == null && state.loadFailed -> RetryLine(stringResource(Res.string.memory_load_failed), viewModel::load)
        documents == null -> Spinner()
        documents.isEmpty() -> EmptyState(stringResource(Res.string.memory_nothing), "", Modifier.fillMaxWidth(), icon = Nadi2Icons.Brain)
        else -> {
            val nothing = stringResource(Res.string.memory_nothing)
            val titles = documents.map { memoryTitle(it, documents) }
            SettingsSection(null, footer = stringResource(Res.string.memory_shared_one)) {
                documents.forEachIndexed { index, note ->
                    row(titles[index], icon = Nadi2Icons.Brain, subtitle = note.preview ?: nothing, subtitleLines = 1, trailing = SettingsTrailing.Chevron, onClick = { viewModel.open(note) })
                }
            }
        }
    }
}

@Composable
internal fun ProviderFormPage(viewModel: MemorySettingsViewModel, state: MemorySettingsState, form: ProviderForm) {
    val new = state.config == null
    val values = form.values
    val visible = form.rules.visible(values)
    var advanced by rememberSaveable(form.option.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        state.problem?.let { ErrorLine(it.text()) }
        if (new) {
            Text(stringResource(Res.string.memory_provider_body), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
            val label = stringResource(Res.string.memory_provider_name)
            LabelledField(label) { SelectField(label, state.options.orEmpty().map { SelectOption(it.id, it.displayName) }, form.option.id, viewModel::choose, enabled = !state.busy) }
        }
        visible.filter { !it.advanced }.forEach { ProviderSettingField(it, form, values, state.busy) }
        val more = visible.filter { it.advanced }
        if (new || more.isNotEmpty()) {
            Row {
                Nadi2Button(
                    stringResource(Res.string.memory_advanced), { advanced = !advanced }, variant = ButtonVariant.SECONDARY,
                    icon = if (advanced) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown,
                )
            }
            if (advanced) {
                if (new) ScopePicker(state.newScope, enabled = !state.busy, onChange = viewModel::setScope)
                more.forEach { ProviderSettingField(it, form, values, state.busy) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Nadi2Button(stringResource(if (new) Res.string.memory_connect else Res.string.memory_save), viewModel::submit, enabled = form.rules.ready(values), busy = state.busy)
        }
    }
}

@Composable
private fun ProviderSettingField(field: ProviderSetting, form: ProviderForm, values: Map<String, String>, busy: Boolean) {
    val label = providerWords(field.label)
    when {
        field.isToggle -> SettingsSection(null) { row(label, trailing = SettingsTrailing.Switch(values[field.key] == "true", enabled = !busy) { form.choose(field, it.toString()) }) }
        field.isSelect -> Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text(label, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
            SegmentedControl(field.options.map { Segment(it.value, providerWords(it.label)) }, values[field.key].orEmpty(), { if (!busy) form.choose(field, it) }, Modifier.fillMaxWidth())
        }
        else -> {
            val problem = when (val problem = form.rules.problem(field, values)) {
                is ProviderFormRules.Problem.Refused -> problem.message
                is ProviderFormRules.Problem.Missing -> problem.message?.takeIf { form.saysMissing(field) }
                else -> null
            }
            LabelledField(label, help = field.description?.let { providerWords(it) }, error = problem?.let { providerWords(it) }) {
                ProviderField(
                    form.text(field), label, secret = field.isSecret, enabled = !busy, failed = problem != null,
                    // Left empty, a required secret stays the one that is saved.
                    placeholder = if (field.isSecret && field.required && form.rules.keepsSecrets(values)) stringResource(Res.string.memory_saved_secret) else field.placeholder.orEmpty(),
                )
            }
        }
    }
}
