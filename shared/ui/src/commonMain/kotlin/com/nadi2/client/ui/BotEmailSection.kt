package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotEmail
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.EmailNameProblem
import com.nadi2.client.data.bots.emailNameProblem
import com.nadi2.client.data.bots.suggestedEmailName
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_email
import com.nadi2.client.ui.resources.bot_email_characters
import com.nadi2.client.ui.resources.bot_email_claim
import com.nadi2.client.ui.resources.bot_email_copy
import com.nadi2.client.ui.resources.bot_email_length
import com.nadi2.client.ui.resources.bot_email_taken
import com.nadi2.client.ui.resources.bot_email_unverified
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

data class BotEmailState(
    /** Null while it is read, and where the bot has no address to show or claim. */
    val email: BotEmail? = null,
    val claiming: Boolean = false,
    /** Why the name could not be claimed. */
    val problem: BotMessage? = null,
)

/** The bot's email address: read, or claimed for good with the name in [name]. */
class BotEmailViewModel(
    private val repository: BotRepository,
    private val botId: String,
    botName: String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BotEmailState())

    val state: StateFlow<BotEmailState> = mutableState.asStateFlow()

    val name = TextFieldState(suggestedEmailName(botName))

    fun load() {
        scope.launch { (repository.email(botId) as? Nadi2Result.Success)?.let { read -> mutableState.update { it.copy(email = read.value) } } }
    }

    /** What was wrong goes away as the person types another name. */
    fun typing() = mutableState.update { it.copy(problem = null) }

    fun claim() {
        val now = state.value
        if (now.claiming || now.email?.canClaim != true || name.text.isBlank()) return
        val typed = name.text.toString()
        emailNameProblem(typed)?.let { problem -> return mutableState.update { it.copy(problem = BotMessage.Known(problem.text)) } }
        mutableState.update { it.copy(claiming = true, problem = null) }
        scope.launch {
            when (val claimed = repository.claimEmail(botId, typed)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(claiming = false, email = it.email?.copy(address = claimed.value)) }
                is Nadi2Result.Failure -> mutableState.update { it.copy(claiming = false, problem = claimed.error.botWriteText()) }
            }
        }
    }

    private val EmailNameProblem.text
        get() = when (this) {
            EmailNameProblem.LENGTH -> Res.string.bot_email_length
            EmailNameProblem.TAKEN -> Res.string.bot_email_taken
            EmailNameProblem.CHARACTERS -> Res.string.bot_email_characters
        }
}

/** The profile's Email address: the bot's own with Copy, or a name to claim. Nothing shows for a bot that can have none. */
@Composable
internal fun BotEmailSection(viewModel: BotEmailViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(viewModel) { snapshotFlow { viewModel.name.text }.drop(1).collect { viewModel.typing() } }
    val email = state.email ?: return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(stringResource(Res.string.bot_email))
        SettingsSection(null) {
            custom {
                val address = email.address
                if (address != null) AddressRow(address) else ClaimRow(viewModel, state, email)
            }
        }
    }
}

@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
private fun AddressRow(address: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(address) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MILLIS)
            copied = false
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.sm, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) { Text(address, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary.copy(fontFamily = FontFamily.Monospace)) }
        Nadi2IconButton(
            if (copied) Nadi2Icons.Check else Nadi2Icons.Copy, stringResource(if (copied) Res.string.chat_copied else Res.string.bot_email_copy, address),
            {
                clipboard.setText(AnnotatedString(address))
                copied = true
            },
            tint = Nadi2Theme.colors.mutedForeground, iconSize = 17.dp, square = true,
        )
    }
}

@Composable
private fun ClaimRow(viewModel: BotEmailViewModel, state: BotEmailState, email: BotEmail) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val mono = type.secondary.copy(fontFamily = FontFamily.Monospace)
    Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        val shape = RoundedCornerShape(if (Nadi2Theme.isDesktop) Nadi2Theme.dimens.controlRadius else Nadi2Radius.card)
        Row(
            // On a phone the card is already the colour a field is filled with.
            Modifier.fillMaxWidth().clip(shape).then(if (Nadi2Theme.isDesktop) Modifier.hairline(colors.input, shape) else Modifier.background(colors.background)).padding(Nadi2Theme.dimens.fieldPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainTextField(
                viewModel.name, "", mono, Modifier.weight(1f).alpha(if (email.canClaim) 1f else 0.6f), enabled = email.canClaim && !state.claiming,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
                label = stringResource(Res.string.bot_email), onKeyboardAction = { viewModel.claim() },
            )
            Text("@${email.domain}", color = colors.mutedForeground, style = mono, maxLines = 1)
        }
        if (!email.canClaim) Text(stringResource(Res.string.bot_email_unverified), color = colors.mutedForeground, style = type.caption)
        else state.problem?.let { Text(it.text(), color = colors.destructive, style = type.caption) }
        Nadi2Button(
            stringResource(Res.string.bot_email_claim), viewModel::claim, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY,
            enabled = email.canClaim && viewModel.name.text.isNotBlank(), busy = state.claiming,
        )
    }
}

private const val COPIED_MILLIS = 1_500L
