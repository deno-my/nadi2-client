package com.nadi2.client.data.pages

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Saves what a page keeps for its reader, such as ticks, one request at a time and each key's
 * newest value. What could not be sent goes with the next change, or with [retry]. It runs in
 * [scope], which outlives the page, so a tick made just before closing is kept.
 */
class PageStateQueue(private val scope: CoroutineScope, private val save: suspend (JsonObject) -> Nadi2Result<Unit>) {
    private var waiting = LinkedHashMap<String, JsonElement>()
    private var sending = false
    private val mutableUnsaved = MutableStateFlow(false)

    /** The last changes are not on the server, and the person should know. */
    val unsaved: StateFlow<Boolean> = mutableUnsaved.asStateFlow()

    fun put(values: JsonObject) {
        for ((key, value) in values) waiting[key] = value
        send()
    }

    /** Sends what waits, as when the app comes back into view. */
    fun retry() {
        if (waiting.isNotEmpty()) send()
    }

    private fun send() {
        if (sending) return
        sending = true
        scope.launch {
            try {
                while (waiting.isNotEmpty()) {
                    val batch = LinkedHashMap<String, JsonElement>()
                    val keys = waiting.keys.take(MAX_KEYS)
                    for (key in keys) batch[key] = waiting.remove(key)!!
                    val result = save(JsonObject(batch))
                    if (result is Nadi2Result.Failure) {
                        mutableUnsaved.value = true
                        // Refused for good: sending it again would be refused again.
                        if ((result.error as? Nadi2Error.Http)?.code in REFUSED) continue
                        waiting = LinkedHashMap(batch + waiting)
                        return@launch
                    }
                    mutableUnsaved.value = false
                }
            } finally {
                sending = false
            }
        }
    }

    private companion object {
        const val MAX_KEYS = 100
        val REFUSED = setOf("BAD_REQUEST", "PAGE_STATE_LIMIT", "NOT_FOUND", "FORBIDDEN")
    }
}
