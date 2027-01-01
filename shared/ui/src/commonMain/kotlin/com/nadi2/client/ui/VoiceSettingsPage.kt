package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.data.voice.VoiceConnection
import com.nadi2.client.data.voice.VoiceOption
import com.nadi2.client.data.voice.VoiceProvider
import com.nadi2.client.data.voice.VoiceSettings
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.read_cannot_play
import com.nadi2.client.ui.resources.read_in_call
import com.nadi2.client.ui.resources.read_no_credit
import com.nadi2.client.ui.resources.read_stop
import com.nadi2.client.ui.resources.settings_voice
import com.nadi2.client.ui.resources.speech_speed
import com.nadi2.client.ui.resources.speech_speed_help
import com.nadi2.client.ui.resources.voice_account_default
import com.nadi2.client.ui.resources.voice_by_id
import com.nadi2.client.ui.resources.voice_connect
import com.nadi2.client.ui.resources.voice_default
import com.nadi2.client.ui.resources.voice_default_named
import com.nadi2.client.ui.resources.voice_disconnect
import com.nadi2.client.ui.resources.voice_disconnect_body
import com.nadi2.client.ui.resources.voice_disconnect_title
import com.nadi2.client.ui.resources.voice_free
import com.nadi2.client.ui.resources.voice_free_help
import com.nadi2.client.ui.resources.voice_hear
import com.nadi2.client.ui.resources.voice_key
import com.nadi2.client.ui.resources.voice_load_failed
import com.nadi2.client.ui.resources.voice_model
import com.nadi2.client.ui.resources.voice_new_key
import com.nadi2.client.ui.resources.voice_none_yet
import com.nadi2.client.ui.resources.voice_not_set
import com.nadi2.client.ui.resources.voice_on_web
import com.nadi2.client.ui.resources.voice_or_key
import com.nadi2.client.ui.resources.voice_paste_id
import com.nadi2.client.ui.resources.voice_provider
import com.nadi2.client.ui.resources.voice_replace_key
import com.nadi2.client.ui.resources.voice_sample
import com.nadi2.client.ui.resources.voice_unknown_id
import com.nadi2.client.ui.resources.voice_use
import com.nadi2.client.ui.resources.voice_use_voice
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.ReadAloudProblem
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.speech.speechPlaybackAvailable
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.SPEEDS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val MAX_KEY = 4096
private const val MAX_VOICE_ID = 120

/** Opens the settings of the voice that applies in a space; null where they cannot be shown. */
val LocalOpenVoiceSettings = staticCompositionLocalOf<((spaceId: String?) -> Unit)?> { null }

data class VoiceUiState(
    val settings: VoiceSettings? = null,
    val loadError: Nadi2Error? = null,
    /** The provider the person looks at; null for what is in use. */
    val picked: String? = null,
    /** The voices and speech models of the shown provider; null until they are read. */
    val voices: List<VoiceOption>? = null,
    val models: List<VoiceOption> = emptyList(),
    val busy: Boolean = false,
    val error: Nadi2Error? = null,
    /** A voice id no voice goes by. */
    val unknownVoice: Boolean = false,
) {
    val shown: VoiceProvider? get() = settings?.let { all -> all.providers.firstOrNull { it.id == (picked ?: all.provider) } }

    /** A provider of the person's own speaks now, and the server's own voice can be gone back to. */
    val freeBeside: Boolean get() = settings?.provider != null && settings.includedAvailable == true
}

