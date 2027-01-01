package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_apps_all_note
import com.nadi2.client.ui.resources.bot_apps_connect_another
import com.nadi2.client.ui.resources.bot_apps_none
import com.nadi2.client.ui.resources.bot_apps_on_for_all
import com.nadi2.client.ui.resources.bot_apps_row
import com.nadi2.client.ui.resources.bot_apps_section
import com.nadi2.client.ui.resources.bot_apps_text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The accounts a bot can use: connected app accounts and custom servers that are on for it. */
fun AppsState.usableBy(botId: String): List<AppAccount> = accounts.filter { it.usableBy(botId) }

/**
 * The profile's Apps: "Apps Nadi can use" with how many, which opens the bot's apps. It shows at
 * 0 too, as that is where the first one is connected.
 */
@Composable
fun BotAppsSection(model: AppsViewModel, botId: String, botName: String, label: @Composable (String) -> Unit, onOpen: () -> Unit) {
    ReadsAppsOnOpen(model)
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val count = state.usableBy(botId).size
    val title = stringResource(Res.string.bot_apps_row, botName)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        label(stringResource(Res.string.bot_apps_section))
        SettingsSection(null) {
            row(
                title,
                icon = Nadi2Icons.Blocks,
                trailing = SettingsTrailing.Custom {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.accountsRead) Text("$count", color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                    }
                },
                onClick = onOpen,
            )
        }
    }
}

/**
 * A bot's apps: a switch per connected account, its warning when it needs the person, and
 * "Connect another app". Turning off an account that is on for all bots keeps it for the others.
 */
@Composable
fun BotAppsContent(model: AppsViewModel, botId: String, botName: String, bots: List<ChatRow>, onConnectAnother: () -> Unit) {
    ReadsAppsOnOpen(model)
    val colors = Nadi2Theme.colors
    val state by model.state.collectAsState()
    val everyBot = bots.map { it.id }.ifEmpty { listOf(botId) }
    val onForAll = stringResource(Res.string.bot_apps_on_for_all)
    // Each app's accounts together by name, then the custom servers.
    val accounts = state.accounts.sortedWith(
        compareBy<AppAccount> { state.app(it.appId) == null }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { state.app(it.appId)?.name ?: it.name }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
    )
    val connectAnother = stringResource(Res.string.bot_apps_connect_another)
    Column {
        Text(stringResource(Res.string.bot_apps_text, botName), Modifier.padding(start = if (Nadi2Theme.isDesktop) 0.dp else 4.dp, bottom = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        if (accounts.isEmpty() && state.accountsRead) {
            Text(stringResource(Res.string.bot_apps_none, botName), Modifier.padding(bottom = Nadi2Spacing.md), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        if (accounts.isNotEmpty()) {
            SettingsSection(null, footer = stringResource(Res.string.bot_apps_all_note)) {
                accounts.forEach { account ->
                    val app = state.app(account.appId)
                    val name = app?.name ?: account.name
                    custom {
                        Row(
                            Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                        ) {
                            AppLogo(name, app?.logo, if (Nadi2Theme.isDesktop) 28.dp else 34.dp, appId = app?.id, custom = app == null)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    buildAnnotatedString {
                                        append(name)
                                        if (app != null && !account.name.equals(name, ignoreCase = true)) withStyle(SpanStyle(color = colors.mutedForeground)) { append(" ${account.name}") }
                                    },
                                    color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1,
                                )
                                when {
                                    account.needsYou -> AccountStatusLine(account.status, null)
                                    account.allBots -> Text(onForAll, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                                }
                            }
                            com.nadi2.client.ui.components.Nadi2Switch(account.usableBy(botId), { on -> model.setForBot(account, botId, on, everyBot) }, enabled = !account.organization)
                        }
                    }
                }
            }
            Spacer(Modifier.height(Nadi2Spacing.lg))
        }
        if (Nadi2Theme.isDesktop) {
            Nadi2Button(connectAnother, onClick = onConnectAnother, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Plus)
        } else {
            SettingsSection(null) {
                row(connectAnother, icon = Nadi2Icons.Plus, titleColor = colors.link, iconTint = colors.link, onClick = onConnectAnother)
            }
        }
    }
}
