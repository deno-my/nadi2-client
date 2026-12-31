package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiRecipient
import com.nadi2.client.data.auth.AiSharing
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.settings_memory
import com.nadi2.client.ui.resources.settings_voice
import com.nadi2.client.ui.resources.sharing_about_memory
import com.nadi2.client.ui.resources.sharing_about_model
import com.nadi2.client.ui.resources.sharing_about_voice
import com.nadi2.client.ui.resources.sharing_allow
import com.nadi2.client.ui.resources.sharing_ask_memory
import com.nadi2.client.ui.resources.sharing_ask_model
import com.nadi2.client.ui.resources.sharing_ask_optional
import com.nadi2.client.ui.resources.sharing_ask_page
import com.nadi2.client.ui.resources.sharing_ask_page_withdraw
import com.nadi2.client.ui.resources.sharing_ask_title
import com.nadi2.client.ui.resources.sharing_ask_voice
import com.nadi2.client.ui.resources.sharing_load_failed
import com.nadi2.client.ui.resources.sharing_models
import com.nadi2.client.ui.resources.sharing_none
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.resources.sharing_policies
import com.nadi2.client.ui.resources.sharing_withdraw
import com.nadi2.client.ui.resources.sharing_withdraw_all
import com.nadi2.client.ui.resources.sharing_withdraw_body
import com.nadi2.client.ui.resources.sharing_withdraw_title
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val PRIVACY = "https://nadi.bot/privacy/"

data class AiSharingState(val sharing: AiSharing? = null, val busy: Boolean = false, val error: Nadi2Error? = null) {
    /** False until it is read, and on a server that does not say who gets what. */
    val offered: Boolean get() = sharing != null || error != null && (error as? Nadi2Error.Http)?.status != 404
}

/** "AI data sharing" of the account: every service that gets the person's content, each to allow or not. */
class AiSharingViewModel(private val api: AiSharingApi, private val consent: AiConsent, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(AiSharingState())
    val state: StateFlow<AiSharingState> = mutableState.asStateFlow()

    fun load() = change { api.read() }

    fun set(recipient: AiRecipient, allow: Boolean) {
        val shown = state.value.sharing ?: return
        change {
            when {
                !allow -> api.revoke(recipient.key)
                consent.ask(recipient) -> api.allow(shown, recipient.key)
                else -> null
            }
        }
    }

    fun withdraw() = change { api.revoke(null) }

    private fun change(send: suspend () -> Nadi2Result<AiSharing>?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        scope.launch {
            val answer = send()
            consent.forget()
            mutableState.update {
                when (answer) {
                    null -> it.copy(busy = false)
                    is Nadi2Result.Success -> it.copy(sharing = answer.value, busy = false)
                    is Nadi2Result.Failure -> it.copy(busy = false, error = answer.error)
                }
            }
        }
    }
}

/** Asks what [consent] waits for, over whatever shows. */
@Composable
fun AiConsentQuestion(consent: AiConsent) {
    DisposableEffect(consent) {
        consent.shown(true)
        onDispose { consent.shown(false) }
    }
    val questions by consent.questions.collectAsState()
    val question = questions.firstOrNull() ?: return
    val asked = question.recipient
    val text = when {
        question.forPage -> Res.string.sharing_ask_page
        asked.use == AiRecipient.VOICE -> Res.string.sharing_ask_voice
        asked.optional -> Res.string.sharing_ask_optional
        asked.use == AiRecipient.MEMORY -> Res.string.sharing_ask_memory
        else -> Res.string.sharing_ask_model
    }
    val body = stringResource(text) + if (question.forPage) "\n\n" + stringResource(Res.string.sharing_ask_page_withdraw) else ""
    Nadi2Dialog({ question.answer(false) }) {
        ConfirmContent(
            stringResource(Res.string.sharing_ask_title, asked.name), body, stringResource(Res.string.sharing_allow),
            { question.answer(true) }, { question.answer(false) }, dismissLabel = stringResource(Res.string.sharing_not_now),
        )
    }
}

@Composable
internal fun AiSharingPage(viewModel: AiSharingViewModel) {
    LaunchedEffect(viewModel) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val browser = LocalUriHandler.current
    var withdrawing by remember { mutableStateOf(false) }
    val sharing = state.sharing
    if (sharing == null) {
        if (state.busy || state.error == null) Spinner() else RetryLine(stringResource(Res.string.sharing_load_failed), viewModel::load)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 28.dp else 20.dp)) {
        state.error?.let { ErrorLine(it.userText()) }
        if (sharing.recipients.isEmpty()) EmptyState(stringResource(Res.string.sharing_none), "", icon = Nadi2Icons.ShieldCheck)
        for ((use, title, about) in listOf(
            Triple(AiRecipient.MODEL, Res.string.sharing_models, Res.string.sharing_about_model),
            Triple(AiRecipient.VOICE, Res.string.settings_voice, Res.string.sharing_about_voice),
            Triple(AiRecipient.MEMORY, Res.string.settings_memory, Res.string.sharing_about_memory),
        )) {
            val group = sharing.recipients.filter { it.use == use }
            if (group.isNotEmpty()) SettingsSection(stringResource(title), footer = stringResource(about)) {
                for (it in group) row(it.name, subtitle = it.detail.ifBlank { null }, trailing = SettingsTrailing.Switch(it.allowed, enabled = !state.busy) { on -> viewModel.set(it, on) })
            }
        }
        val links = sharing.recipients.mapNotNull { r -> r.privacyUrl?.let { r.name to it } }.distinct() + ("Nadi Bot" to (sharing.privacyUrl ?: PRIVACY))
        SettingsSection(stringResource(Res.string.sharing_policies)) {
            for ((name, url) in links) row(name, trailing = SettingsTrailing.Chevron, onClick = { runCatching { browser.openUri(url) } })
        }
        val withdraw = stringResource(Res.string.sharing_withdraw_all)
        val red = Nadi2Theme.colors.destructive
        if (sharing.recipients.isNotEmpty()) SettingsSection(null) { row(withdraw, titleColor = red, onClick = { if (!state.busy) withdrawing = true }) }
    }
    if (withdrawing) ConfirmDialog(
        stringResource(Res.string.sharing_withdraw_title), stringResource(Res.string.sharing_withdraw_body), stringResource(Res.string.sharing_withdraw),
        onConfirm = {
            withdrawing = false
            viewModel.withdraw()
        },
        onDismiss = { withdrawing = false }, destructive = true,
    )
}