/** Settings' Voice: what speaks and transcribes for the account, or for a space with a voice of its own. */
class VoiceSettingsViewModel(
    private val api: VoiceApi,
    /** Plays the sample. */
    speaker: (CoroutineScope) -> ReadAloud,
    /** Another service may get the recordings from now on. */
    private val onChanged: () -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = mutableState.asStateFlow()
    val speaker: ReadAloud = speaker(scope)

    /** How many changes were answered. Settings asked for before the last of them are old. */
    private var changes = 0

    fun load() {
        mutableState.update { it.copy(picked = null, error = null, unknownVoice = false) }
        val before = changes
        scope.launch {
            when (val read = api.settings()) {
                is Nadi2Result.Failure -> mutableState.update { it.copy(loadError = read.error) }
                is Nadi2Result.Success -> if (changes == before) {
                    mutableState.update { it.copy(settings = read.value, loadError = null) }
                    readChoices()
                }
            }
        }
    }

    /** Uses the connected [provider] from now on, or the server's own voice for null. One that is not connected is only shown, to connect it. */
    fun pick(provider: String?) {
        val settings = state.value.settings ?: return
        if (state.value.busy) return
        val saved = settings.providers.firstOrNull { it.id == provider && it.connected && it.id != settings.provider }
        when {
            provider == null && state.value.freeBeside -> change(provider = null) { api.use(null) }
            saved != null && settings.includedAvailable != null -> change(provider = saved.id) { api.use(saved.id) }
            // An older server switches by the voice alone.
            saved != null && saved.voiceId.isNotEmpty() -> change(provider = saved.id) { api.setVoice(saved.id, saved.voiceId) }
            else -> {
                mutableState.update { it.copy(picked = provider, voices = null, models = emptyList(), error = null, unknownVoice = false) }
                scope.launch { readChoices() }
            }
        }
    }

    fun connect(key: String, onDone: () -> Unit) = changeShown(onDone) { api.connect(it.id, key) }

    fun connectWith(connection: VoiceConnection) = changeShown { api.connectWith(it.id, connection) }

    fun disconnect() = changeShown { api.disconnect(it.id) }

    fun setVoice(voice: String) = changeShown { api.setVoice(it.id, voice) }

    fun setModel(model: String) = changeShown { api.setSpeechModel(it.id, model) }

    /** Uses the voice that goes by a pasted [id], once its provider knows it. */
    fun useVoiceId(id: String, onDone: () -> Unit) = changeShown(onDone) { provider ->
        when (val found = if (provider.voiceLookup) api.lookup(provider.id, id) else Nadi2Result.Success(VoiceOption(id.trim(), id.trim()))) {
            is Nadi2Result.Success -> api.setVoice(provider.id, found.value.id)
            is Nadi2Result.Failure -> {
                if ((found.error as? Nadi2Error.Http)?.status !in listOf(400, 404)) found
                else null.also { mutableState.update { it.copy(unknownVoice = true) } }
            }
        }
    }

    private fun changeShown(onDone: () -> Unit = {}, send: suspend (VoiceProvider) -> Nadi2Result<VoiceSettings>?) {
        val shown = state.value.shown ?: return
        change(shown.id, onDone) { send(shown) }
    }

    /** Sends one change at a time. Until it is answered, and when it fails, the page stays at what it showed. */
    private fun change(provider: String?, onDone: () -> Unit = {}, send: suspend () -> Nadi2Result<VoiceSettings>?) {
        if (state.value.busy) return
        speaker.stop()
        mutableState.update { it.copy(busy = true, error = null, unknownVoice = false) }
        scope.launch {
            val answer = send()
            if (answer is Nadi2Result.Success) changes++
            onChanged()
            mutableState.update {
                when (answer) {
                    null -> it.copy(busy = false)
                    is Nadi2Result.Failure -> it.copy(busy = false, error = answer.error)
                    is Nadi2Result.Success -> {
                        // At the provider that was changed, unless it is disconnected now.
                        val next = it.copy(busy = false, settings = answer.value, picked = provider?.takeIf { id -> answer.value.providers.any { p -> p.id == id && p.connected } })
                        if (next.shown?.id == it.shown?.id) next else next.copy(voices = null, models = emptyList())
                    }
                }
            }
            if (answer is Nadi2Result.Success) {
                onDone()
                readChoices()
            }
        }
    }

    private suspend fun readChoices() {
        val provider = state.value.shown?.takeIf { it.connected } ?: return mutableState.update { it.copy(voices = emptyList(), models = emptyList()) }
        val models = if (provider.takesSpeechModel) api.speechModels(provider.id).getOrNull().orEmpty() else emptyList()
        val voices = api.voices(provider.id).getOrNull().orEmpty()
        mutableState.update { if (it.shown?.id == provider.id) it.copy(voices = voices, models = models) else it }
    }
}

class VoiceArea(private val viewModel: VoiceSettingsViewModel, private val speed: SpeechSpeed) : SettingsArea {
    override fun open() = viewModel.load()

    override fun leave() = viewModel.speaker.stop()

    override fun back(): Boolean = false

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsStateWithLifecycle()
        return listOf(SettingsAreaPage("voice", stringResource(Res.string.settings_voice)) { VoicePage(viewModel, state, speed) })
    }
}

/** No provider chosen: nothing speaks, or the server's own voice does. */
private const val NONE = ""

