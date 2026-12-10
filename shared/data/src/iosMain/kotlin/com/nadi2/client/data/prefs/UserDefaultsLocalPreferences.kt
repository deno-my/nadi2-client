package com.nadi2.client.data.prefs

import platform.Foundation.NSUserDefaults

/** Preferences in the app's standard NSUserDefaults, under a `nadi2.` prefix. */
class UserDefaultsLocalPreferences(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : LocalPreferences {
    override fun boolean(key: String): Boolean? {
        val name = PREFIX + key
        return if (defaults.objectForKey(name) == null) null else defaults.boolForKey(name)
    }

    override fun setBoolean(key: String, value: Boolean) {
        defaults.setBool(value, PREFIX + key)
    }

    override fun string(key: String): String? = defaults.stringForKey(PREFIX + key)

    override fun setString(key: String, value: String) {
        defaults.setObject(value, PREFIX + key)
    }

    private companion object {
        const val PREFIX = "nadi2."
    }
}
