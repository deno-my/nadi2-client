package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_email
import com.nadi2.client.ui.resources.bot_email_copy
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The bot's email address, read each time the profile opens: the bot may have been given one since, in chat. */
class BotEmailViewModel(
    private val repository: BotRepository,
    private val botId: String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableAddress = MutableStateFlow<String?>(null)

    /** Null while it is first read, and for a bot without one. */
    val address: StateFlow<String?> = mutableAddress.asStateFlow()

    fun load() {
        scope.launch { (repository.email(botId) as? Nadi2Result.Success)?.let { mutableAddress.value = it.value } }
    }
}

/** The profile's Email address: the bot's own, with Copy. Nothing shows for a bot without one. */
@Composable
internal fun BotEmailSection(viewModel: BotEmailViewModel) {
    val address by viewModel.address.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.load() }
    val shown = address ?: return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(stringResource(Res.string.bot_email))
        SettingsSection(null) { custom { AddressRow(shown) } }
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

private const val COPIED_MILLIS = 1_500L
