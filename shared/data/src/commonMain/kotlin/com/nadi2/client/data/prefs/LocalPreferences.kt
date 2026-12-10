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

    fun string(key: String): String?

    fun setString(key: String, value: String)
}

/** Keeps preferences for this run only. Used by tests, previews and the web build. */
class InMemoryLocalPreferences(initial: Map<String, Any> = emptyMap()) : LocalPreferences {
    private val values: MutableMap<String, Any> = initial.toMutableMap()

    override fun boolean(key: String): Boolean? = values[key] as? Boolean

    override fun setBoolean(key: String, value: Boolean) {
        values[key] = value
    }

    override fun string(key: String): String? = values[key] as? String

    override fun setString(key: String, value: String) {
        values[key] = value
    }
}
