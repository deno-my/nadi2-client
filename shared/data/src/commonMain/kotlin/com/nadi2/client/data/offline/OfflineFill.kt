package com.nadi2.client.data.offline

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reads the chats of the list that have news into the [store], one after the other, so that a
 * chat not opened on this device can be read without a connection too. The open ones keep themselves.
 */
class OfflineFill(private val store: OfflineStore, private val scope: CoroutineScope, private val apiIn: (spaceId: String?) -> Nadi2AppApi) {
    private var next: List<ChatRow> = emptyList()
    private var job: Job? = null
    private val open = ArrayList<String>()

    /** The list as the server gives it now. What is kept of chats that left it goes. */
    fun listed(rows: List<ChatRow>) {
        next = rows
        if (job?.isActive != true) job = scope.launch { fill() }
    }

    fun opened(key: String) {
        open += key
    }

    fun left(key: String) {
        open -= key
    }

    private suspend fun fill() {
        while (true) {
            val rows = next.ifEmpty { return }
            next = emptyList()
            for (row in rows.sortedByDescending { it.updatedAt ?: Instant.DISTANT_PAST }) {
                if (!store.on.value) return
                val at = row.updatedAt ?: continue
                if (at < store.now() - OfflineStore.MAX_AGE) break
                // Emptied by the person: only what is new since.
                if (store.clearedAt?.let { at <= it } == true) break
                if (row.offlineKey in open) continue
                val chat = store.chat(row.offlineKey)
                val stamp = "$at ${OfflineStore.folderName(row.preview)}"
                if (chat.isFilled(stamp)) continue
                when (fill(chat, row)) {
                    // The list is read again once the server is back.
                    false -> return
                    true -> chat.filled(stamp)
                    null -> Unit
                }
                delay(PAUSE_MILLIS)
                if (next.isNotEmpty()) break
            }
        }
    }

    /** Whether the chat was read; false when the server cannot be reached, null when it refused. */
    private suspend fun fill(chat: KeptChat, row: ChatRow): Boolean? {
        val api = apiIn(row.spaceId)
        val botId = row.id.takeIf { row.kind == ChatRow.Kind.BOT }
        val groupId = row.id.takeIf { row.kind == ChatRow.Kind.GROUP }
        val thread = when (val read = api.threadsGet(botId = botId, groupId = groupId)) {
            is Nadi2Result.Success -> read.value
            is Nadi2Result.Failure -> return refused(read.error)
        }
        var more = chat.loaded(thread).await() ?: return null
        var before = thread.olderCursor
        while (more && before != null) {
            delay(PAUSE_MILLIS)
            // It keeps itself from here on.
            if (row.offlineKey in open) return null
            val page = when (val read = api.threadsMessages(botId = botId, groupId = groupId, before = before)) {
                is Nadi2Result.Success -> read.value
                is Nadi2Result.Failure -> return refused(read.error)
            }
            more = chat.loadedOlder(before, page).await() ?: return null
            before = page.olderCursor
        }
        return true
    }

    private fun refused(error: Nadi2Error): Boolean? = if (error is Nadi2Error.Network || error is Nadi2Error.Unauthorized) false else null

    internal companion object {
        /** Between two questions, so that filling never gets in the way of what the person does. */
        const val PAUSE_MILLIS = 400L
    }
}

/** What the chat is kept as. */
val ChatRow.offlineKey: String get() = "${if (kind == ChatRow.Kind.BOT) "bot" else "group"}:$id"