@Composable
private fun VoicePage(viewModel: VoiceSettingsViewModel, state: VoiceUiState, speed: SpeechSpeed) {
    val desktop = Nadi2Theme.isDesktop
    if (speechPlaybackAvailable) SettingsSection(stringResource(Res.string.speech_speed), footer = stringResource(Res.string.speech_speed_help)) {
        custom {
            SegmentedControl(
                SPEEDS.map { (value, label) -> Segment(value, label) }, speed.value, speed::set,
                Modifier.padding(horizontal = if (desktop) Nadi2Spacing.lg else 12.dp, vertical = 10.dp).widthIn(max = 360.dp).fillMaxWidth(),
            )
        }
    }
    val settings = state.settings
    if (settings == null) {
        if (state.loadError != null) RetryLine(stringResource(Res.string.voice_load_failed), viewModel::load) else Spinner()
        return
    }
    val shown = state.shown
    Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(if (desktop) 18.dp else 20.dp)) {
        val label = stringResource(Res.string.voice_provider)
        val none = stringResource(if (settings.included || state.freeBeside) Res.string.voice_free else Res.string.voice_not_set)
        LabelledField(label, help = if (settings.included && shown == null) stringResource(Res.string.voice_free_help) else null) {
            SelectField(
                label,
                listOfNotNull(SelectOption(NONE, none).takeIf { settings.provider == null || state.freeBeside }) + settings.providers.map { SelectOption(it.id, it.label) },
                shown?.id ?: NONE, { viewModel.pick(it.ifEmpty { null }) }, enabled = !state.busy,
            )
        }
        if (shown != null) if (shown.connected) Connected(viewModel, state, shown) else Connecting(viewModel, state, shown)
        state.error?.let { ErrorLine(it.voiceText()) }
        if (shown == null && settings.included) Sample(viewModel)
    }
}

@Composable
private fun Nadi2Error.voiceText(): String = if ((this as? Nadi2Error.Http)?.code == "VOICE_OUT_OF_CREDIT") stringResource(Res.string.read_no_credit) else userText()

