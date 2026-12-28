package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.AttachmentFile
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Brings what the share sheet left in the shared [folder] to its chat's message box, as an [Arrival] each.
 *
 * @param copy the app's own copy of the file at a path in the folder, called [name]; null when it cannot be read.
 */
class ShareInbox(private val folder: SharedFolder, private val arrivals: Arrivals, private val copy: (path: String, name: String) -> AttachmentFile?) {
    private val taking = Mutex()

    /** The shares this run of the app has brought already, by their folder. */
    private val brought = mutableSetOf<String>()

    /** Brings what is new. The app asks as it is opened and again for the share sheet's link: they take turns, so that a share comes once. */
    suspend fun take(now: Instant) = taking.withLock {
        folder.dropUnfinishedShares(SHARED, now)
        for (name in folder.names(SHARED).sorted()) {
            val path = "$SHARED/$name"
            if (path in brought) continue
            val shared = folder.read("$path/share.json")?.let { runCatching { Nadi2Json.decodeFromString(SharedItem.serializer(), it.decodeToString()) }.getOrNull() } ?: continue
            // Files were copied one by one while the share sheet was open. The list of them is written last, so it is whole.
            val files = shared.files.mapNotNull { copy("$path/${it.path}", it.name) }
            brought += path
            arrivals.add(Arrival(shared.botId, shared.spaceId, shared.text, files, opens = now.toEpochMilliseconds() - shared.at < SHARE_AGE.inWholeMilliseconds, key = path))
        }
    }

    /** The message box has the [Arrival] with [key], so its folder goes. Until then only the folder outlasts the app. False when it is none of these. */
    fun kept(key: String): Boolean = key.startsWith("$SHARED/").also { if (it) folder.delete(key) }

    companion object {
        const val SHARED = "shared"

        /** After that, what was shared waits in its message box and does not open over what the person does. */
        private val SHARE_AGE = 5.minutes
    }
}
