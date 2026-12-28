package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotSettings
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.voice.VoiceOption
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsSectionScope
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_chats
import com.nadi2.client.ui.resources.bot_chats_make_private
import com.nadi2.client.ui.resources.bot_chats_make_shared
import com.nadi2.client.ui.resources.bot_chats_private
import com.nadi2.client.ui.resources.bot_chats_private_body
import com.nadi2.client.ui.resources.bot_chats_private_title
import com.nadi2.client.ui.resources.bot_chats_shared
import com.nadi2.client.ui.resources.bot_chats_shared_body
import com.nadi2.client.ui.resources.bot_chats_shared_title
import com.nadi2.client.ui.resources.bot_meetings
import com.nadi2.client.ui.resources.bot_meetings_external
import com.nadi2.client.ui.resources.bot_meetings_footer
import com.nadi2.client.ui.resources.bot_meetings_internal
import com.nadi2.client.ui.resources.bot_notifications
import com.nadi2.client.ui.resources.bot_switch_check_ins
import com.nadi2.client.ui.resources.bot_switch_cross_space
import com.nadi2.client.ui.resources.bot_switch_other_bots
import com.nadi2.client.ui.resources.bot_switch_read_aloud
import com.nadi2.client.ui.resources.bot_switch_short_texts
import com.nadi2.client.ui.resources.bot_switch_team_computer
import com.nadi2.client.ui.resources.botpc_own_confirm
import com.nadi2.client.ui.resources.botpc_own_give
import com.nadi2.client.ui.resources.botpc_own_on
import com.nadi2.client.ui.resources.botpc_own_text
import com.nadi2.client.ui.resources.botpc_own_title
import com.nadi2.client.ui.resources.botpc_own_use_team
import com.nadi2.client.ui.resources.botpc_section
import com.nadi2.client.ui.resources.botpc_team_confirm
import com.nadi2.client.ui.resources.botpc_team_text
import com.nadi2.client.ui.resources.botpc_team_title
import com.nadi2.client.ui.resources.permissions_my_computer
import com.nadi2.client.ui.resources.permissions_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the switches of a bot's profile do. */
class BotSwitchActions(
    /** The server saves the newer switches for an app. */
    val recent: Boolean = false,
    /** The bot is in a space with others, or that is not known; only then can its chats be made private. */
    val sharedSpace: Boolean = true,
    val onSwitch: (BotSwitch, Boolean) -> Unit = { _, _ -> },
    val onPrivateChats: (Boolean) -> Unit = {},
    /** The voices to choose from; none on a server that keeps a bot's voice from an app. */
    val voices: List<VoiceOption> = emptyList(),
    val onVoice: (String?) -> Unit = {},
    /** Lets the bot work on the person's own computers, or no longer. */
    val onOwnersComputer: (Boolean) -> Unit = {},
)

/**
 * The bot's switches under its other sections: its notifications, how it works and answers, what it
 * may do by itself, and whether it may speak in meetings. A switch the server does not know is left out, and one the
 * person may not change is shown but cannot be pressed.
 */
