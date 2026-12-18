package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.ui.ProfileSectionLabel
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifacts_bot_files
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The profile's Artifacts: "Files Nadi made" with how many, which opens the list of the bot's
 * files. Nothing shows while the bot has made none, or when the server could not say.
 */
@Composable
fun BotArtifactsSection(api: ArtifactsApi, botId: String, botName: String, onOpen: () -> Unit) {
    // How many files, "60+" past the first page; null until the server answers.
    var count by remember(botId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(api, botId) {
        val read = scope.launch {
            val page = (api.list(botId, madeByBots = false, cursor = null) as? Nadi2Result.Success)?.value
            if (page != null) count = if (page.nextCursor != null) "${page.items.size}+" else page.items.size.toString()
        }
        onPauseOrDispose { read.cancel() }
    }
    val shown = count?.takeIf { it != "0" } ?: return
    val colors = Nadi2Theme.colors
    val title = stringResource(Res.string.artifacts_bot_files, botName)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        ProfileSectionLabel(stringResource(Res.string.rail_artifacts))
        SettingsSection(null) {
            row(
                title,
                icon = Nadi2Icons.Layers,
                trailing = SettingsTrailing.Custom {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(shown, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                    }
                },
                onClick = onOpen,
            )
        }
    }
}
