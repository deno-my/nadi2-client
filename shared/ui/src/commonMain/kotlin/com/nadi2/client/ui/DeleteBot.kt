package com.nadi2.client.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_delete_body
import com.nadi2.client.ui.resources.bot_delete_group
import com.nadi2.client.ui.resources.bot_delete_groups
import com.nadi2.client.ui.resources.bot_delete_groups_unknown
import com.nadi2.client.ui.resources.bot_delete_memories
import com.nadi2.client.ui.resources.bot_delete_memories_detail
import com.nadi2.client.ui.resources.bot_delete_title
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * "Delete Writer?", before a bot is deleted, wherever that is asked from. Delete waits until
 * [groupsToo] has named the groups that go with the bot, or failed to. The dialog stays until the
 * server has deleted the bot ([onDeleted], with the ids of the groups that went), and says why if
 * it did not.
 */
@Composable
internal fun DeleteBotDialog(
    name: String,
    groupsToo: suspend () -> Nadi2Result<List<String>>,
    delete: suspend (deleteMemories: Boolean) -> Nadi2Result<Set<String>>,
    onDeleted: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val groups by produceState<Nadi2Result<List<String>>?>(null) { value = groupsToo() }
    var deleteMemories by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<BotMessage?>(null) }
    val dismiss = { if (!busy) onDismiss() }
    Nadi2Dialog(dismiss) {
        ConfirmContent(
            title = stringResource(Res.string.bot_delete_title, name),
            message = stringResource(Res.string.bot_delete_body),
            confirmLabel = stringResource(Res.string.chat_delete),
            onConfirm = {
                busy = true
                error = null
                scope.launch {
                    when (val result = delete(deleteMemories)) {
                        is Nadi2Result.Success -> onDeleted(result.value)
                        is Nadi2Result.Failure -> {
                            error = result.error.botLoadText()
                            busy = false
                        }
                    }
                }
            },
            onDismiss = dismiss,
            destructive = true,
            confirmEnabled = groups != null,
            busy = busy,
            error = error?.text(),
        ) {
            groupWarning(groups)?.let {
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Text(it, color = Nadi2Theme.colors.foreground, style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.body else Nadi2Theme.type.secondary)
            }
            Spacer(Modifier.height(Nadi2Spacing.lg))
            CheckRow(
                stringResource(Res.string.bot_delete_memories),
                deleteMemories,
                { deleteMemories = it },
                detail = stringResource(Res.string.bot_delete_memories_detail),
                enabled = !busy,
            )
        }
    }
}

/** Which groups go too; null when none do, or while that is not known yet. */
@Composable
private fun groupWarning(groups: Nadi2Result<List<String>>?): String? = when (groups) {
    null -> null
    is Nadi2Result.Failure -> stringResource(Res.string.bot_delete_groups_unknown)
    is Nadi2Result.Success -> when (groups.value.size) {
        0 -> null
        1 -> stringResource(Res.string.bot_delete_group, groups.value.single())
        else -> stringResource(Res.string.bot_delete_groups, groups.value.joinToString(", "))
    }
}
