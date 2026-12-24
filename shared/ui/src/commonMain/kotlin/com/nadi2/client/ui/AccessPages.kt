package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.auth.McpClient
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.access_mcp
import com.nadi2.client.ui.resources.access_mcp_body
import com.nadi2.client.ui.resources.access_mcp_disconnect
import com.nadi2.client.ui.resources.access_mcp_title
import com.nadi2.client.ui.resources.access_mcp_unnamed
import com.nadi2.client.ui.resources.access_site_remove
import com.nadi2.client.ui.resources.access_sites
import com.nadi2.client.ui.resources.account_disconnect
import com.nadi2.client.ui.resources.role_remove
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** What has access to the account, each list shown once there is something in it. [between] the sites and the MCP clients come the keys. */
@Composable
internal fun AccessSections(viewModel: AccessViewModel, between: @Composable () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val remove = stringResource(Res.string.role_remove)
    val disconnect = stringResource(Res.string.account_disconnect)
    if (state.sites.isNotEmpty()) SettingsSection(stringResource(Res.string.access_sites)) {
        for (site in state.sites) row(site, trailing = endButton(remove, { stringResource(Res.string.access_site_remove, site) }, enabled = !state.busy) { viewModel.removeSite(site) })
    }
    between()
    val clients = state.clients.map { it to it.name() }
    if (clients.isNotEmpty()) SettingsSection(stringResource(Res.string.access_mcp)) {
        for ((client, name) in clients) row(name, trailing = endButton(disconnect, { stringResource(Res.string.access_mcp_disconnect, name) }) { viewModel.open(AccessStep.Disconnect(client)) })
    }
    if (state.step == null) state.issue?.let { ErrorLine(it.userText(), Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg)) }
    when (val step = state.step) {
        null -> Unit
        is AccessStep.Disconnect -> Nadi2Dialog(viewModel::close) {
            ConfirmContent(
                stringResource(Res.string.access_mcp_title, step.client.name()), stringResource(Res.string.access_mcp_body), disconnect,
                { viewModel.disconnect(step.client) }, viewModel::close, destructive = true, busy = state.busy, error = state.issue?.userText(),
            )
        }
    }
}

@Composable
private fun McpClient.name(): String = label ?: stringResource(Res.string.access_mcp_unnamed)

/** A row's button, which a screen reader reads with [said], as each row has the same one. */
internal fun endButton(label: String, said: @Composable () -> String, enabled: Boolean = true, onClick: () -> Unit) = SettingsTrailing.Custom {
    val desktop = Nadi2Theme.isDesktop
    val name = said()
    Nadi2Button(
        label, onClick, Modifier.semantics { contentDescription = name }, enabled = enabled,
        variant = if (desktop) ButtonVariant.SECONDARY else ButtonVariant.GHOST, size = ButtonSize.SMALL, ink = if (desktop) null else Nadi2Theme.colors.link,
    )
}
