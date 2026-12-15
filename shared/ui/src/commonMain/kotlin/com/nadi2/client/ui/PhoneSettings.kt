package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_spaces
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_activity_log
import com.nadi2.client.ui.resources.settings_approvals
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.resources.settings_computers
import com.nadi2.client.ui.resources.settings_general
import com.nadi2.client.ui.resources.settings_memory
import com.nadi2.client.ui.resources.settings_model
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.settings_voice
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A row of the phone's Settings list. It opens [page], or the Coming soon page where there is none yet. */
enum class PhoneSettingsRow(val title: StringResource, val icon: ImageVector, val page: SettingsPage? = null) {
    GENERAL(Res.string.settings_general, Nadi2Icons.Settings, SettingsPage.GENERAL),
    MODEL(Res.string.settings_model, Nadi2Icons.Cpu, SettingsPage.MODELS),
    APPROVALS(Res.string.settings_approvals, Nadi2Icons.ShieldCheck),
    VAULT(Res.string.settings_vault, Nadi2Icons.KeyRound),
    SPACES(Res.string.home_spaces, Nadi2Icons.LayoutGrid),
    MEMORY(Res.string.settings_memory, Nadi2Icons.Brain),
    VOICE(Res.string.settings_voice, Nadi2Icons.Volume),
    COMPUTERS(Res.string.settings_computers, Nadi2Icons.Monitor),
    USAGE(Res.string.rail_usage, Nadi2Icons.Gauge),
    BILLING(Res.string.settings_billing, Nadi2Icons.CreditCard),
    ACTIVITY_LOG(Res.string.settings_activity_log, Nadi2Icons.FileText),
}

/** The phone's Settings list: its two groups, in order. */
val PhoneSettingsGroups: List<List<PhoneSettingsRow>> =
    PhoneSettingsRow.entries.partition { it < PhoneSettingsRow.USAGE }.toList()

/** The rows of the phone's Settings page. */
@Composable
internal fun PhoneSettingsList(onOpen: (PhoneSettingsRow) -> Unit) {
    PhoneSettingsGroups.forEach { group ->
        val titles = group.map { stringResource(it.title) }
        SettingsSection(null) {
            group.forEachIndexed { i, entry -> row(titles[i], icon = entry.icon, trailing = SettingsTrailing.Chevron, onClick = { onOpen(entry) }) }
        }
    }
}
