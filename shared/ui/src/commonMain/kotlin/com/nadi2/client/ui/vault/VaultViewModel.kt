package com.nadi2.client.ui.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import com.nadi2.client.api.UploadBody
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.vault.BotAddress
import com.nadi2.client.data.vault.ImportFileProblem
import com.nadi2.client.data.vault.ImportPlan
import com.nadi2.client.data.vault.ImportResult
import com.nadi2.client.data.vault.VaultApi
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.vault.VaultDrop
import com.nadi2.client.data.vault.VaultImport
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultSecret
import com.nadi2.client.data.vault.VaultUse
import com.nadi2.client.data.vault.droppedBy
import com.nadi2.client.data.vault.importAll
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.botLoadText
import com.nadi2.client.ui.botWriteText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The review of an export: why its file cannot be used, or the [plan] and what became of it. */
class VaultImportReview(val problem: ImportFileProblem? = null, val plan: ImportPlan? = null, val result: ImportResult? = null)

data class VaultState(
    /** Null until they are read. */
    val items: List<VaultItem>? = null,
    val loadError: BotMessage? = null,
    val addresses: List<BotAddress> = emptyList(),
    /** Null until they are read, or when they cannot be. */
    val bots: List<VaultBot>? = null,
    val filter: VaultKind? = null,
    /** Choosing what to add. */
    val adding: Boolean = false,
    /** The name of the item that is open. */
    val opened: String? = null,
    /** What the open item protects, for the moment it is shown. */
    val secret: VaultSecret? = null,
    /** What an older server left out of the last save. */
    val drops: List<VaultDrop> = emptyList(),
    val removing: Boolean = false,
    val uses: List<VaultUse> = emptyList(),
    val usesError: BotMessage? = null,
    val usesOpen: Boolean = false,
    val editor: VaultEditor? = null,
    val import: VaultImportReview? = null,
    val busy: Boolean = false,
    val problem: BotMessage? = null,
) {
    val item: VaultItem? get() = items?.firstOrNull { it.name == opened }

    /** How many there are of each kind, in the order of the kinds. */
    val counts: Map<VaultKind, Int> get() = VaultKind.entries.associateWith { kind -> items.orEmpty().count { it.auth?.kind == kind } }.filterValues { it > 0 }

    /** The filter, unless nothing of its kind is left. */
    val shownKind: VaultKind? get() = filter?.takeIf { it in counts }

    val searches: Boolean get() = items.orEmpty().size >= SEARCH_FROM

    private companion object {
        /** A list shorter than this needs no search. */
        const val SEARCH_FROM = 8
    }
}

/**
 * Settings, Vault: the logins, cards, contacts and keys of the account that its bots can use. A
 * protected value is asked for only when the person shows or edits it, once the server knows who is
 * there ([identity]), and is gone after [SHOWN_MS], with the item, or with the section.
 */
