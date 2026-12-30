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
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.group_clear_body
import com.nadi2.client.ui.resources.group_clear_body_shared
import com.nadi2.client.ui.resources.group_clear_title
import com.nadi2.client.ui.resources.home_clear_body
import com.nadi2.client.ui.resources.home_clear_confirm
import com.nadi2.client.ui.resources.home_clear_title
import com.nadi2.client.ui.resources.home_create
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.home_delete_section_body
import com.nadi2.client.ui.resources.home_delete_section_title
import com.nadi2.client.ui.resources.home_new_section
import com.nadi2.client.ui.resources.home_new_section_body
import com.nadi2.client.ui.resources.home_rename
import com.nadi2.client.ui.resources.home_rename_section
import com.nadi2.client.ui.resources.home_section_name
import com.nadi2.client.ui.spaces.NewSpaceQuestion
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What the chat list asks before it acts. */
internal sealed interface ListQuestion {
    data class Archive(val row: ChatRow) : ListQuestion
    data class Clear(val row: ChatRow) : ListQuestion
    /** [row] goes in the new section; null for an empty one. */
    data class NewSection(val row: ChatRow?) : ListQuestion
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
        is ListQuestion.Clear -> ConfirmDialog(
            stringResource(if (question.row.kind == ChatRow.Kind.GROUP) Res.string.group_clear_title else Res.string.home_clear_title, question.row.name),
            when {
                question.row.kind == ChatRow.Kind.BOT -> stringResource(Res.string.home_clear_body, question.row.name)
                store.state.value.list.spaces.firstOrNull { it.spaceId == question.row.spaceId }?.shared == false -> stringResource(Res.string.group_clear_body)
                else -> stringResource(Res.string.group_clear_body_shared)
            },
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
            message = question.row?.let { stringResource(Res.string.home_new_section_body, it.name) },
        ) { store.createSection(spaceId, it, question.row) }
        is ListQuestion.RenameSection -> NameQuestion(
            stringResource(Res.string.home_rename_section), stringResource(Res.string.home_section_name), stringResource(Res.string.home_rename), onDone,
            initial = question.section.name,
        ) { store.renameSection(spaceId, question.section.id, it) }
        ListQuestion.NewSpace -> NewSpaceQuestion(store, spaceId, onDone, onSpaceMade)
    }
}

/** Asks for a name and sends it, which keeps the question open until the server has taken it. */
@Composable
internal fun NameQuestion(
    title: String,
    label: String,
    confirmLabel: String,
    onDone: () -> Unit,
    message: String? = null,
    initial: String = "",
    onSent: () -> Unit = onDone,
    send: suspend (String) -> Nadi2Result<*>,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<Nadi2Result.Failure?>(null) }
    NameDialog(
        title, label, confirmLabel,
        onConfirm = { name ->
            busy = true
            scope.launch {
                failed = send(name) as? Nadi2Result.Failure
                busy = false
                if (failed != null) return@launch
                // Something new was made; a new name for it is not.
                if (initial.isEmpty()) haptics.perform(HapticMoment.SUCCESS)
                onSent()
            }
        },
        onDismiss = onDone, message = message, initial = initial, busy = busy, error = failed?.error?.userText(),
    )
}
