package com.nadi2.client.data.prefs

/**
 * Small, non-secret choices the app keeps on this device between launches, such as whether the
 * Mac chat list is open. Never put tokens or other secrets here: they belong in the
 * [com.nadi2.client.data.auth.SecureStore].
 *
 * Reads and writes are synchronous because every platform store behind this is a small local
 * key-value file that the system caches in memory.
 */
interface LocalPreferences {
    fun boolean(key: String): Boolean?

    fun setBoolean(key: String, value: Boolean)
}

/** Keeps preferences for this run only. Used by tests, previews and the web build. */
class InMemoryLocalPreferences(initial: Map<String, Boolean> = emptyMap()) : LocalPreferences {
    private val values = initial.toMutableMap()

    override fun boolean(key: String): Boolean? = values[key]

    override fun setBoolean(key: String, value: Boolean) {
        values[key] = value
    }
}