class VaultViewModel(
    private val api: VaultApi,
    identity: (CoroutineScope) -> AccountDataViewModel,
    /** Reads a file away from the screen. */
    private val reading: CoroutineDispatcher = Dispatchers.Default,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    /** Asks who is there, and holds what waits for the answer. */
    val identity: AccountDataViewModel = identity(scope)
    val search = TextFieldState()

    private val mutableState = MutableStateFlow(VaultState())

    val state: StateFlow<VaultState> = mutableState.asStateFlow()

    private var hiding: Job? = null

    fun load() {
        scope.launch { readItems() }
        scope.launch { api.bots().getOrNull()?.let { bots -> mutableState.update { it.copy(bots = bots) } } }
        scope.launch { api.botAddresses().getOrNull()?.let { rows -> mutableState.update { it.copy(addresses = rows) } } }
    }

    private suspend fun readItems() {
        val read = api.items()
        mutableState.update {
            when (read) {
                is Nadi2Result.Success -> it.copy(items = read.value, loadError = null)
                is Nadi2Result.Failure -> it.copy(loadError = read.error.botLoadText())
            }
        }
    }

    fun show(kind: VaultKind?) = mutableState.update { it.copy(filter = kind) }

    fun chooseNew() = mutableState.update { it.copy(adding = true, problem = null) }

    fun open(item: VaultItem) {
        mutableState.update { it.copy(opened = item.name, drops = emptyList(), problem = null, uses = emptyList(), usesError = null) }
        readUses()
    }

    /** Goes a page back. While something is being saved it stays, so what became of it has somewhere to show. */
    fun back(): Boolean {
        val now = state.value
        when {
            now.editor == null && now.import == null && now.opened == null && !now.adding -> return false
            now.busy -> Unit
            now.editor != null -> closeEditor()
            // A review that was sent leads back to the list, where the new logins are.
            now.import != null -> mutableState.update { it.copy(import = null, adding = it.import?.result == null, problem = null) }
            now.usesOpen -> mutableState.update { it.copy(usesOpen = false) }
            now.opened != null -> closeItem()
            else -> mutableState.update { it.copy(adding = false) }
        }
        return true
    }

    /** The section went out of sight: nothing protected stays on it. */
    fun leave() {
        closeEditor()
        closeItem()
        mutableState.update { it.copy(adding = false, import = null) }
    }

    private fun closeEditor() {
        state.value.editor?.forget()
        mutableState.update { it.copy(editor = null, problem = null) }
    }

    private fun closeItem() {
        hide()
        identity.close()
        mutableState.update { it.copy(opened = null, usesOpen = false, removing = false, drops = emptyList(), problem = null) }
    }

    fun reveal() = reveal { }

    private fun reveal(then: (VaultSecret) -> Unit) {
        val name = state.value.opened ?: return
        identity.ask {
            when (val shown = api.reveal(name)) {
                // An item closed meanwhile asks nobody who they are.
                is Nadi2Result.Failure -> shown.error.takeIf { state.value.opened == name }
                is Nadi2Result.Success -> null.also {
                    if (state.value.opened == name) {
                        mutableState.update { it.copy(secret = shown.value) }
                        hiding?.cancel()
                        hiding = scope.launch {
                            delay(SHOWN_MS)
                            mutableState.update { it.copy(secret = null) }
                        }
                        then(shown.value)
                    }
                }
            }
        }
    }

    fun hide() {
        hiding?.cancel()
        mutableState.update { it.copy(secret = null) }
    }

    fun add(kind: VaultKind, loginLabels: Pair<String, String>) = edit(kind, null, "", null, loginLabels)

    /** Opens the form of the item that is open; a login or a card starts from its value, which is asked for first. */
    fun edit(title: String) {
        val item = state.value.item ?: return
        val kind = item.kind ?: return
        val start = { secret: VaultSecret? ->
            hide()
            edit(kind, item, title, secret, "" to "")
        }
        val shown = state.value.secret
        if (kind != VaultKind.LOGIN && kind != VaultKind.CARD) start(null) else if (shown != null) start(shown) else reveal(start)
    }

    private fun edit(kind: VaultKind, item: VaultItem?, title: String, secret: VaultSecret?, loginLabels: Pair<String, String>) {
        val items = state.value.items.orEmpty()
        val limits = if (item != null) item.allBots != null else items.isEmpty() || items.any { it.allBots != null }
        val contacts = items.filter { it.auth?.kind == VaultKind.CONTACT }.mapTo(mutableSetOf()) { it.name }
        mutableState.update { it.copy(editor = VaultEditor(kind, item, title, secret, loginLabels, contacts, limits), problem = null, drops = emptyList()) }
    }

    fun save() {
        val editor = state.value.editor ?: return
        val item = editor.result() ?: return
        if (state.value.busy) return
        editor.forget(exceptKey = true)
        work {
            when (val saved = api.save(item)) {
                is Nadi2Result.Failure -> saved.error
                is Nadi2Result.Success -> {
                    editor.forget()
                    val row = saved.value
                    val drops = item.droppedBy(row)
                    mutableState.update { now ->
                        val items = now.items.orEmpty()
                        val next = if (items.any { it.name == row.name }) items.map { if (it.name == row.name) row else it } else items + row
                        now.copy(items = next, editor = null, adding = false, drops = drops, opened = if (drops.isEmpty()) now.opened else row.name)
                    }
                    readItems()
                    null
                }
            }
        }
    }

    fun askToRemove() {
        hide()
        mutableState.update { it.copy(removing = true, problem = null) }
    }

    fun keep() = mutableState.update { if (it.busy) it else it.copy(removing = false) }

    fun remove() {
        val item = state.value.item ?: return
        work {
            when (val removed = api.remove(item.name)) {
                is Nadi2Result.Failure -> removed.error.also { mutableState.update { it.copy(removing = false) } }
                is Nadi2Result.Success -> {
                    mutableState.update { now -> now.copy(items = now.items?.filter { it.name != item.name }) }
                    closeItem()
                    readItems()
                    null
                }
            }
        }
    }

    fun readUses() {
        val name = state.value.opened ?: return
        scope.launch {
            val read = api.uses(name)
            mutableState.update {
                when {
                    it.opened != name -> it
                    read is Nadi2Result.Success -> it.copy(uses = read.value, usesError = null)
                    else -> it.copy(usesError = (read as Nadi2Result.Failure).error.botLoadText())
                }
            }
        }
    }

    fun openUses() = mutableState.update { it.copy(usesOpen = true) }

    /** Reads an export here; the file itself is never sent. [discard] deletes the copy the app made of it. */
    fun review(file: UploadBody, discard: () -> Unit) {
        scope.launch {
            val read = withContext(reading) {
                try {
                    if (file.length > VaultImport.MAX_FILE) VaultImport.Read.Refused(ImportFileProblem.TOO_LARGE)
                    else runCatching { VaultImport.read(file.text()) }.getOrElse { VaultImport.Read.Refused(ImportFileProblem.UNREADABLE) }
                } finally {
                    discard()
                }
            }
            // What is saved already is told from the items, so those come first.
            if (state.value.items == null) readItems()
            mutableState.update {
                val review = when (read) {
                    is VaultImport.Read.Refused -> VaultImportReview(problem = read.problem)
                    is VaultImport.Read.File -> VaultImportReview(plan = ImportPlan(read.file, it.items.orEmpty()))
                }
                if (it.adding) it.copy(import = review, problem = null) else it
            }
        }
    }

    fun import() {
        val plan = state.value.import?.plan ?: return
        work {
            when (val sent = api.importAll(plan.rows)) {
                is Nadi2Result.Success -> {
                    mutableState.update { it.copy(import = VaultImportReview(plan = plan, result = sent.value)) }
                    readItems()
                    null
                }
                is Nadi2Result.Failure -> {
                    // Some may have been saved, so what is left to send is worked out again.
                    readItems()
                    mutableState.update { it.copy(import = VaultImportReview(plan = ImportPlan(plan.file, it.items.orEmpty()))) }
                    sent.error
                }
            }
        }
    }

    private fun work(block: suspend () -> Nadi2Error?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, problem = null) }
        scope.launch {
            val error = block()
            mutableState.update { it.copy(busy = false, problem = error?.botWriteText()) }
        }
    }

    companion object {
        /** How long a shown value stays in sight. */
        const val SHOWN_MS = 30_000L
    }
}

private fun UploadBody.text(): String = open().use { reader ->
    val whole = ByteArray(length.toInt())
    val buffer = ByteArray(64 * 1024)
    var at = 0
    while (at < whole.size) {
        val read = reader.read(buffer)
        if (read < 0) break
        val room = minOf(read, whole.size - at)
        buffer.copyInto(whole, at, 0, room)
        at += room
    }
    whole.decodeToString(0, at)
}
