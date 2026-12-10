package com.nadi2.client.data.prefs

import java.util.prefs.Preferences

/**
 * Preferences in the JVM's user preference store: a plist under ~/Library/Preferences on macOS,
 * the registry on Windows, and ~/.java on Linux.
 */
class JavaLocalPreferences(
    private val node: Preferences = Preferences.userRoot().node(DEFAULT_NODE),
) : LocalPreferences {
    override fun boolean(key: String): Boolean? =
        node.get(key, null)?.toBooleanStrictOrNull()

    override fun setBoolean(key: String, value: Boolean) {
        node.putBoolean(key, value)
        runCatching { node.flush() }
    }

    override fun string(key: String): String? = node.get(key, null)

    override fun setString(key: String, value: String) {
        node.put(key, value)
        runCatching { node.flush() }
    }

    companion object {
        const val DEFAULT_NODE: String = "com/nadi2/client"
    }
}
