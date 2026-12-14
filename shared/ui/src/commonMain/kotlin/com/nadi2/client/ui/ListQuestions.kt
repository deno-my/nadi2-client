package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_clear_body
import com.nadi2.client.ui.resources.home_clear_confirm
import com.nadi2.client.ui.resources.home_clear_title
import com.nadi2.client.ui.resources.home_create
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_delete_body
import com.nadi2.client.ui.resources.home_delete_section_body
import com.nadi2.client.ui.resources.home_delete_section_title
import com.nadi2.client.ui.resources.home_delete_title
import com.nadi2.client.ui.resources.home_new_section
import com.nadi2.client.ui.resources.home_new_section_body
import com.nadi2.client.ui.resources.home_new_space
import com.nadi2.client.ui.resources.home_new_space_body
import com.nadi2.client.ui.resources.home_rename
import com.nadi2.client.ui.resources.home_rename_section
import com.nadi2.client.ui.resources.home_section_name
import com.nadi2.client.ui.resources.home_space_name
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What the chat list asks before it acts. */
internal sealed interface ListQuestion {
    data class Archive(val row: ChatRow) : ListQuestion
    data class Delete(val row: ChatRow) : ListQuestion
    data class Clear(val row: ChatRow) : ListQuestion
    data class NewSection(val row: ChatRow) : ListQuestion
    data class RenameSection(val section: ChatSection) : ListQuestion
    data class DeleteSection(val section: ChatSection) : ListQuestion
    data object NewSpace : ListQuestion
}

/**
 * The dialog of a [ListQuestion]. A yes closes it at once and shows in the list, through [change],
 * which says when it failed. A name stays in its field until the server has taken it.
 */
@Composable
internal fun ListQuestionDialog(
    question: ListQuestion,
    store: ChatListStore,
    spaceId: String?,
    change: (suspend () -> Nadi2Result<Unit>) -> Unit,
    onDone: () -> Unit,
    onArchived: (ChatRow) -> Unit,
    onCleared: (ChatRow) -> Unit,
    onSpaceMade: (String) -> Unit,
) {
    fun confirmed(send: suspend () -> Nadi2Result<Unit>, then: () -> Unit = {}) {
        onDone()
        change { send().also { if (it is Nadi2Result.Success) then() } }
    }
    when (question) {
        is ListQuestion.Archive -> ArchiveConfirm(question.row.name, { confirmed({ store.archive(question.row) }) { onArchived(question.row) } }, onDone)
        is ListQuestion.Delete -> ConfirmDialog(
            stringResource(Res.string.home_delete_title, question.row.name),
            stringResource(Res.string.home_delete_body, question.row.name),
            stringResource(Res.string.home_delete),
            { confirmed({ store.delete(question.row) }) { onArchived(question.row) } }, onDone, destructive = true,
        )
        is ListQuestion.Clear -> ConfirmDialog(
            stringResource(Res.string.home_clear_title, question.row.name),
            stringResource(Res.string.home_clear_body, question.row.name),
            stringResource(Res.string.home_clear_confirm),
            { confirmed({ store.clear(question.row) }) { onCleared(question.row) } }, onDone, destructive = true,
        )
        is ListQuestion.DeleteSection -> ConfirmDialog(
            stringResource(Res.string.home_delete_section_title, question.section.name),
            stringResource(Res.string.home_delete_section_body),
            stringResource(Res.string.home_delete),
            { confirmed({ store.removeSection(spaceId, question.section.id) }) }, onDone, destructive = true,
        )
        is ListQuestion.NewSection -> NameQuestion(
            stringResource(Res.string.home_new_section), stringResource(Res.string.home_section_name), stringResource(Res.string.home_create), onDone,
            message = stringResource(Res.string.home_new_section_body, question.row.name),
        ) { store.createSection(spaceId, it, question.row) }
        is ListQuestion.RenameSection -> NameQuestion(
            stringResource(Res.string.home_rename_section), stringResource(Res.string.home_section_name), stringResource(Res.string.home_rename), onDone,
            initial = question.section.name,
        ) { store.renameSection(spaceId, question.section.id, it) }
        ListQuestion.NewSpace -> NameQuestion(
            stringResource(Res.string.home_new_space), stringResource(Res.string.home_space_name), stringResource(Res.string.home_create), onDone,
            message = stringResource(Res.string.home_new_space_body),
        ) { name -> store.createSpace(name).also { if (it is Nadi2Result.Success && it.value.isNotEmpty()) onSpaceMade(it.value) } }
    }
}

@Composable
private fun NameQuestion(
    title: String,
    label: String,
    confirmLabel: String,
    onDone: () -> Unit,
    message: String? = null,
    initial: String = "",
    send: suspend (String) -> Nadi2Result<*>,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<Nadi2Result.Failure?>(null) }
    NameDialog(
        title, label, confirmLabel,
        onConfirm = { name ->
            busy = true
            scope.launch {
                failed = send(name) as? Nadi2Result.Failure
                busy = false
                if (failed == null) onDone()
            }
        },
        onDismiss = onDone, message = message, initial = initial, busy = busy, error = failed?.error?.userText(),
    )
}