/** The way to connect [provider]: a model connection the person has, or a key. */
@Composable
private fun Connecting(viewModel: VoiceSettingsViewModel, state: VoiceUiState, provider: VoiceProvider) {
    for (connection in provider.modelConnections) {
        Nadi2Button(stringResource(Res.string.voice_use, connection.label), { viewModel.connectWith(connection) }, pill = !Nadi2Theme.isDesktop, enabled = !state.busy)
    }
    if (!provider.takesKey) return Text(stringResource(Res.string.voice_on_web), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    KeyForm(viewModel, state, provider, stringResource(if (provider.modelConnections.isEmpty()) Res.string.voice_key else Res.string.voice_or_key), stringResource(Res.string.voice_connect))
}

@Composable
private fun KeyForm(viewModel: VoiceSettingsViewModel, state: VoiceUiState, provider: VoiceProvider, label: String, action: String, onDone: () -> Unit = {}) {
    val key = rememberTextFieldState()
    LaunchedEffect(provider.id) { key.clearText() }
    val ready = key.text.trim().length >= provider.minKeyLength.coerceAtLeast(1)
    val connect = {
        if (ready && !state.busy) viewModel.connect(key.text.toString()) {
            key.clearText()
            onDone()
        }
    }
    LabelledField(label) {
        ProviderField(key, label, secret = true, enabled = !state.busy, failed = state.error != null, inputTransformation = InputTransformation.maxLength(MAX_KEY), onSubmit = { connect() })
    }
    Nadi2Button(action, { connect() }, pill = !Nadi2Theme.isDesktop, enabled = ready, busy = state.busy)
}

/** What a connected [provider] speaks with. */
@Composable
private fun Connected(viewModel: VoiceSettingsViewModel, state: VoiceUiState, provider: VoiceProvider) {
    var byId by remember(provider.id) { mutableStateOf(false) }
    var replacing by remember(provider.id) { mutableStateOf(false) }
    var leaving by remember(provider.id) { mutableStateOf(false) }
    if (state.models.isNotEmpty()) {
        val label = stringResource(Res.string.voice_model)
        val default = provider.defaultSpeechModel?.let { id -> state.models.firstOrNull { it.id == id }?.label ?: id }
        val first = if (default == null) stringResource(Res.string.voice_default) else stringResource(Res.string.voice_default_named, default)
        LabelledField(label) { SelectField(label, listOf(SelectOption(NONE, first)) + state.models.options(provider.speechModel), provider.speechModel, viewModel::setModel, enabled = !state.busy) }
    }
    val voices = state.voices
    if (voices == null) Spinner() else if (voices.isNotEmpty() || provider.voiceId.isNotEmpty()) {
        val label = stringResource(Res.string.settings_voice)
        LabelledField(label) { SelectField(label, voices.options(provider.voiceId), provider.voiceId, viewModel::setVoice, enabled = !state.busy) }
    }
    Sample(viewModel)
    if (provider.takesVoiceId) {
        Disclosure(stringResource(Res.string.voice_by_id), byId) { byId = it }
        if (byId) {
            val id = rememberTextFieldState()
            val label = stringResource(Res.string.voice_paste_id)
            val use = {
                if (id.text.isNotBlank()) viewModel.useVoiceId(id.text.toString()) { byId = false }
            }
            LabelledField(label, error = if (state.unknownVoice) stringResource(Res.string.voice_unknown_id) else null) {
                ProviderField(id, label, pastes = true, mono = true, enabled = !state.busy, failed = state.unknownVoice, inputTransformation = InputTransformation.maxLength(MAX_VOICE_ID), onSubmit = { use() })
            }
            Nadi2Button(stringResource(Res.string.voice_use_voice), { use() }, variant = ButtonVariant.SECONDARY, pill = !Nadi2Theme.isDesktop, enabled = id.text.isNotBlank(), busy = state.busy)
        }
    }
    if (provider.takesKey) {
        val connections = provider.modelConnections.takeUnless { provider.linked }.orEmpty()
        Disclosure(stringResource(if (provider.linked) Res.string.voice_or_key else Res.string.voice_replace_key), replacing) { replacing = it }
        if (replacing) {
            for (connection in connections) {
                Nadi2Button(stringResource(Res.string.voice_use, connection.label), { viewModel.connectWith(connection) }, variant = ButtonVariant.SECONDARY, pill = !Nadi2Theme.isDesktop, enabled = !state.busy)
            }
            KeyForm(viewModel, state, provider, stringResource(Res.string.voice_new_key), stringResource(Res.string.voice_replace_key)) { replacing = false }
        }
    } else Text(stringResource(Res.string.voice_on_web), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    val disconnect = stringResource(Res.string.voice_disconnect)
    Nadi2Button(disconnect, { leaving = true }, variant = ButtonVariant.OUTLINE, ink = Nadi2Theme.colors.destructive, pill = !Nadi2Theme.isDesktop, enabled = !state.busy)
    if (leaving) ConfirmDialog(
        stringResource(Res.string.voice_disconnect_title, provider.label), stringResource(Res.string.voice_disconnect_body), disconnect,
        onConfirm = {
            leaving = false
            viewModel.disconnect()
        },
        onDismiss = { leaving = false }, destructive = true,
    )
}

/** These, and the chosen one when the provider does not list it. */
internal fun List<VoiceOption>.options(chosen: String): List<SelectOption> =
    listOfNotNull(SelectOption(chosen, chosen).takeIf { chosen.isNotEmpty() && none { it.id == chosen } }) + map { SelectOption(it.id, it.label, it.description?.ifBlank { null }) }

/** "Hear a sample" in the voice that is in use. */
@Composable
private fun Sample(viewModel: VoiceSettingsViewModel) {
    if (!speechPlaybackAvailable) return
    val speaker = viewModel.speaker
    val playing = speaker.messageId != null
    val words = stringResource(Res.string.voice_sample)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Nadi2Button(
            stringResource(if (playing) Res.string.read_stop else Res.string.voice_hear), { if (playing) speaker.stop() else speaker.say("sample", words, null) },
            variant = ButtonVariant.SECONDARY, icon = if (playing) Nadi2Icons.Square else Nadi2Icons.Play, pill = !Nadi2Theme.isDesktop,
        )
    }
    speaker.problem?.let { problem ->
        ErrorLine(
            when (problem) {
                ReadAloudProblem.NoVoice -> stringResource(Res.string.voice_none_yet)
                ReadAloudProblem.CannotPlay -> stringResource(Res.string.read_cannot_play)
                ReadAloudProblem.InCall -> stringResource(Res.string.read_in_call)
                is ReadAloudProblem.Refused -> problem.error.voiceText()
            },
        )
    }
}

/** The voice a bot speaks in: the account's, or one of its own. Nothing while there is no voice to choose. */
@Composable
internal fun BotVoicePicker(chosen: String?, voices: List<VoiceOption>, enabled: Boolean, onChange: (String?) -> Unit) {
    if (voices.isEmpty() && chosen == null) return
    val label = stringResource(Res.string.settings_voice)
    LabelledField(label) {
        SelectField(label, listOf(SelectOption(NONE, stringResource(Res.string.voice_account_default))) + voices.options(chosen.orEmpty()), chosen.orEmpty(), { onChange(it.ifEmpty { null }) }, enabled = enabled)
    }
}
