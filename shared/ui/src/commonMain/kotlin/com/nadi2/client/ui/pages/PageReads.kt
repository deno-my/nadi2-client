package com.nadi2.client.ui.pages

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads pages, and keeps the last few for a short while, so a page whose card has drawn its preview
 * opens without being read again. Main thread only.
 */
class PageReads(
    private val clock: TimeSource = TimeSource.Monotonic,
    private val fetch: suspend (PageRequest) -> Nadi2Result<SavedPage>,
) {
    private class Kept(val page: Nadi2Result.Success<SavedPage>, val version: Int, val at: TimeMark)

    private val kept = LinkedHashMap<Pair<String?, String>, Kept>()
    private val reading = HashMap<Pair<String?, String>, Mutex>()

    /** The page, at least as new as [version], the one the chat knows of. [again] reads it whatever is kept. */
    suspend fun read(request: PageRequest, version: Int = 0, again: Boolean = false): Nadi2Result<SavedPage> {
        val key = request.spaceId to request.pageId
        return reading.getOrPut(key) { Mutex() }.withLock {
            kept[key]?.takeIf { !again && it.version >= version && it.at.elapsedNow() < KEPT_FOR }?.let { return it.page }
            val result = fetch(request)
            kept.remove(key)
            if (result is Nadi2Result.Success) {
                kept[key] = Kept(result, version, clock.markNow())
                if (kept.size > KEPT_PAGES) kept.remove(kept.keys.first())
            }
            result
        }
    }

    /** Has the page read again the next time it is wanted. */
    fun forget(request: PageRequest) {
        kept.remove(request.spaceId to request.pageId)
    }

    private companion object {
        val KEPT_FOR = 5.minutes
        const val KEPT_PAGES = 12
    }
}