@Composable
internal fun BotSwitches(profile: BotProfile, actions: BotSwitchActions, onNotifications: (Boolean) -> Unit) {
    val settings = profile.settings
    // Offered only while it is off, and then it stays to undo the change.
    var crossSpace by rememberSaveable(profile.id) { mutableStateOf(false) }
    if (settings.crossSpaceCommunication == false) crossSpace = true
    var asking by remember(profile.id) { mutableStateOf<Boolean?>(null) }
    var movingTo by remember(profile.id) { mutableStateOf<Boolean?>(null) }
    val ownComputer = settings.isOn(BotSwitch.OWN_COMPUTER).takeIf { actions.recent }
    val rows = BotSwitchRow.entries.filter { it.offered(settings, actions.recent) && (it != BotSwitchRow.CROSS_SPACE || crossSpace) }
    val (permissions, others) = rows.partition { it.permission }
    val titles = rows.associateWith { stringResource(it.title) }
    val usesMine = settings.usesOwnersComputer.takeIf { actions.recent }
    val myComputer = stringResource(Res.string.permissions_my_computer)
    fun SettingsSectionScope.switches(shown: List<BotSwitchRow>) = shown.forEach { entry ->
        row(
            titles.getValue(entry), icon = entry.icon,
            trailing = SettingsTrailing.Switch(settings.isOn(entry.switch) == true, enabled = settings.canEdit) { actions.onSwitch(entry.switch, it) },
        )
    }
    val computer = stringResource(Res.string.botpc_section)
    val computerDetail = stringResource(if (ownComputer == true) Res.string.botpc_own_on else Res.string.bot_switch_team_computer)
    val computerChange = stringResource(if (ownComputer == true) Res.string.botpc_own_use_team else Res.string.botpc_own_give)
    val notifications = stringResource(Res.string.bot_notifications)
    val chats = stringResource(Res.string.bot_chats)
    val chatsDetail = stringResource(if (settings.privateChats) Res.string.bot_chats_private else Res.string.bot_chats_shared)
    val chatsChange = stringResource(if (settings.privateChats) Res.string.bot_chats_make_shared else Res.string.bot_chats_make_private)
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        SettingsSection(null) {
            row(notifications, icon = Nadi2Icons.Bell, trailing = SettingsTrailing.Switch(profile.notifyOnFinish, onNotifications))
            switches(others)
            // A bot that only some people can reach always has a computer of its own.
            if (ownComputer != null) row(
                computer, icon = Nadi2Icons.Monitor, subtitle = computerDetail,
                trailing = if (settings.canEdit && settings.access != "selected") SettingsTrailing.Button(computerChange) { movingTo = !ownComputer } else null,
            )
            if (settings.privateChats || settings.canChangeConversationMode && actions.sharedSpace) row(
                chats, icon = Nadi2Icons.Users, subtitle = chatsDetail,
                trailing = if (settings.canChangeConversationMode) SettingsTrailing.Button(chatsChange) { asking = !settings.privateChats } else null,
            )
        }
        if (usesMine != null || permissions.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            ProfileSectionLabel(stringResource(Res.string.permissions_title))
            SettingsSection(null) {
                if (usesMine != null) row(myComputer, icon = Nadi2Icons.Laptop, trailing = SettingsTrailing.Switch(usesMine, enabled = settings.canEdit, actions.onOwnersComputer))
                switches(permissions)
            }
        }
        if (settings.autoSpeak != null) BotVoicePicker(settings.voiceId, actions.voices, settings.canEdit, actions.onVoice)
        if (actions.recent && settings.meetingVoiceAvailable == true) {
            val inside = stringResource(Res.string.bot_meetings_internal)
            val outside = stringResource(Res.string.bot_meetings_external)
            Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                ProfileSectionLabel(stringResource(Res.string.bot_meetings))
                SettingsSection(null, footer = stringResource(Res.string.bot_meetings_footer)) {
                    for ((title, switch) in listOf(inside to BotSwitch.INTERNAL_MEETINGS, outside to BotSwitch.EXTERNAL_MEETINGS)) {
                        row(title, trailing = SettingsTrailing.Switch(settings.isOn(switch) == true, enabled = settings.canEdit) { actions.onSwitch(switch, it) })
                    }
                }
            }
        }
    }
    movingTo?.let { own ->
        MoveComputerQuestion(profile.name, own, onConfirm = {
            movingTo = null
            actions.onSwitch(BotSwitch.OWN_COMPUTER, own)
        }, onDismiss = { movingTo = null })
    }
    asking?.let { private ->
        ConfirmDialog(
            title = stringResource(if (private) Res.string.bot_chats_private_title else Res.string.bot_chats_shared_title),
            message = stringResource(if (private) Res.string.bot_chats_private_body else Res.string.bot_chats_shared_body),
            confirmLabel = chatsChange,
            onConfirm = {
                asking = null
                actions.onPrivateChats(private)
            },
            onDismiss = { asking = null },
        )
    }
}

/** Asks before the bot called [name] gets a computer of its [own], or goes to the one its space shares. */
@Composable
internal fun MoveComputerQuestion(name: String, own: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    title = stringResource(if (own) Res.string.botpc_own_title else Res.string.botpc_team_title, name),
    message = stringResource(if (own) Res.string.botpc_own_text else Res.string.botpc_team_text, name),
    confirmLabel = stringResource(if (own) Res.string.botpc_own_confirm else Res.string.botpc_team_confirm),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

/** The switches in order. One that lets the bot act by itself is a [permission]. */
private enum class BotSwitchRow(val switch: BotSwitch, val title: StringResource, val icon: ImageVector, val permission: Boolean = false) {
    CHECK_INS(BotSwitch.CHECK_INS, Res.string.bot_switch_check_ins, Nadi2Icons.CalendarDays, permission = true),
    SHORT_TEXTS(BotSwitch.SHORT_TEXTS, Res.string.bot_switch_short_texts, Nadi2Icons.MessageSquare),
    READ_ALOUD(BotSwitch.READ_ALOUD, Res.string.bot_switch_read_aloud, Nadi2Icons.Volume),
    CROSS_SPACE(BotSwitch.CROSS_SPACE, Res.string.bot_switch_cross_space, Nadi2Icons.ArrowLeftRight, permission = true),
    OTHER_BOTS(BotSwitch.OTHER_BOTS, Res.string.bot_switch_other_bots, Nadi2Icons.Bot, permission = true),
    ;

    fun offered(settings: BotSettings, recent: Boolean): Boolean = settings.isOn(switch) != null && (recent || !switch.recent)
}
