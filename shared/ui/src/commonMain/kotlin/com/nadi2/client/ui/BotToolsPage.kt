package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nadi2.client.data.bots.BotSettings
import com.nadi2.client.data.bots.BuiltinTools
import com.nadi2.client.data.bots.toolTitle
import com.nadi2.client.data.bots.toolsOff
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_tools
import com.nadi2.client.ui.resources.bot_tools_all_on
import com.nadi2.client.ui.resources.bot_tools_body
import com.nadi2.client.ui.resources.bot_tools_disable
import com.nadi2.client.ui.resources.bot_tools_enable
import com.nadi2.client.ui.resources.bot_tools_off
import com.nadi2.client.ui.resources.bot_tools_search
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The profile's row that opens the bot's tools, with how many are off. */
@Composable
internal fun BotToolsRow(settings: BotSettings, onOpen: () -> Unit) {
    val title = stringResource(Res.string.bot_tools)
    val off = settings.toolsOff.size
    val value = if (off == 0) stringResource(Res.string.bot_tools_all_on) else stringResource(Res.string.bot_tools_off, off)
    SettingsSection(null) { row(title, icon = Nadi2Icons.Wrench, trailing = SettingsTrailing.ValueChevron(value), onClick = onOpen) }
}

/** The tools the bot goes without, each with a way to turn it on again, and a menu to turn another off. */
@Composable
internal fun BotToolsContent(settings: BotSettings, notice: BotMessage?, onTool: (String, Boolean) -> Unit) {
    val off = settings.toolsOff
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        Text(stringResource(Res.string.bot_tools_body), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        if (settings.canEdit) {
            val disable = stringResource(Res.string.bot_tools_disable)
            SelectField(
                disable, listOf(SelectOption("", disable)) + BuiltinTools.filter { it !in off }.map { SelectOption(it, toolTitle(it)) }, "",
                { if (it.isNotEmpty()) onTool(it, false) }, search = stringResource(Res.string.bot_tools_search),
            )
        }
        notice?.let { Text(it.text(), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
        if (off.isNotEmpty()) {
            val titles = off.map { toolTitle(it) }
            val enable = titles.map { stringResource(Res.string.bot_tools_enable, it) }
            SettingsSection(null) {
                off.forEachIndexed { index, name ->
                    row(
                        titles[index],
                        trailing = if (!settings.canEdit) null else SettingsTrailing.Custom {
                            Nadi2IconButton(Nadi2Icons.X, enable[index], { onTool(name, true) }, tint = Nadi2Theme.colors.mutedForeground, square = Nadi2Theme.isDesktop)
                        },
                    )
                }
            }
        }
    }
}
