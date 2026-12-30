package com.nadi2.client.ui.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.GroupLimits
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.FormError
import com.nadi2.client.ui.FormLabel
import com.nadi2.client.ui.SheetAction
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_busy
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.group_name
import com.nadi2.client.ui.resources.group_new
import com.nadi2.client.ui.resources.group_new_footer
import com.nadi2.client.ui.resources.group_new_shared
import com.nadi2.client.ui.resources.group_new_too_few
import com.nadi2.client.ui.resources.home_create
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * New group chat, in [space]: a name, which can stay empty, and 2 to 10 of its bots. What was typed
 * and picked stays until the server has made the group, which [onCreated] opens.
 */
@Composable
internal fun NewGroupFlow(store: ChatListStore, space: ChatSpace, onDismiss: () -> Unit, onCreated: (ChatRow) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    val name = rememberTextFieldState()
    val picks = remember { GroupPicks() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<BotMessage?>(null) }
    val bots = rememberInPlace(space.rows.filter { it.kind == ChatRow.Kind.BOT })
    val picked = picks.of(bots)
    LaunchedEffect(space.spaceId) { store.readBots(space.spaceId) }
    val ownName = GroupLimits.nameOf(picked.map { it.name })
    GroupFormHost(
        title = stringResource(Res.string.group_new),
        confirmLabel = stringResource(Res.string.home_create),
        canConfirm = !busy && picked.size in GroupLimits.MIN_BOTS..GroupLimits.MAX_BOTS,
        busy = busy,
        error = error,
        onConfirm = {
            busy = true
            error = null
            scope.launch {
                when (val result = store.createGroup(space.spaceId, name.text.toString().trim().ifEmpty { ownName }, picked.map { it.id })) {
                    is Nadi2Result.Success -> {
                        haptics.perform(HapticMoment.SUCCESS)
                        onCreated(result.value)
                    }
                    is Nadi2Result.Failure -> error = result.error.groupBotsText()
                }
                busy = false
            }
        },
        onDismiss = onDismiss,
    ) {
        GroupAvatar(picked.map { it.member }, if (Nadi2Theme.isDesktop) 64.dp else 76.dp, Modifier.align(Alignment.CenterHorizontally).padding(top = if (Nadi2Theme.isDesktop) Nadi2Spacing.md else Nadi2Spacing.lg))
        FormLabel(stringResource(Res.string.group_name))
        // Empty, it shows the name the group would get.
        Nadi2TextField(name, ownName.ifEmpty { stringResource(Res.string.group_name) }, enabled = !busy, inputTransformation = InputTransformation.maxLength(GroupLimits.MAX_NAME), label = stringResource(Res.string.group_name))
        // Above the bots, so that a long list does not hide it, and not only when the Space is known to
        // be shared: nobody should be surprised by who reads along.
        if (space.shared != false) GroupFooter(stringResource(Res.string.group_new_shared, space.title))
        GroupBotsLabel(picked.size)
        if (bots.isNotEmpty()) GroupBotChoices(bots, picked, room = picked.size < GroupLimits.MAX_BOTS, enabled = !busy) { picks.toggle(it.id) }
        GroupFooter(if (bots.count { !it.restricted } < GroupLimits.MIN_BOTS) stringResource(Res.string.group_new_too_few) else stringResource(Res.string.group_new_footer))
    }
}

/** A small line under a part of the form that explains it. */
@Composable
internal fun GroupFooter(text: String) {
    val inset = if (Nadi2Theme.isDesktop) 0.dp else 14.dp
    Text(text, Modifier.padding(start = inset, end = inset, top = Nadi2Spacing.sm), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

/** A form about a group: a dialog on a computer and a sheet on a phone, as New bot is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupFormHost(
    title: String,
    confirmLabel: String,
    canConfirm: Boolean,
    busy: Boolean,
    error: BotMessage?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Nadi2Theme.colors
    if (Nadi2Theme.isDesktop) Nadi2Dialog(onDismiss) {
        DialogSurface(Modifier.padding(vertical = Nadi2Spacing.lg), width = 484.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
                CloseButton(onDismiss)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            // Outside the scroll, so it is read next to the buttons.
            FormError(error)
            HorizontalDivider(Modifier.padding(top = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg), thickness = Nadi2Layout.hairline, color = colors.border)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
                Nadi2Button(stringResource(Res.string.common_cancel), onDismiss, variant = ButtonVariant.SECONDARY)
                Nadi2Button(if (busy) stringResource(Res.string.bot_busy, confirmLabel) else confirmLabel, onConfirm, enabled = canConfirm)
            }
        }
    } else Nadi2BottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            SheetHeader(title, onDismiss) { SheetAction(confirmLabel, canConfirm, onConfirm) }
            Box(Modifier.padding(horizontal = 20.dp)) { FormError(error) }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = Nadi2Spacing.xl), content = content)
        }
    }
}
