package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.InstructionVersion
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_history_edited
import com.nadi2.client.ui.resources.bot_history_empty
import com.nadi2.client.ui.resources.bot_history_restore
import com.nadi2.client.ui.resources.bot_history_restored
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** The bot's earlier instructions, newest first: when and why each came, and its words on a press. Restore puts it back and goes to the form. */
@Composable
internal fun InstructionVersions(actions: InstructionsActions, onRestored: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(actions.history.firstOrNull()?.id) }
    val labels = chatTimeLabels()
    SettingsSection(null) {
        for (version in actions.history) custom {
            val shown = open == version.id
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (shown) null else version.id }.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                ) {
                    Column(Modifier.weight(1f)) {
                        val time = Instant.parseOrNull(version.createdAt)
                        Text(
                            time?.let { formatDateSeparator(it, Clock.System.now(), TimeZone.currentSystemDefault(), labels) } ?: version.createdAt,
                            color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body,
                        )
                        if (version.reason.isNotBlank()) Text(version.reasonText(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                    Nadi2Icon(if (shown) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 16.dp, Nadi2Theme.colors.mutedForeground)
                }
                if (shown) Column(Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    SelectionContainer {
                        Text(version.instructions.ifBlank { stringResource(Res.string.bot_history_empty) }, color = if (version.instructions.isBlank()) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
                    }
                    actions.onRestore?.let { restore ->
                        Nadi2Button(stringResource(Res.string.bot_history_restore), {
                            restore(version)
                            onRestored()
                        }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
                    }
                }
            }
        }
    }
}

/** Why the instructions were changed: the server's own words for a person's change, or what a bot wrote. */
@Composable
private fun InstructionVersion.reasonText(): String = when (reason) {
    "Manual edit" -> stringResource(Res.string.bot_history_edited)
    "Restore" -> stringResource(Res.string.bot_history_restored)
    else -> reason
}
